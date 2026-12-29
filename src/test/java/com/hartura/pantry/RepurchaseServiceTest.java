package com.hartura.pantry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.hartura.auth.User;
import com.hartura.list.CreateListRequest;
import com.hartura.list.ListItem;
import com.hartura.list.ListService;
import com.hartura.list.ShoppingList;
import com.hartura.list.ShoppingListRepository;

/**
 * Item da despensa gravado antes da Fase 1 pode vir sem quantidade, sem mínimo
 * ou sem nome normalizado. Repor precisa tolerar isso: antes, qualquer um dos
 * três campos nulos derrubava a requisição com NullPointerException, e a tela
 * mostrava 500 no botão "Repor".
 */
@ExtendWith(MockitoExtension.class)
class RepurchaseServiceTest {

    @Mock
    private PantryRepository pantryRepository;

    @Mock
    private ShoppingListRepository listRepository;

    @Mock
    private ListService listService;

    private RepurchaseService service;
    private User user;
    private ShoppingList lista;

    @BeforeEach
    void setUp() {
        service = new RepurchaseService(pantryRepository, listRepository, listService);

        user = new User();
        user.setId("user-1");
        user.setHouseholdId("household-1");

        lista = new ShoppingList();
        lista.setId("list-1");
        lista.setHouseholdId("household-1");
        lista.setStatus(ShoppingList.ListStatus.ACTIVE);
    }

    @Test
    void repoeQuandoMinimoNaoFoiInformado() {
        PantryItem item = itemDaDespensa(null, new BigDecimal("3"), "cafe");

        when(pantryRepository.findByIdAndHouseholdId("pantry-1", "household-1"))
                .thenReturn(Optional.of(item));
        when(listRepository.findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                "household-1", ShoppingList.ListStatus.ACTIVE))
                .thenReturn(Optional.of(lista));
        when(listService.adicionarItem(eq(user), eq("list-1"), any(), any()))
                .thenReturn(lista);

        RepurchaseResponse resposta = service.repor(user, "pantry-1");

        assertTrue(resposta.itemAdded());
        assertFalse(resposta.listCreated());
        assertEquals(BigDecimal.ONE, quantidadeAdicionada());
    }

    @Test
    void repoeQuandoQuantidadeNaoFoiInformada() {
        PantryItem item = itemDaDespensa(new BigDecimal("2"), null, "cafe");

        when(pantryRepository.findByIdAndHouseholdId("pantry-1", "household-1"))
                .thenReturn(Optional.of(item));
        when(listRepository.findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                "household-1", ShoppingList.ListStatus.ACTIVE))
                .thenReturn(Optional.of(lista));
        when(listService.adicionarItem(eq(user), eq("list-1"), any(), any()))
                .thenReturn(lista);

        RepurchaseResponse resposta = service.repor(user, "pantry-1");

        assertTrue(resposta.itemAdded());
        // mínimo 2 x 1,5 = 3, menos a quantidade desconhecida (zero) = 3
        assertEquals(0, new BigDecimal("3").compareTo(quantidadeAdicionada()));
    }

    @Test
    void repoeItemSemNomeNormalizado() {
        PantryItem item = itemDaDespensa(new BigDecimal("1"), new BigDecimal("4"), null);

        when(pantryRepository.findByIdAndHouseholdId("pantry-1", "household-1"))
                .thenReturn(Optional.of(item));
        when(listRepository.findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                "household-1", ShoppingList.ListStatus.ACTIVE))
                .thenReturn(Optional.of(lista));
        when(listService.adicionarItem(eq(user), eq("list-1"), any(), any()))
                .thenReturn(lista);

        RepurchaseResponse resposta = service.repor(user, "pantry-1");

        assertTrue(resposta.itemAdded());
        // mínimo 1 x 1,5 = 1,5, menor que a quantidade 4: repõe o piso de 1
        assertEquals(0, BigDecimal.ONE.compareTo(quantidadeAdicionada()));
    }

    @Test
    void naoDuplicaItemQueJaEstaNaLista() {
        PantryItem item = itemDaDespensa(new BigDecimal("1"), new BigDecimal("2"), "cafe");

        ListItem existente = new ListItem();
        existente.setName("Café");
        existente.setNormalizedName("cafe");
        lista.getItems().add(existente);

        when(pantryRepository.findByIdAndHouseholdId("pantry-1", "household-1"))
                .thenReturn(Optional.of(item));
        when(listRepository.findFirstByHouseholdIdAndStatusOrderByUpdatedAtDesc(
                "household-1", ShoppingList.ListStatus.ACTIVE))
                .thenReturn(Optional.of(lista));

        RepurchaseResponse resposta = service.repor(user, "pantry-1");

        assertFalse(resposta.itemAdded());
        verify(listService, never()).adicionarItem(any(), anyString(), any(), any());
    }

    private PantryItem itemDaDespensa(BigDecimal minimo, BigDecimal quantidade, String normalizado) {
        PantryItem item = new PantryItem();
        item.setId("pantry-1");
        item.setHouseholdId("household-1");
        item.setName("Café");
        item.setNormalizedName(normalizado);
        item.setUnit("un");
        item.setCategory("Mercearia");
        item.setMinQuantity(minimo);
        item.setQuantity(quantidade);
        return item;
    }

    private BigDecimal quantidadeAdicionada() {
        ArgumentCaptor<CreateListRequest.ItemRequest> captor =
                ArgumentCaptor.forClass(CreateListRequest.ItemRequest.class);
        verify(listService).adicionarItem(eq(user), eq("list-1"), any(), captor.capture());
        return captor.getValue().quantity();
    }
}
