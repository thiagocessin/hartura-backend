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

        return new PageImpl<>(itens, pageable, total);
    }

    /**
     * Busca pelo ID dentro da residência ou informa que o item não foi encontrado.
     */
    public PantryItem buscar(User user, String id) {
        return repository.findByIdAndHouseholdId(id, householdDe(user))
                .orElseThrow(() -> new PantryItemNaoEncontradoException());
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
        item.setStatus(PantryStatusCalculator.of(item.getQuantity(), item.getMinQuantity()));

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
        if (request.quantity() != null)
            item.setQuantity(request.quantity());
        if (request.unit() != null)
            item.setUnit(request.unit());
        if (request.category() != null)
            item.setCategory(request.category());
        if (request.location() != null)
            item.setLocation(request.location());
        if (request.minQuantity() != null)
            item.setMinQuantity(request.minQuantity());

        item.setStatus(PantryStatusCalculator.of(item.getQuantity(), item.getMinQuantity()));
        return repository.save(item);
    }

    /** Substitui a quantidade por um valor não negativo e recalcula o status. */
    public PantryItem ajustarQuantidade(User user, String id, BigDecimal quantidade) {
        if (quantidade == null || quantidade.signum() < 0) {
            throw new IllegalArgumentException("A quantidade não pode ser negativa");
        }
        PantryItem item = buscar(user, id);
        item.setQuantity(quantidade);
        item.setStatus(PantryStatusCalculator.of(item.getQuantity(), item.getMinQuantity()));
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

    /** Recalcula o status e atualiza o MongoDB somente quando ele mudou. */
    private void sincronizarStatus(PantryItem item) {
        PantryStatus calculado = PantryStatusCalculator.of(item.getQuantity(), item.getMinQuantity());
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