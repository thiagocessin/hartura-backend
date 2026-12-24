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
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import java.time.temporal.ChronoUnit;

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
         * Só os itens da página — varrer a coleção inteira seria desperdício.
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
        item.setEstocadoEm(agora);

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

        /*
         * ALTERADO (Fase 1): só reancora quando a quantidade realmente mudou.
         *
         * O formulário do front envia sempre o CreatePantryRequest completo,
         * inclusive quantity. Sem a comparação, editar apenas a categoria
         * zeraria a âncora e a previsão recomeçaria sem ninguém ter contado nada.
         * compareTo compara valor, não escala: 2 e 2.00 são iguais.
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

        /*
         * O status roda FORA do if: precisa ser recalculado mesmo quando a
         * quantidade não mudou, porque o mínimo pode ter mudado antes.
         */
        aplicarEstimativa(item, agora);
        return repository.save(item);
    }

    /**
     * Registra a resposta do usuário à pergunta de consumo.
     *
     * { "tem": true } -> ainda tem; reancora sem mexer na quantidade
     * { "tem": false } -> acabou; quantidade vira zero
     * { "quantity": 1.5 } -> quantidade exata; melhor sinal de calibração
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

        /*
         * FASE 2 ENTRA AQUI: o calibrar() precisa de (quantidadeAnterior,
         * confirmedAtAnterior, agora), que os setters acima já sobrescreveram.
         * Capturar o estado anterior em variável local antes de atribuir.
         */

        aplicarEstimativa(item, agora);

        return repository.save(item);
    }

    /*
     * NOVO (Fase 1.5): fila de conferência da home.
     *
     * Critérios:
     * - quantity > 0 -> item zerado é caso de Repor, não de conferir
     * - status != OK -> item em dia não tem o que corrigir
     * - não confirmado hoje -> é ESTA condição que impede a mesma pergunta
     * voltar à tarde e de novo amanhã. Um item por dia, no máximo, sem
     * contador e sem cronômetro: a âncora confirmedAt já grava o fato.
     *
     * A ordem é por INCERTEZA, não por urgência. Item já crítico é óbvio — o
     * usuário sabe que acabou sem o app dizer. O que a pergunta ensina está nos
     * itens chegando no mínimo e com poucas observações, por isso purchaseCount
     * ascendente como critério principal.
     *
     * Limite de 50 no banco é teto de segurança: a residência tem dezenas de
     * itens, não milhares. O recorte final acontece em memória.
     */
    public List<PantryItem> revisao(User user, int limite) {
        int teto = Math.max(1, Math.min(limite, 15));

        String household = householdDe(user);

        /*
         * "Hoje" no fuso do servidor. confirmedAt é Instant (UTC), então a
         * comparação precisa de um instante, não de uma data.
         */
        Instant inicioDoDia = LocalDate.now()
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant();

        /*
         * ALTERADO: era PantryStatus.LOW. Com SUFFICIENT na régua, LOW deixou de
         * ser produzido pela calculadora — e os documentos que o tinham foram
         * reescritos pela migração. Na prática, a consulta antiga pedia só
         * CRITICAL e ignorava todo item exatamente no mínimo.
         *
         * SUFFICIENT é justamente o grupo mais valioso da fila: a reserva está
         * no limite declarado pela própria pessoa, o que é o gatilho de compra,
         * e é onde a estimativa de consumo tem mais chance de estar errada.
         * Ignorá-lo deixava o cartão da home perguntando apenas sobre o que já
         * acabou — informação que o usuário tem sem o app.
         */
        Criteria criteria = Criteria.where("householdId").is(household)
                .and("quantity").gt(BigDecimal.ZERO)
                .and("status").in(PantryStatus.SUFFICIENT, PantryStatus.CRITICAL)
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

        /*
         * O status gravado é o da última escrita; a estimativa pode ter mudado
         * desde então. Quem decide se o item ainda merece pergunta é a
         * estimativa, não o campo persistido.
         */
        candidatos.removeIf(item -> ConsumptionEstimator.status(item, agora) == PantryStatus.OK);

        /*
         * ALTERADO: era `item.getStatus() == PantryStatus.LOW ? 0 : 1`, que
         * dependia do valor GRAVADO. Depois do removeIf logo acima, o critério
         * da fila é a estimativa — e a ordenação precisa usar o mesmo critério,
         * senão um item cuja estimativa envelheceu para SUFFICIENT seria
         * ordenado como se ainda fosse CRITICAL, ou vice-versa.
         *
         * SUFFICIENT primeiro porque está mais perto do mínimo: é onde a
         * estimativa tem mais chance de estar errada agora, e portanto onde a
         * resposta ensina mais. Sort estável do Java: preserva a ordem de
         * purchaseCount dentro de cada grupo.
         */
        candidatos.sort(Comparator.comparingInt(
                (PantryItem item) -> ConsumptionEstimator.status(item, agora) == PantryStatus.SUFFICIENT ? 0 : 1));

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
                    /*
                     * ALTERADO (Fase 1): comprar é a melhor afirmação de
                     * quantidade disponível. Reancoragem incondicional porque a
                     * soma já mudou o total por definição.
                     */
                    .set("confirmedAt", agora)
                    .setOnInsert("ownerId", user.getId())
                    .setOnInsert("householdId", householdId)
                    .setOnInsert("name", item.getName().trim())
                    .setOnInsert("normalizedName", normalizado)
                    .setOnInsert("minQuantity", BigDecimal.ZERO)
                    .setOnInsert("location", PantryLocation.PANTRY.name())
                    .setOnInsert("firstPurchasedAt", agora)
                    .setOnInsert("estocadoEm", agora);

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

    /*
     * ======================================================================
     * RESUMO — contadores com facet excludente
     * ======================================================================
     */

    /** Mantido para chamadas que não precisam de recorte. */
    public PantrySummary resumo(User user) {
        return resumo(user, null, null, null);
    }

    /**
     * Conta os itens da residência por status, local e categoria.
     *
     * ALTERADO: passou a aceitar os mesmos filtros da listagem, e cada dimensão
     * é contada aplicando todos os filtros MENOS o dela própria.
     *
     * O problema que isso resolve: o contador ao lado de um filtro mostrava o
     * total global daquela dimensão, enquanto a lista aplicava todos os filtros
     * ativos. Com "Em dia" e "Geladeira" marcados, o chip dizia "Geladeira 10"
     * e a lista trazia 4. O número não prometia o que o clique entregava.
     *
     * Com facet excludente, cada número é exatamente o que aquele clique vai
     * mostrar:
     *
     * porStatus -> respeita local e busca, ignora status
     * porLocal -> respeita status e busca, ignora local
     * porCategoria -> respeita status, local e busca (categoria não é filtro)
     * total -> respeita todos os filtros
     *
     * Só o servidor pode fazer essa conta: o front tem uma página de 24 itens,
     * não a residência inteira.
     */
    public PantrySummary resumo(User user,
            PantryStatus status,
            PantryLocation location,
            String q) {

        String household = householdDe(user);
        String normalizado = normalizarBusca(q);

        /*
         * Cada faceta tem o seu próprio $match. É isso que torna o facet
         * excludente: o grupo de status não sabe que existe filtro de status,
         * e o grupo de local não sabe que existe filtro de local.
         */
        Document facet = new Document("$facet", new Document()
                .append("porStatus", List.of(
                        match(household, null, location, normalizado),
                        agruparPor("status")))
                .append("porLocal", List.of(
                        match(household, status, null, normalizado),
                        agruparPor("location")))
                .append("porCategoria", List.of(
                        match(household, status, location, normalizado),
                        agruparPor("category")))
                .append("total", List.of(
                        match(household, status, location, normalizado),
                        new Document("$count", "total"))));

        /*
         * O match inicial usa o índice de householdId e reduz o conjunto antes
         * do facet. Redundante com os matches internos, mas é o que evita varrer
         * a coleção inteira para depois descartar.
         */
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("householdId").is(household)),
                ctx -> facet);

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
     * Monta um stage $match com os filtros informados. Campo nulo não entra na
     * query — é assim que a faceta "ignora" a sua própria dimensão.
     */
    private Document match(String household,
            PantryStatus status,
            PantryLocation location,
            String normalizado) {

        Document filtro = new Document("householdId", household);

        if (status != null) {
            filtro.append("status", status.name());
        }
        if (location != null) {
            filtro.append("location", location.name());
        }
        if (normalizado != null) {
            // Prefixo (^) aproveita o índice, igual ao listar().
            filtro.append("normalizedName",
                    Pattern.compile("^" + Pattern.quote(normalizado), Pattern.CASE_INSENSITIVE));
        }

        return new Document("$match", filtro);
    }

    /** Stage $group que conta documentos por um campo. */
    private Document agruparPor(String campo) {
        return new Document("$group", new Document("_id", "$" + campo)
                .append("total", new Document("$sum", 1)));
    }

    /**
     * Normaliza a busca. Devolve null quando não há termo útil, para que o
     * filtro simplesmente não seja aplicado.
     */
    private String normalizarBusca(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }

        String normalizado = TextNormalizer.normalize(q);

        return (normalizado != null && !normalizado.isBlank()) ? normalizado : null;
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

    private static void aplicarEstimativa(PantryItem item, Instant agora) {
        item.setStatus(ConsumptionEstimator.status(item, agora));
        item.setDiasNoEstoque(diasNoEstoque(item, agora));
    }

    /**
     * Dias corridos desde a inclusão, contando pelo calendário de São Paulo.
     * Itens antigos sem estocadoEm usam createdAt; sem nenhuma data, devolve null.
     */
    static Long diasNoEstoque(PantryItem item, Instant agora) {
        Instant inicio = item.getEstocadoEm() != null ? item.getEstocadoEm() : item.getCreatedAt();
        if (inicio == null) {
            return null;
        }
        ZoneId zona = ZoneId.of("America/Sao_Paulo");
        long dias = ChronoUnit.DAYS.between(
                inicio.atZone(zona).toLocalDate(),
                agora.atZone(zona).toLocalDate());
        return Math.max(0L, dias);
    }

    /** Recalcula o status e atualiza o MongoDB somente quando ele mudou. */
    private void sincronizarStatus(PantryItem item) {
        /*
         * ALTERADO (Fase 1): era PantryStatusCalculator.of(quantity, minQuantity).
         * Este é o método chamado pelo aplicarCompra; com uma taxa calibrada ele
         * gravaria um status diferente do que a leitura calcula.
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