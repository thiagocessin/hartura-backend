package com.hartura.suggestion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.hartura.auth.User;
import com.hartura.pantry.ConsumptionEstimator;
import com.hartura.pantry.PantryItem;
import com.hartura.pantry.PantryRepository;
import com.hartura.pantry.PantryStatus;
import com.hartura.purchase.Purchase;
import com.hartura.purchase.Purchase.PurchasedItem;
import com.hartura.purchase.PurchaseRepository;

/**
 * Calcula as sugestões a partir dos dados existentes da despensa e das compras.
 * Esta classe não grava nem altera dados: apenas produz sugestões.
 */
@Component
public class SuggestionEngine {

    /*
     * Quantidade confortável após a reposição:
     * 1,5 vez a quantidade mínima configurada.
     */
    private static final BigDecimal CONFORTABLE_STOCK_FACTOR = new BigDecimal("1.5");

    /*
     * A regra de consumo crescente exige aumento superior a 15%.
     */
    private static final BigDecimal CONSUMPTION_INCREASE_FACTOR = new BigDecimal("1.15");

    /*
     * São necessárias pelo menos três ocorrências de compra para calcular
     * recorrência. Duas compras podem ser apenas coincidência.
     */
    private static final int MIN_PURCHASE_OCCURRENCES = 3;

    /*
     * A sugestão por recorrência aparece quando faltam até três dias para
     * o intervalo médio estimado terminar.
     */
    private static final long REPURCHASE_WARNING_DAYS = 3;

    private final PantryRepository pantryRepository;
    private final PurchaseRepository purchaseRepository;

    public SuggestionEngine(
            PantryRepository pantryRepository,
            PurchaseRepository purchaseRepository) {
        this.pantryRepository = pantryRepository;
        this.purchaseRepository = purchaseRepository;
    }

    /**
     * Executa todas as regras.
     *
     * O LinkedHashMap usa o nome normalizado como chave, evitando duas sugestões
     * para o mesmo produto. Como estoque baixo é calculado primeiro, ele tem
     * prioridade sobre as demais regras.
     */
    public List<Suggestion> calculate(User user, Instant now) {
        String householdId = householdOf(user);
        Map<String, Suggestion> suggestions = new LinkedHashMap<>();

        calculateLowStock(user, householdId, suggestions, now);

        /*
         * O histórico usado pelas regras abrange os últimos seis meses:
         * três meses recentes e três anteriores.
         */
        List<Purchase> purchases = purchaseRepository
                .findByHouseholdIdAndCompletedAtAfterOrderByCompletedAtAsc(
                        householdId,
                        now.minus(180, ChronoUnit.DAYS));

        calculateRepurchaseInterval(
                user,
                householdId,
                suggestions,
                purchases,
                now);

        calculateIncreasingConsumption(
                user,
                householdId,
                suggestions,
                purchases,
                now);

        return new ArrayList<>(suggestions.values());
    }

    /**
     * Encontra os itens em SUFFICIENT ou CRITICAL e sugere a quantidade
     * necessária para voltar ao estoque confortável.
     *
     * ALTERADO: o recorte não usa mais o status GRAVADO no documento.
     *
     * O campo persistido é o da última escrita (hoje, praticamente só a
     * aplicarCompra o atualiza). Quem a tela mostra é a estimativa calculada na
     * leitura, por ConsumptionEstimator. Consultar o campo gravado tinha duas
     * consequências erradas:
     *
     * 1. LOW não é mais produzido pela régua desde que SUFFICIENT entrou no
     *    lugar dele. A consulta pedia LOW e CRITICAL e, na prática, só via
     *    CRITICAL — todo item exatamente no mínimo, que é justamente o gatilho
     *    de compra, ficava de fora.
     * 2. Item cuja estimativa envelheceu para SUFFICIENT ou CRITICAL, mas cujo
     *    campo gravado ainda diz OK, não era sugerido com o argumento certo.
     *
     * Agora o motor vê a residência inteira e aplica a mesma régua da tela. A
     * residência tem dezenas de itens, então carregar tudo e filtrar em memória
     * custa menos que uma consulta que mente.
     */
    private void calculateLowStock(
            User user,
            String householdId,
            Map<String, Suggestion> suggestions,
            Instant now) {

        List<PantryItem> items = pantryRepository.findByHouseholdId(householdId);

        for (PantryItem item : items) {
            PantryStatus status = ConsumptionEstimator.status(item, now);

            if (status != PantryStatus.SUFFICIENT && status != PantryStatus.CRITICAL) {
                continue;
            }

            suggestions.putIfAbsent(
                    item.getNormalizedName(),
                    createSuggestion(
                            user,
                            householdId,
                            item.getId(),
                            item.getName(),
                            item.getNormalizedName(),
                            SuggestionRule.LOW_STOCK,
                            suggestedQuantity(item),
                            item.getUnit(),
                            item.getCategory(),
                            item.getName()
                                    + " está acabando. "
                                    + "Adicionar à próxima lista?",
                            lowStockReason(item, status),
                            now));
        }
    }

