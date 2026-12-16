package com.hartura.pantry;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.bson.Document;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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

        /* ALTERADO (Fase 1): recalcula o status da página devolvida.
         * Só os itens da página — varrer a coleção inteira seria desperdício. */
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

        /* ALTERADO (Fase 1): GET /{id} devolve o mesmo status que a lista. */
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

        /* ALTERADO (Fase 1): criar é afirmar — a âncora nasce com o item. */
        Instant agora = Instant.now();
        item.setConfirmedAt(agora);

        aplicarEstimativa(item, agora);

        return repository.save(item);
    }

    /**
     * Atualiza os campos informados de um item da residência e recalcula seu
     * status. Um nome nulo ou em branco não altera o nome existente.
     */
    public PantryItem atualizar(User user, String id, PatchPantryRequest request) {
        PantryItem item = buscar(user, id);

        if (request.name() != null && !request.name().isBlank()) {
            item.setName(request.name().trim());
            item.setNormalizedName(TextNormalizer.normalize(request.name()));
        }

        /* ALTERADO (Fase 1): só reancora quando a quantidade realmente mudou.
         *
         * O formulário do front envia sempre o CreatePantryRequest completo,
         * inclusive quantity. Sem a comparação, editar apenas a categoria
         * zeraria a âncora e a previsão recomeçaria sem ninguém ter contado nada.
         * compareTo compara valor, não escala: 2 e 2.00 são iguais. */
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

        aplicarEstimativa(item, agora);
        return repository.save(item);
    }

    /** Substitui a quantidade por um valor não negativo e recalcula o status. */
    public PantryItem ajustarQuantidade(User user, String id, BigDecimal quantidade) {
        if (quantidade == null || quantidade.signum() < 0) {
            throw new IllegalArgumentException("A quantidade não pode ser negativa");
        }
        PantryItem item = buscar(user, id);

        /* ALTERADO (Fase 1): o stepper e a edição manual são correções. */
        Instant agora = Instant.now();

        if (item.getQuantity() == null || quantidade.compareTo(item.getQuantity()) != 0) {
            item.setQuantity(quantidade);
            item.setConfirmedAt(agora);
        }

        /* O status roda FORA do if: precisa ser recalculado mesmo quando a
           quantidade não mudou, porque o mínimo pode ter mudado antes. */
        aplicarEstimativa(item, agora);
        return repository.save(item);
    }

    /**
     * Registra a resposta do usuário à pergunta de consumo.
     *
     *   { "tem": true }      -> ainda tem; reancora sem mexer na quantidade
     *   { "tem": false }     -> acabou; quantidade vira zero
     *   { "quantity": 1.5 }  -> quantidade exata; melhor sinal de calibração
     */
    public PantryItem confirmar(User user, String id, ConfirmRequest request) {
        boolean temInformado = request.tem() != null;
        boolean quantidadeInformada = request.quantity() != null;

        if (!temInformado && !quantidadeInformada) {
            throw new IllegalArgumentException("Informe tem ou quantity para confirmar.");
        }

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
            item.setConfirmedAt(agora);

        } else {
            item.setQuantity(BigDecimal.ZERO);
            item.setConfirmedAt(agora);
        }

        /* FASE 2 ENTRA AQUI: o calibrar() precisa de (quantidadeAnterior,
           confirmedAtAnterior, agora), que os setters acima já sobrescreveram.
           Capturar o estado anterior em variável local antes de atribuir. */

        aplicarEstimativa(item, agora);

        return repository.save(item);
    }

    /* NOVO (Fase 1.5): fila de conferência da home.
     *
     * Critérios:
     *  - quantity > 0        -> item zerado é caso de Repor, não de conferir
     *  - status != OK        -> item em dia não tem o que corrigir
     *  - não confirmado hoje -> é ESTA condição que impede a mesma pergunta
     *    voltar à tarde e de novo amanhã. Um item por dia, no máximo, sem
     *    contador e sem cronômetro: a âncora confirmedAt já grava o fato.
     *
     * A ordem é por INCERTEZA, não por urgência. Item já crítico é óbvio — o
     * usuário sabe que acabou sem o app dizer. O que a pergunta ensina está nos
     * itens chegando no mínimo e com poucas observações, por isso purchaseCount
     * ascendente como critério principal.
     *
     * Limite de 50 no banco é teto de segurança: a residência tem dezenas de
     * itens, não milhares. O recorte final acontece em memória. */
    public List<PantryItem> revisao(User user, int limite) {
        int teto = Math.max(1, Math.min(limite, 15));

        String household = householdDe(user);

        /* "Hoje" no fuso do servidor. confirmedAt é Instant (UTC), então a
           comparação precisa de um instante, não de uma data. */
        Instant inicioDoDia = LocalDate.now()
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant();

        Criteria criteria = Criteria.where("householdId").is(household)
                .and("quantity").gt(BigDecimal.ZERO)
                .and("status").in(PantryStatus.LOW, PantryStatus.CRITICAL)
                .orOperator(
                        Criteria.where("confirmedAt").is(null),
                        Criteria.where("confirmedAt").lt(inicioDoDia));

        List<PantryItem> candidatos = new ArrayList<>(
                mongoTemplate.find(
                        Query.query(criteria)
                                .with(Sort.by(Sort.Direction.ASC, "purchaseCount"))
                                .limit(50),
                        PantryItem.class));

        Instant agora = Instant.now();

        /* O status gravado é o da última escrita; a estimativa pode ter mudado
           desde então. Quem decide se o item ainda merece pergunta é a
           estimativa, não o campo persistido. */
        candidatos.removeIf(item -> ConsumptionEstimator.status(item, agora) == PantryStatus.OK);

        /* Sort estável do Java: preserva a ordem de purchaseCount dentro de cada
           grupo. LOW primeiro porque está mais perto do mínimo — é onde a
           estimativa tem mais chance de estar errada agora. */
        candidatos.sort(Comparator.comparingInt(
                (PantryItem item) -> item.getStatus() == PantryStatus.LOW ? 0 : 1));

        return candidatos.stream().limit(teto).toList();
    }

    /** Remove o item após buscá-lo na residência do usuário. */
    public void remover(User user, String id) {
        repository.delete(buscar(user, id));
    }

    /**
     * Soma os itens comprados ao estoque da residência, identificando-os pelo
     * nome normalizado. Cria o item quando necessário e sincroniza o status.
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

            Update update = new Update()
                    .inc("quantity", quantidade)
                    .inc("purchaseCount", 1)
                    .set("lastPurchasedAt", agora)
                    /* ALTERADO (Fase 1): comprar é a melhor afirmação de
                       quantidade disponível. Reancoragem incondicional porque a
                       soma já mudou o total por definição. */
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

    /** Converte os grupos da agregação em um mapa, usando OUTROS para nulos. */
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

    /* NOVO (Fase 1): ponto único de cálculo de status.
     * Com consumptionRate nulo o resultado é idêntico ao anterior — a diferença
     * aparece quando a Fase 2 começar a calibrar taxas. */
    private static void aplicarEstimativa(PantryItem item, Instant agora) {
        item.setStatus(ConsumptionEstimator.status(item, agora));
    }

    /** Recalcula o status e atualiza o MongoDB somente quando ele mudou. */
    private void sincronizarStatus(PantryItem item) {
        /* ALTERADO (Fase 1): era PantryStatusCalculator.of(quantity, minQuantity).
           Este é o método chamado pelo aplicarCompra; com uma taxa calibrada ele
           gravaria um status diferente do que a leitura calcula. */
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