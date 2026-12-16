package com.hartura.pantry;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.bson.Document;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import com.hartura.auth.User;
import com.hartura.common.TextNormalizer;
import com.hartura.list.ListItem;

/**
 * Gerencia os itens da despensa por residência, atualiza o estoque a partir de
 * compras e produz resumos das quantidades de itens por classificação.
 */
@Service
public class PantryService {

    // O repositório atende às consultas comuns; o MongoTemplate executa operações
    // de atualização e agregação diretamente no MongoDB.
    private final PantryRepository repository;
    private final MongoTemplate mongoTemplate;

    public PantryService(PantryRepository repository, MongoTemplate mongoTemplate) {
        this.repository = repository;
        this.mongoTemplate = mongoTemplate;
    }

    /** Lista os itens da residência, com filtros opcionais e paginação. */
    public Page<PantryItem> listar(User user,
            PantryStatus status,
            PantryLocation location,
            String q,
            Pageable pageable) {

        Criteria criteria = Criteria.where("householdId").is(householdDe(user));

        if (status != null) {
            criteria = criteria.and("status").is(status);
        }
        if (location != null) {
            criteria = criteria.and("location").is(location);
        }
        if (q != null && !q.isBlank()) {
            String normalizado = TextNormalizer.normalize(q);
            if (normalizado != null && !normalizado.isBlank()) {
                // Prefixo (^) aproveita o índice; conteúdo varreria a coleção toda.
                criteria = criteria.and("normalizedName")
                        .regex("^" + Pattern.quote(normalizado), "i");
            }
        }

        Query query = Query.query(criteria).with(pageable);
        List<PantryItem> itens = mongoTemplate.find(query, PantryItem.class);
        long total = mongoTemplate.count(Query.query(criteria), PantryItem.class);

        /*
         * ALTERADO (Fase 1): recalcula o status da página devolvida.
         *
         * Só os itens da página — varrer a coleção inteira para isso seria
         * desperdício, e o pageable já limitou a 50.
         *
         * Não há escrita aqui: o Spring Data MongoDB não mantém contexto de
         * persistência como o JPA, então os objetos são destacados e nada vaza
         * para o banco. Quem persiste é o job da Fase 3.
         */
        Instant agora = Instant.now();
        for (PantryItem item : itens) {
            aplicarEstimativa(item, agora);
        }

        return new PageImpl<>(itens, pageable, total);
    }

    /**
     * Busca pelo ID dentro da residência ou informa que o item não foi encontrado.
     */
    public PantryItem buscar(User user, String id) {
        PantryItem item = repository.findByIdAndHouseholdId(id, householdDe(user))
                .orElseThrow(() -> new PantryItemNaoEncontradoException());

        /*
         * ALTERADO (Fase 1): GET /{id} precisa devolver o mesmo status que a
         * lista, senão o mesmo item tem dois badges dependendo de onde se olha.
         * As mutações chamam este método e depois recalculam — a segunda
         * aplicação sobrescreve, sem efeito colateral.
         */
        aplicarEstimativa(item, Instant.now());

        return item;
    }

    /**
     * Cria um item com nome normalizado, valores padrão para campos ausentes e
     * status calculado a partir da quantidade e do mínimo.
     */
    public PantryItem criar(User user, CreatePantryRequest request) {
        exigirNome(request.name());

        PantryItem item = new PantryItem();
        item.setOwnerId(user.getId());
        item.setHouseholdId(householdDe(user));
        item.setName(request.name().trim());
        item.setNormalizedName(TextNormalizer.normalize(request.name()));
        item.setQuantity(request.quantity() != null ? request.quantity() : BigDecimal.ONE);
        item.setUnit(request.unit());
        item.setCategory(request.category());
        item.setLocation(request.location() != null ? request.location() : PantryLocation.PANTRY);
        item.setMinQuantity(request.minQuantity() != null ? request.minQuantity() : BigDecimal.ZERO);

        /*
         * ALTERADO (Fase 1): criar é afirmar.
         * A quantidade informada aqui vale a partir de agora, então a âncora
         * da previsão nasce junto com o item. Sem isso, todo item novo ficaria
         * com confirmedAt null e a estimativa nunca começaria a decair.
         */
        Instant agora = Instant.now();
        item.setConfirmedAt(agora);

        /* ALTERADO (Fase 1): era PantryStatusCalculator.of(...) direto. */
        aplicarEstimativa(item, agora);

        return repository.save(item);
    }