    /**
     * Agrupa as ocorrências de compra pelo nome normalizado, calcula o intervalo
     * médio e sugere a recompra quando a data média estiver próxima.
     */
    private void calculateRepurchaseInterval(
            User user,
            String householdId,
            Map<String, Suggestion> suggestions,
            List<Purchase> purchases,
            Instant now) {

        Map<String, List<PurchaseOccurrence>> occurrences = groupOccurrences(purchases);

        for (Map.Entry<String, List<PurchaseOccurrence>> entry : occurrences.entrySet()) {

            List<PurchaseOccurrence> history = entry.getValue();

            if (history.size() < MIN_PURCHASE_OCCURRENCES) {
                continue;
            }

            long totalIntervalDays = 0;

            /*
             * Soma a distância em dias entre compras consecutivas.
             */
            for (int i = 1; i < history.size(); i++) {
                totalIntervalDays += Duration.between(
                        history.get(i - 1).purchasedAt(),
                        history.get(i).purchasedAt()).toDays();
            }

            /*
             * Para três ocorrências existem dois intervalos.
             */
            long averageInterval = Math.round(
                    (double) totalIntervalDays / (history.size() - 1));

            PurchaseOccurrence latest = history.get(history.size() - 1);

            long daysSinceLastPurchase = Duration.between(
                    latest.purchasedAt(),
                    now).toDays();

            /*
             * Somente sugere quando estiver dentro da janela de aviso,
             * incluindo intervalo já ultrapassado.
             */
            long warningStart = Math.max(
                    0,
                    averageInterval - REPURCHASE_WARNING_DAYS);

            if (daysSinceLastPurchase < warningStart) {
                continue;
            }

            String normalizedName = entry.getKey();

            suggestions.putIfAbsent(
                    normalizedName,
                    createSuggestion(
                            user,
                            householdId,
                            latest.pantryItemId(),
                            latest.itemName(),
                            normalizedName,
                            SuggestionRule.REPURCHASE_INTERVAL,
                            latest.quantity(),
                            latest.unit(),
                            latest.category(),
                            latest.itemName()
                                    + " deve precisar de reposição. "
                                    + "Adicionar à próxima lista?",
                            "Você compra "
                                    + latest.itemName()
                                    + " a cada "
                                    + averageInterval
                                    + " dias. A última compra foi há "
                                    + daysSinceLastPurchase
                                    + " dias.",
                            now));
        }
    }

    /**
     * Compara a quantidade consumida nos três meses mais recentes com a
     * quantidade consumida nos três meses anteriores.
     */
    private void calculateIncreasingConsumption(
            User user,
            String householdId,
            Map<String, Suggestion> suggestions,
            List<Purchase> purchases,
            Instant now) {

        Instant recentStart = now.minus(90, ChronoUnit.DAYS);
        Map<String, Consumption> consumptionByItem = new LinkedHashMap<>();

        for (Purchase purchase : purchases) {
            for (PurchasedItem item : purchase.getItems()) {
                if (item.getNormalizedName() == null
                        || purchase.getCompletedAt() == null) {
                    continue;
                }

                Consumption consumption = consumptionByItem.computeIfAbsent(
                        item.getNormalizedName(),
                        ignored -> new Consumption(item));

                BigDecimal quantity = item.getQuantity() != null
                        ? item.getQuantity()
                        : BigDecimal.ONE;

                if (purchase.getCompletedAt().isBefore(recentStart)) {
                    consumption.previous = consumption.previous.add(quantity);
                } else {
                    consumption.recent = consumption.recent.add(quantity);
                }
            }
        }

        for (Map.Entry<String, Consumption> entry : consumptionByItem.entrySet()) {

            Consumption consumption = entry.getValue();

            /*
             * Sem consumo no período anterior não é possível calcular aumento
             * percentual.
             */
            if (consumption.previous.signum() <= 0) {
                continue;
            }

            BigDecimal minimumForSuggestion = consumption.previous
                    .multiply(CONSUMPTION_INCREASE_FACTOR);

            /*
             * O aumento precisa ser estritamente maior que 15%.
             */
            if (consumption.recent.compareTo(minimumForSuggestion) <= 0) {
                continue;
            }

            BigDecimal increase = consumption.recent
                    .multiply(BigDecimal.valueOf(100))
                    .divide(
                            consumption.previous,
                            0,
                            RoundingMode.HALF_UP)
                    .subtract(BigDecimal.valueOf(100));

            String normalizedName = entry.getKey();

            suggestions.putIfAbsent(
                    normalizedName,
                    createSuggestion(
                            user,
                            householdId,
                            null,
                            consumption.itemName,
                            normalizedName,
                            SuggestionRule.INCREASING_CONSUMPTION,
                            consumption.recent,
                            consumption.unit,
                            consumption.category,
                            "O consumo de "
                                    + consumption.itemName
                                    + " aumentou. "
                                    + "Adicionar à próxima lista?",
                            "O consumo aumentou "
                                    + increase
                                    + "% nos últimos três meses.",
                            now));
        }
    }

