package com.hartura.pantry;

import java.math.BigDecimal;

import org.springframework.stereotype.Service;

import com.hartura.auth.User;
import com.hartura.list.CreateListRequest;
import com.hartura.list.ListService;
import com.hartura.list.ShoppingList;
import com.hartura.list.ShoppingListRepository;

/**
 * Adiciona à lista de compras um item da despensa para reposição, evitando
 * duplicá-lo na lista ativa escolhida.
 */
@Service
public class RepurchaseService {

        // A quantidade sugerida tem como referência 1,5 vez o estoque mínimo.
        private static final BigDecimal FATOR_CONFORTAVEL = new BigDecimal("1.5");

        // Acessa a despensa e as listas e delega a criação e alteração ao ListService.
        private final PantryRepository pantryRepository;
        private final ShoppingListRepository listRepository;
        private final ListService listService;

        public RepurchaseService(PantryRepository pantryRepository,
                        ShoppingListRepository listRepository,
                        ListService listService) {
                this.pantryRepository = pantryRepository;
                this.listRepository = listRepository;
                this.listService = listService;
        }

        /**
         * Busca o item na residência do usuário e usa a lista ativa atualizada mais
         * recentemente; se não houver uma, cria "Compra da semana".
         * Retorna o ID da lista, o nome do item e indicadores de criação e adição.
         */
        public RepurchaseResponse repor(User user, String pantryItemId) {
                String household = householdDe(user);

                PantryItem item = pantryRepository.findByIdAndHouseholdId(pantryItemId, household)
                                .orElseThrow(() -> new PantryItemNaoEncontradoException());

                ShoppingList lista = listRepository
                                .findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                                                household, ShoppingList.ListStatus.ACTIVE)
                                .orElse(null);

                boolean listaCriada = false;
                if (lista == null) {
                        lista = listService.criar(user, new CreateListRequest(
                                        "Compra da semana", ShoppingList.ListType.ONE_OFF, null));
                        listaCriada = true;
                }

                // Compara nomes normalizados e não adiciona novamente um item existente.
                boolean jaEstava = lista.getItems().stream()
                                .anyMatch(i -> item.getNormalizedName().equals(i.getNormalizedName()));

                if (jaEstava) {
                        return new RepurchaseResponse(lista.getId(), item.getName(), listaCriada, false);
                }

                // Sugere a diferença até 1,5 vez o mínimo, com pelo menos uma unidade.
                BigDecimal falta = item.getMinQuantity().multiply(FATOR_CONFORTAVEL)
                                .subtract(item.getQuantity());
                BigDecimal quantidade = falta.max(BigDecimal.ONE);

                listService.adicionarItem(user, lista.getId(), null, new CreateListRequest.ItemRequest(
                                item.getName(), quantidade, item.getUnit(), item.getCategory(), null));

                return new RepurchaseResponse(lista.getId(), item.getName(), listaCriada, true);
        }

        /** Usa a residência do usuário ou, se ausente, seu próprio ID. */
        private String householdDe(User user) {
                return user.getHouseholdId() != null ? user.getHouseholdId() : user.getId();
        }
}