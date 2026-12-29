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

                /*
                 * Compara nomes normalizados e não adiciona de novo um item existente.
                 *
                 * ALTERADO: comparação invertida. Se o item da despensa veio
                 * sem normalizedName (documento gravado antes de a
                 * normalização existir), o .equals anterior lançava
                 * NullPointerException em vez de simplesmente não encontrar
                 * correspondência e seguir com a inclusão.
                 */
                String normalizado = item.getNormalizedName();
                boolean jaEstava = normalizado != null && lista.getItems().stream()
                                .anyMatch(i -> normalizado.equals(i.getNormalizedName()));

                if (jaEstava) {
                        return new RepurchaseResponse(lista.getId(), item.getName(), listaCriada, false);
                }

                /*
                 * ALTERADO: mínimo e quantidade podem ser null em documentos
                 * anteriores à Fase 1 — os dois campos nasceram depois da
                 * coleção. O SuggestionEngine já os tratava com valueOrZero;
                 * aqui a chamada direta resultava em NullPointerException, e o
                 * usuário via 500 ao tocar em "Repor".
                 *
                 * Com mínimo zero a diferença fica negativa e o max(ONE)
                 * devolve 1, que é o comportamento desejado: sem mínimo
                 * declarado, repõe uma unidade.
                 */
                BigDecimal quantidade = valorOuZero(item.getMinQuantity())
                                .multiply(FATOR_CONFORTAVEL)
                                .subtract(valorOuZero(item.getQuantity()))
                                .max(BigDecimal.ONE);

                listService.adicionarItem(user, lista.getId(), null, new CreateListRequest.ItemRequest(
                                item.getName(), quantidade, item.getUnit(), item.getCategory(), null));

                return new RepurchaseResponse(lista.getId(), item.getName(), listaCriada, true);
        }

        /** Trata campo ausente em documento antigo como zero. */
        private static BigDecimal valorOuZero(BigDecimal valor) {
                return valor != null ? valor : BigDecimal.ZERO;
        }

        /** Usa a residência do usuário ou, se ausente, seu próprio ID. */
        private String householdDe(User user) {
                return user.getHouseholdId() != null ? user.getHouseholdId() : user.getId();
        }
}