    /**
     * Converte compras em ocorrências por item. Uma compra pode possuir vários
     * itens, então cada item vira uma ocorrência independente.
     */
    private Map<String, List<PurchaseOccurrence>> groupOccurrences(
            List<Purchase> purchases) {

        Map<String, List<PurchaseOccurrence>> occurrences = new LinkedHashMap<>();

        for (Purchase purchase : purchases) {
            if (purchase.getCompletedAt() == null) {
                continue;
            }

            for (PurchasedItem item : purchase.getItems()) {
                if (item.getNormalizedName() == null) {
                    continue;
                }

                occurrences.computeIfAbsent(
                        item.getNormalizedName(),
                        ignored -> new ArrayList<>())
                        .add(new PurchaseOccurrence(
                                item.getName(),
                                item.getQuantity() != null
                                        ? item.getQuantity()
                                        : BigDecimal.ONE,
                                item.getUnit(),
                                item.getCategory(),
                                purchase.getCompletedAt(),
                                null));
            }
        }

        return occurrences;
    }

    /**
     * Calcula quanto comprar para atingir 1,5 vez o mínimo, garantindo pelo
     * menos uma unidade.
     */
    private BigDecimal suggestedQuantity(PantryItem item) {
        BigDecimal quantity = valueOrZero(item.getQuantity());
        BigDecimal minimum = valueOrZero(item.getMinQuantity());

        return minimum.multiply(CONFORTABLE_STOCK_FACTOR)
                .subtract(quantity)
                .max(BigDecimal.ONE);
    }

    /**
     * Produz a justificativa exibida para sugestões de estoque baixo.
     *
     * ALTERADO: recebe o status já calculado. A frase "Restam X" só é honesta
     * quando o item está abaixo do mínimo; com a quantidade exatamente no
     * mínimo, dizer que "restam" menos do que o mínimo seria falso.
     */
    private String lowStockReason(PantryItem item, PantryStatus status) {
        BigDecimal quantity = valueOrZero(item.getQuantity());
        BigDecimal minimum = valueOrZero(item.getMinQuantity());
        String unidade = item.getUnit() != null ? " " + item.getUnit() : "";

        if (status == PantryStatus.SUFFICIENT) {
            return "Restam "
                    + quantity
                    + unidade
                    + ", exatamente o mínimo configurado de "
                    + minimum
                    + unidade
                    + ".";
        }

        return "Restam "
                + quantity
                + unidade
                + " e o mínimo configurado é "
                + minimum
                + unidade
                + ".";
    }

    /**
     * Centraliza a construção da entidade de sugestão.
     */
    private Suggestion createSuggestion(
            User user,
            String householdId,
            String pantryItemId,
            String itemName,
            String normalizedName,
            SuggestionRule rule,
            BigDecimal suggestedQuantity,
            String unit,
            String category,
            String message,
            String reason,
            Instant shownAt) {

        Suggestion suggestion = new Suggestion();
        suggestion.setOwnerId(user.getId());
        suggestion.setHouseholdId(householdId);
        suggestion.setPantryItemId(pantryItemId);
        suggestion.setItemName(itemName);
        suggestion.setNormalizedName(normalizedName);
        suggestion.setRule(rule);
        suggestion.setAction(SuggestionAction.SHOWN);
        suggestion.setSuggestedQuantity(suggestedQuantity);
        suggestion.setUnit(unit);
        suggestion.setCategory(category);
        suggestion.setMessage(message);
        suggestion.setReason(reason);
        suggestion.setShownAt(shownAt);

        return suggestion;
    }

    /**
     * Evita NullPointerException ao tratar campos antigos sem quantidade.
     */
    private BigDecimal valueOrZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    /**
     * Usa a residência compartilhada quando existir. Caso contrário, usa o
     * próprio usuário como residência.
     */
    private String householdOf(User user) {
        return user.getHouseholdId() != null
                ? user.getHouseholdId()
                : user.getId();
    }

    /**
     * Acumulador temporário do consumo anterior e recente de cada item.
     */
    private static final class Consumption {
        private final String itemName;
        private final String unit;
        private final String category;
        private BigDecimal previous = BigDecimal.ZERO;
        private BigDecimal recent = BigDecimal.ZERO;

        private Consumption(PurchasedItem item) {
            this.itemName = item.getName();
            this.unit = item.getUnit();
            this.category = item.getCategory();
        }
    }

    /**
     * Representação interna de uma ocorrência de compra.
     */
    private record PurchaseOccurrence(
            String itemName,
            BigDecimal quantity,
            String unit,
            String category,
            Instant purchasedAt,
            String pantryItemId) {
    }
}