    /**
     * Atualiza os campos informados de um item da residência e recalcula seu
     * status.
     * Um nome nulo ou em branco não altera o nome existente.
     */
    public PantryItem atualizar(User user, String id, PatchPantryRequest request) {
        PantryItem item = buscar(user, id);

        if (request.name() != null && !request.name().isBlank()) {
            item.setName(request.name().trim());
            item.setNormalizedName(TextNormalizer.normalize(request.name()));
        }

        /*
         * ALTERADO (Fase 1): só reancora quando a quantidade realmente mudou.
         *
         * O formulário do front (pantry-form.ts) monta sempre o
         * CreatePantryRequest completo — inclusive quantity — e usa o mesmo
         * corpo no PATCH de edição. Reancorar a cada edição faria trocar
         * apenas a categoria do "Café" zerar a âncora da previsão, e o item
         * voltaria a "Em dia" artificialmente para piorar sozinho dias depois,
         * sem o usuário entender por quê.
         *
         * O null em quantity continua sendo "não mexe", e o compareTo usa
         * valor em vez de escala para não confundir 2 com 2.00.
         */
        Instant agora = Instant.now();

        if (request.quantity() != null
                && (item.getQuantity() == null
                        || request.quantity().compareTo(item.getQuantity()) != 0)) {
            item.setQuantity(request.quantity());
            item.setConfirmedAt(agora);
        }

        if (request.unit() != null)
            item.setUnit(request.unit());
        if (request.category() != null)
            item.setCategory(request.category());
        if (request.location() != null)
            item.setLocation(request.location());
        if (request.minQuantity() != null)
            item.setMinQuantity(request.minQuantity());

        /* ALTERADO (Fase 1): era PantryStatusCalculator.of(...) direto. */
        aplicarEstimativa(item, agora);
        return repository.save(item);
    }

    /** Substitui a quantidade por um valor não negativo e recalcula o status. */
    public PantryItem ajustarQuantidade(User user, String id, BigDecimal quantidade) {
        if (quantidade == null || quantidade.signum() < 0) {
            throw new IllegalArgumentException("A quantidade não pode ser negativa");
        }
        PantryItem item = buscar(user, id);

        /*
         * ALTERADO (Fase 1): o stepper +/− e a edição manual são correções.
         *
         * Quem clicou acabou de afirmar a nova quantidade, então a âncora se
         * move. A comparação evita reancorar quando o valor chega igual ao que
         * já estava — caso do componente que envia o estado atual ao montar.
         */
        Instant agora = Instant.now();

        if (item.getQuantity() == null || quantidade.compareTo(item.getQuantity()) != 0) {
            item.setQuantity(quantidade);
            item.setConfirmedAt(agora);
        }

        /*
         * ALTERADO (Fase 1): era PantryStatusCalculator.of(...) direto.
         * O cálculo roda FORA do if: precisa acontecer mesmo quando a
         * quantidade não mudou, porque o mínimo pode ter mudado antes.
         */
        aplicarEstimativa(item, agora);
        return repository.save(item);
    }

