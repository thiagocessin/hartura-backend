package com.hartura.history;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import com.hartura.auth.User;
import com.hartura.list.ShoppingList;
import com.hartura.purchase.Purchase;

/**
 * Consulta o histórico de compras da residência e calcula os gastos mensais.
 */
@Service
public class HistoryService {

    // Executa as consultas e agregações diretamente no MongoDB.
    private final MongoTemplate mongoTemplate;

    public HistoryService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    /**
     * Lista compras da mais recente para a mais antiga, usando cursor para
     * buscar a próxima página. O tamanho é limitado ao intervalo de 1 a 50.
     */
    public HistoryPage listar(User user, String cursor, int size) {
        String household = householdDe(user);
        int limite = Math.min(Math.max(size, 1), 50);

        Criteria criteria = Criteria.where("householdId").is(household);

        // Usa data e ID como posição; o ID desempata compras com a mesma data.
        Cursor decodificado = decodificar(cursor);
        if (decodificado != null) {
            Criteria anterior = new Criteria().orOperator(
                    Criteria.where("completedAt").lt(decodificado.completedAt()),
                    new Criteria().andOperator(
                            Criteria.where("completedAt").is(decodificado.completedAt()),
                            Criteria.where("_id").lt(new ObjectId(decodificado.id()))));

            criteria = new Criteria().andOperator(criteria, anterior);
        }

        // Busca um registro extra para descobrir se existe outra página.
        Query query = Query.query(criteria)
                .with(Sort.by(Sort.Direction.DESC, "completedAt", "_id"))
                .limit(limite + 1);

        List<Purchase> encontrados = mongoTemplate.find(query, Purchase.class);
        boolean temMais = encontrados.size() > limite;

        List<Purchase> pagina = temMais ? encontrados.subList(0, limite) : encontrados;
        preencherTiposAusentes(pagina, household);

        // O último registro exibido indica onde a próxima página deve continuar.
        String proximo = null;
        if (temMais && !pagina.isEmpty()) {
            Purchase ultimo = pagina.get(pagina.size() - 1);
            proximo = codificar(ultimo.getCompletedAt(), ultimo.getId());
        }

        return new HistoryPage(pagina, proximo, temMais);
    }

    private void preencherTiposAusentes(List<Purchase> compras, String household) {
        List<String> listIds = compras.stream()
                .filter(purchase -> purchase.getListType() == null)
                .map(Purchase::getListId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();

        if (listIds.isEmpty()) {
            return;
        }

        Query query = Query.query(Criteria.where("householdId").is(household)
                .and("id").in(listIds));
        query.fields().include("id").include("type");
        Map<String, ShoppingList.ListType> tiposPorLista = new LinkedHashMap<>();
        mongoTemplate.find(query, ShoppingList.class).forEach(lista ->
                tiposPorLista.put(lista.getId(), lista.getType()));

        compras.stream()
                .filter(purchase -> purchase.getListType() == null)
                .forEach(purchase -> purchase.setListType(tiposPorLista.get(purchase.getListId())));
    }

    /**
     * Agrupa as compras da residência por mês, somando os valores e contando
     * as compras; retorna a série dos últimos seis meses, incluindo o atual.
     */
    public List<MonthlySpend> gastoMensal(User user) {
        String household = householdDe(user);

        // Extrai ano e mês da data de conclusão para agrupar os valores.
        AggregationOperation project = ctx -> new Document("$project", new Document()
                .append("mes", new Document("$dateToString", new Document("format", "%Y-%m")
                        .append("date", "$completedAt")))
                .append("total", 1));

        AggregationOperation group = ctx -> new Document("$group", new Document("_id", "$mes")
                .append("total", new Document("$sum", "$total"))
                .append("compras", new Document("$sum", 1)));

        AggregationOperation sort = ctx -> new Document("$sort", new Document("_id", 1));

        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("householdId").is(household)),
                project, group, sort);

        List<Document> linhas = mongoTemplate.aggregate(aggregation, "purchases", Document.class)
                .getMappedResults();

        Map<String, MonthlySpend> porMes = new LinkedHashMap<>();
        for (Document linha : linhas) {
            String mes = linha.getString("_id");
            BigDecimal total = BigDecimal.valueOf(linha.get("total", Number.class).doubleValue());
            int compras = linha.getInteger("compras", 0);
            porMes.put(mes, new MonthlySpend(mes, total, compras));
        }

        return completarSeisMeses(porMes);
    }

    /** Preenche com zero os meses sem compras e mantém a ordem cronológica. */
    private List<MonthlySpend> completarSeisMeses(Map<String, MonthlySpend> porMes) {
        List<MonthlySpend> serie = new ArrayList<>();
        YearMonth atual = YearMonth.now();

        for (int i = 5; i >= 0; i--) {
            String chave = atual.minusMonths(i).toString();
            serie.add(porMes.getOrDefault(chave, new MonthlySpend(chave, BigDecimal.ZERO, 0)));
        }
        return serie;
    }

    /** Transforma data em milissegundos e ID em um cursor Base64 próprio para URL. */
    private String codificar(Instant completedAt, String id) {
        String bruto = completedAt.toEpochMilli() + "|" + id;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(bruto.getBytes(StandardCharsets.UTF_8));
    }

    /** Recupera a posição do cursor; valor ausente inicia pela primeira página. */
    private Cursor decodificar(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String bruto = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] partes = bruto.split("\\|");
            return new Cursor(Instant.ofEpochMilli(Long.parseLong(partes[0])), partes[1]);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Cursor inválido");
        }
    }

    /** Usa a residência do usuário ou, se ausente, seu próprio ID. */
    private String householdDe(User user) {
        return user.getHouseholdId() != null ? user.getHouseholdId() : user.getId();
    }

    /** Guarda a data e o ID usados como referência para a próxima página. */
    private record Cursor(Instant completedAt, String id) {
    }
}