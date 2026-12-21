package com.hartura.suggestion;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.hartura.auth.User;
import com.hartura.list.CreateListRequest;
import com.hartura.list.ListService;
import com.hartura.list.ShoppingList;
import com.hartura.list.ShoppingListRepository;

@Service
public class SuggestionService {

    /**
     * Sugestão recusada não volta durante sete dias.
     */
    private static final long DISMISSAL_DAYS = 7;

    private final SuggestionRepository suggestionRepository;
    private final ShoppingListRepository shoppingListRepository;
    private final SuggestionEngine suggestionEngine;
    private final ListService listService;

    public SuggestionService(
            SuggestionRepository suggestionRepository,
            ShoppingListRepository shoppingListRepository,
            SuggestionEngine suggestionEngine,
            ListService listService) {
        this.suggestionRepository = suggestionRepository;
        this.shoppingListRepository = shoppingListRepository;
        this.suggestionEngine = suggestionEngine;
        this.listService = listService;
    }

    /**
     * Calcula as sugestões atuais do usuário.
     *
     * Itens recusados há menos de sete dias são ignorados. Itens que já estão
     * na lista ativa também não são sugeridos novamente.
     *
     * Quando uma sugestão já está persistida como SHOWN, o registro existente
     * é reutilizado para evitar duplicação e preservar o ID da sugestão.
     */
    public List<SuggestionResponse> list(User user) {
        Instant now = Instant.now();
        String householdId = householdOf(user);

        ShoppingList activeList = findActiveList(householdId);
        List<Suggestion> calculated = suggestionEngine.calculate(user, now);
        List<SuggestionResponse> response = new ArrayList<>();

        for (Suggestion candidate : calculated) {
            if (isAlreadyOnActiveList(activeList, candidate.getNormalizedName())) {
                continue;
            }

            if (isDismissed(householdId, candidate.getNormalizedName(), now)) {
                continue;
            }

            Suggestion persisted = suggestionRepository
                    .findFirstByHouseholdIdAndNormalizedNameAndActionOrderByShownAtDesc(
                            householdId,
                            candidate.getNormalizedName(),
                            SuggestionAction.SHOWN)
                    .orElseGet(() -> suggestionRepository.save(candidate));

            response.add(SuggestionResponse.from(persisted));
        }

        return response;
    }

    /**
     * Aceita uma sugestão e adiciona seu item à lista ativa mais recente.
     *
     * Se o usuário não possuir lista ativa, cria "Compra da semana".
     * Se o item já estiver na lista, apenas registra a aceitação.
     */
    public SuggestionAcceptResponse accept(User user, String suggestionId) {
        Suggestion suggestion = findSuggestion(user, suggestionId);
        requireShown(suggestion);

        String householdId = householdOf(user);
        ShoppingList activeList = findActiveList(householdId);

        boolean listCreated = false;

        if (activeList == null) {
            activeList = listService.criar(
                    user,
                    new CreateListRequest(
                            "Compra da semana",
                            ShoppingList.ListType.ONE_OFF,
                            null));
            listCreated = true;
        }

        boolean itemAdded = false;

        if (!isAlreadyOnActiveList(
                activeList,
                suggestion.getNormalizedName())) {

            listService.adicionarItem(
                    user,
                    activeList.getId(),
                    null,
                    new CreateListRequest.ItemRequest(
                            suggestion.getItemName(),
                            suggestion.getSuggestedQuantity(),
                            suggestion.getUnit(),
                            suggestion.getCategory(),
                            null));

            itemAdded = true;
        }

        Instant now = Instant.now();
        suggestion.setAction(SuggestionAction.ACCEPTED);
        suggestion.setActedAt(now);
        suggestion.setDismissedUntil(null);
        suggestionRepository.save(suggestion);

        return new SuggestionAcceptResponse(
                suggestion.getId(),
                activeList.getId(),
                suggestion.getItemName(),
                listCreated,
                itemAdded);
    }

    /**
     * Recusa uma sugestão e impede que o mesmo item volte por sete dias.
     */
    public SuggestionResponse dismiss(User user, String suggestionId) {
        Suggestion suggestion = findSuggestion(user, suggestionId);
        requireShown(suggestion);

        Instant now = Instant.now();

        suggestion.setAction(SuggestionAction.DISMISSED);
        suggestion.setActedAt(now);
        suggestion.setDismissedUntil(
                now.plus(DISMISSAL_DAYS, ChronoUnit.DAYS));

        return SuggestionResponse.from(
                suggestionRepository.save(suggestion));
    }

    /**
     * A busca sempre inclui householdId. Um ID pertencente a outra residência
     * recebe 404, sem revelar que a sugestão existe.
     */
    private Suggestion findSuggestion(User user, String suggestionId) {
        return suggestionRepository
                .findByIdAndHouseholdId(
                        suggestionId,
                        householdOf(user))
                .orElseThrow(() -> new SuggestionNaoEncontradaException(suggestionId));
    }

    /**
     * Impede aceitar ou recusar duas vezes a mesma sugestão.
     */
    private void requireShown(Suggestion suggestion) {
        if (suggestion.getAction() != SuggestionAction.SHOWN) {
            throw new IllegalStateException(
                    "A sugestão já foi respondida");
        }
    }

    /**
     * Verifica se existe uma recusa ainda válida para o item.
     */
    private boolean isDismissed(
            String householdId,
            String normalizedName,
            Instant now) {

        return suggestionRepository
                .existsByHouseholdIdAndNormalizedNameAndActionAndDismissedUntilAfter(
                        householdId,
                        normalizedName,
                        SuggestionAction.DISMISSED,
                        now);
    }

    /**
     * Evita sugerir um item que já está na lista ativa.
     */
    private boolean isAlreadyOnActiveList(
            ShoppingList list,
            String normalizedName) {

        if (list == null || normalizedName == null) {
            return false;
        }

        return list.getItems().stream()
                .anyMatch(item -> normalizedName.equals(item.getNormalizedName()));
    }

    /**
     * A lista ativa mais recente será o destino padrão das sugestões aceitas.
     */
    private ShoppingList findActiveList(String householdId) {
        return shoppingListRepository
                .findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                        householdId,
                        ShoppingList.ListStatus.ACTIVE)
                .orElse(null);
    }

    /**
     * Usa a residência compartilhada quando existir; caso contrário, usa o ID
     * do próprio usuário.
     */
    private String householdOf(User user) {
        return user.getHouseholdId() != null
                ? user.getHouseholdId()
                : user.getId();
    }
}