    /**
     * Registra a resposta do usuário à pergunta de consumo.
     *
     * Três formas, mutuamente exclusivas:
     *
     * { "tem": true } -> ainda tem; reancora a contagem sem mexer na quantidade
     * { "tem": false } -> acabou; quantidade vira zero
     * { "quantity": 1.5 } -> quantidade exata; é o melhor sinal de calibração
     *
     * O DTO usa Boolean (objeto) exatamente para distinguir "não respondi isso"
     * de "respondi que não" — com o primitivo, um ajuste de quantidade chegaria
     * como tem=false e zeraria o item.
     */
    public PantryItem confirmar(User user, String id, ConfirmRequest request) {
        boolean temInformado = request.tem() != null;
        boolean quantidadeInformada = request.quantity() != null;

        /*
         * Corpo vazio não altera nada e devolveria 200 — o front leria isso como
         * "anotado" e a pergunta voltaria na próxima carga.
         */
        if (!temInformado && !quantidadeInformada) {
            throw new IllegalArgumentException("Informe tem ou quantity para confirmar.");
        }

        /*
         * Os dois juntos são ambíguos: "tem" com "0.5" é sim ou é o número?
         * Rejeitar na borda é melhor que escolher uma interpretação em silêncio.
         */
        if (temInformado && quantidadeInformada) {
            throw new IllegalArgumentException("Informe tem ou quantity, não os dois.");
        }

        PantryItem item = buscar(user, id);
        Instant agora = Instant.now();

        if (quantidadeInformada) {
            if (request.quantity().signum() < 0) {
                throw new IllegalArgumentException("A quantidade não pode ser negativa");
            }
            item.setQuantity(request.quantity());
            item.setConfirmedAt(agora);

        } else if (Boolean.TRUE.equals(request.tem())) {
            /*
             * "Ainda tem" não informa quanto. A âncora se move, a quantidade
             * fica. O motor de perguntas só gera candidato com quantity > 0,
             * então "tem = true com zero em estoque" não nasce do fluxo normal
             * — se chegar pela API, é chamada incorreta do cliente.
             */
            item.setConfirmedAt(agora);

        } else {
            /*
             * "Acabou" é a afirmação mais forte de todas: a quantidade cai para
             * zero por decisão do usuário, não por estimativa.
             */
            item.setQuantity(BigDecimal.ZERO);
            item.setConfirmedAt(agora);
        }

        /*
         * FASE 2 ENTRA AQUI, e a posição importa.
         *
         * O calibrar() vai precisar de (quantidadeAnterior, confirmedAtAnterior,
         * agora) para calcular consumo real. Depois dos setters acima essa
         * informação já foi sobrescrita. Quando o ConsumptionRateService existir,
         * ele deve ser chamado ANTES dessas atribuições — capturando o estado
         * anterior numa variável local e passando adiante.
         *
         * Em particular o "acabou" é o sinal mais valioso do sistema: perdê-lo
         * aqui seria desperdiçar a única observação direta de consumo real.
         */

        /*
         * ALTERADO (Fase 1): era PantryStatusCalculator.of(...) direto.
         * A Fase 3 é que passa a persistir este status estimado pelo job.
         */
        aplicarEstimativa(item, agora);

        return repository.save(item);
    }

    /** Remove o item após buscá-lo na residência do usuário. */
    public void remover(User user, String id) {
        repository.delete(buscar(user, id));
    }

    /**
     * Soma os itens comprados ao estoque da residência, identificando-os pelo
     * nome normalizado. Cria o item quando necessário, registra a compra e
     * sincroniza o status; nomes que não podem ser normalizados são ignorados.
     */
    public int aplicarCompra(User user, String householdId, List<ListItem> comprados) {
        Instant agora = Instant.now();
        int itensAplicados = 0;

        for (ListItem item : comprados) {
            String normalizado = item.getNormalizedName() != null
                    ? item.getNormalizedName()
                    : TextNormalizer.normalize(item.getName());

            if (normalizado == null) {
                continue;
            }

            BigDecimal quantidade = item.getQuantity() != null ? item.getQuantity() : BigDecimal.ONE;

            Query query = Query.query(Criteria.where("householdId").is(householdId)
                    .and("normalizedName").is(normalizado));

            // Acrescenta quantidade e contagem; campos iniciais só são definidos na
            // criação.
            Update update = new Update()
                    .inc("quantity", quantidade)
                    .inc("purchaseCount", 1)
                    .set("lastPurchasedAt", agora)
                    /*
                     * ALTERADO (Fase 1): comprar é a melhor afirmação de quantidade
                     * disponível neste instante — a soma ao que existia passou a ser
                     * o valor contado. Aqui a reancoragem é incondicional de
                     * propósito: não há valor anterior com que comparar, porque a
                     * soma já mudou o total por definição.
                     */
                    .set("confirmedAt", agora)
                    .setOnInsert("ownerId", user.getId())
                    .setOnInsert("householdId", householdId)
                    .setOnInsert("name", item.getName().trim())
                    .setOnInsert("normalizedName", normalizado)
                    .setOnInsert("minQuantity", BigDecimal.ZERO)
                    .setOnInsert("location", PantryLocation.PANTRY.name())
                    .setOnInsert("firstPurchasedAt", agora);

            if (item.getUnit() != null)
                update.set("unit", item.getUnit());
            if (item.getCategory() != null)
                update.set("category", item.getCategory());

            PantryItem alterado = mongoTemplate.findAndModify(
                    query, update,
                    FindAndModifyOptions.options().upsert(true).returnNew(true),
                    PantryItem.class);

            if (alterado != null) {
                sincronizarStatus(alterado);
                itensAplicados++;
            }
        }
        return itensAplicados;
    }

    /**
     * Conta os itens da residência por status, local e categoria usando agregação.
     */
    public PantrySummary resumo(User user) {
        String household = householdDe(user);

        AggregationOperation facet = ctx -> new Document("$facet", new Document()
                .append("porStatus", List.of(
                        new Document("$group", new Document("_id", "$status")
                                .append("total", new Document("$sum", 1)))))
                .append("porLocal", List.of(
                        new Document("$group", new Document("_id", "$location")
                                .append("total", new Document("$sum", 1)))))
                .append("porCategoria", List.of(
                        new Document("$group", new Document("_id", "$category")
                                .append("total", new Document("$sum", 1)))))
                .append("total", List.of(new Document("$count", "total"))));

        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("householdId").is(household)),
                facet);

        Document resultado = mongoTemplate.aggregate(aggregation, "pantry", Document.class)
                .getUniqueMappedResult();

        if (resultado == null) {
            return new PantrySummary(0, Map.of(), Map.of(), Map.of());
        }

        long total = 0;
        List<Document> totalDoc = resultado.getList("total", Document.class);
        if (totalDoc != null && !totalDoc.isEmpty()) {
            total = totalDoc.get(0).getInteger("total", 0);
        }

        return new PantrySummary(total,
                contar(resultado, "porStatus"),
                contar(resultado, "porLocal"),
                contar(resultado, "porCategoria"));
    }

    /**
     * Converte os grupos da agregação em um mapa, usando OUTROS para valores nulos.
     */
    private Map<String, Long> contar(Document resultado, String campo) {
        Map<String, Long> mapa = new LinkedHashMap<>();
        List<Document> linhas = resultado.getList(campo, Document.class);
        if (linhas == null) {
            return mapa;
        }
        for (Document linha : linhas) {
            String chave = linha.getString("_id");
            mapa.put(chave != null ? chave : "OUTROS",
                    (long) linha.getInteger("total", 0));
        }
        return mapa;
    }

    /*
     * NOVO (Fase 1): ponto único de cálculo de status.
     *
     * Existe para haver UM caminho: toda leitura e toda escrita passam por aqui
     * em vez de chamar PantryStatusCalculator direto. Com consumptionRate nulo
     * o resultado é idêntico ao anterior — a diferença aparece quando a Fase 2
     * começar a calibrar taxas.
     *
     * Depois desta troca, PantryStatusCalculator é referenciado apenas dentro
     * de ConsumptionEstimator. Não sobra segunda regra de status no sistema.
     */
    private static void aplicarEstimativa(PantryItem item, Instant agora) {
        item.setStatus(ConsumptionEstimator.status(item, agora));
    }

    /** Recalcula o status e atualiza o MongoDB somente quando ele mudou. */
    private void sincronizarStatus(PantryItem item) {
        /*
         * ALTERADO (Fase 1): era PantryStatusCalculator.of(quantity, minQuantity).
         * Não é troca cosmética: este é o método chamado pelo aplicarCompra, e
         * com uma taxa calibrada ele passaria a gravar um status diferente do
         * que a leitura calcula. Agora os dois concordam.
         */
        PantryStatus calculado = ConsumptionEstimator.status(item, Instant.now());

        if (calculado != item.getStatus()) {
            mongoTemplate.updateFirst(
                    Query.query(Criteria.where("_id").is(item.getId())),
                    Update.update("status", calculado),
                    PantryItem.class);
            item.setStatus(calculado);
        }
    }

    /** Usa a residência do usuário ou, se ausente, seu próprio ID. */
    private String householdDe(User user) {
        return user.getHouseholdId() != null ? user.getHouseholdId() : user.getId();
    }

    /** Rejeita nomes nulos ou em branco na criação de itens. */
    private void exigirNome(String nome) {
        if (nome == null || nome.isBlank()) {
            throw new IllegalArgumentException("O nome do item é obrigatório");
        }
    }
}