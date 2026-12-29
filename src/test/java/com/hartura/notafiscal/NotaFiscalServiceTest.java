package com.hartura.notafiscal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.hartura.auth.User;
import com.hartura.list.ListItem;
import com.hartura.pantry.PantryService;

/**
 * O que este servico precisa garantir, na ordem de importancia:
 *
 * 1. A leitura NAO altera estoque. So a aplicacao altera.
 * 2. A mesma nota nao soma duas vezes (o risco real: ler, aplicar, ler de novo).
 * 3. Nota cancelada nao vira estoque, mesmo tendo sido cobrada do provedor.
 * 4. So os itens escolhidos sao aplicados.
 */
@ExtendWith(MockitoExtension.class)
class NotaFiscalServiceTest {

    private static final String CHAVE = "35261199999999000191650010000000011000000017";

    @Mock
    private SimuladorProvedor simulado;

    @Mock
    private FiscalApiProvedor fiscalApi;

    @Mock
    private NotaAplicadaRepository aplicadas;

    @Mock
    private PantryService pantryService;

    private NotaFiscalService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new NotaFiscalService(simulado, fiscalApi, aplicadas, pantryService, "fiscalapi");

        user = new User();
        user.setId("user-1");
        user.setHouseholdId("household-1");
    }

    @Test
    void lerNaoAlteraEstoque() {
        quandoNotaOk();

        NotaFiscalService.LeituraNota leitura = service.ler(user,
                "https://nfce.fazenda.sp.gov.br/qrcode?p=" + CHAVE + "|2|1|1|HASH");

        assertEquals(2, leitura.itens().size());
        assertFalse(leitura.jaAplicada());
        verify(pantryService, never()).aplicarCompra(any(), anyString(), any());
        verify(aplicadas, never()).save(any());
    }

    @Test
    void enriqueceItemComCategoriaEUnidade() {
        quandoNotaOk();

        NotaFiscalService.LeituraNota leitura = service.ler(user, "p=" + CHAVE + "|2|1");

        NotaFiscalService.ItemConferencia cafe = leitura.itens().get(0);
        assertEquals("Café torrado e moído 500g", cafe.descricao());
        assertEquals("Mercearia", cafe.categoria());
        assertEquals("un", cafe.unidade());
    }

    /** Cupom em caixa alta e abreviado: a tela nao deve mostrar isso como esta. */
    @Test
    void apresentaNomeDoCupomDeFormaLehivel() {
        assertEquals("Café torrado e moído 500g", NotaFiscalService.titulo("CAFÉ TORRADO E MOÍDO 500G"));
    }

    @Test
    void aplicarGravaSomenteOsEscolhidos() {
        when(aplicadas.findByHouseholdIdAndChave("household-1", CHAVE)).thenReturn(Optional.empty());
        when(pantryService.aplicarCompra(eq(user), eq("household-1"), any())).thenReturn(1);
        when(aplicadas.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.aplicar(user, CHAVE, List.of(item("Café 500g", "1")));

        ArgumentCaptor<List<ListItem>> captor = ArgumentCaptor.forClass(List.class);
        verify(pantryService).aplicarCompra(eq(user), eq("household-1"), captor.capture());

        assertEquals(1, captor.getValue().size());
        assertEquals("Café 500g", captor.getValue().get(0).getName());
    }

    @Test
    void recusaSegundaAplicacaoDaMesmaNota() {
        when(aplicadas.findByHouseholdIdAndChave("household-1", CHAVE))
                .thenReturn(Optional.of(new NotaAplicada("household-1:" + CHAVE, CHAVE,
                        "household-1", "user-1", "Mercado", 3, 0, Instant.now())));

        NotaJaAplicadaException erro = assertThrows(NotaJaAplicadaException.class,
                () -> service.aplicar(user, CHAVE, List.of(item("Café", "1"))));

        assertTrue(erro.getMessage().contains("já foi aplicada"));
        verify(pantryService, never()).aplicarCompra(any(), anyString(), any());
    }

    /** A segunda leitura da mesma nota avisa em vez de mostrar a lista de novo. */
    @Test
    void leituraRepetidaInformaQueJaFoiAplicada() {
        when(aplicadas.findByHouseholdIdAndChave("household-1", CHAVE))
                .thenReturn(Optional.of(new NotaAplicada("household-1:" + CHAVE, CHAVE,
                        "household-1", "user-1", "Mercado de Homologação", 3, 0, Instant.now())));

        NotaFiscalService.LeituraNota leitura = service.ler(user, "p=" + CHAVE + "|2|1");

        assertTrue(leitura.jaAplicada());
        assertTrue(leitura.itens().isEmpty());
        verify(fiscalApi, never()).consultar(any());
    }

    /** Nota cancelada e cobrada do provedor, mas nao pode virar estoque. */
    @Test
    void recusaNotaCancelada() {
        when(aplicadas.findByHouseholdIdAndChave(anyString(), any())).thenReturn(Optional.empty());
        when(fiscalApi.consultar(any())).thenReturn(new NotaFiscalLida(
                new ChaveAcesso(CHAVE), "Mercado", "99999999000191", Instant.now(),
                new BigDecimal("10"), true, false, List.of(
                        new ItemNota("1", "CAFE", BigDecimal.ONE, "UN",
                                new BigDecimal("10"), new BigDecimal("10"), null, null))));

        NotaFiscalException erro = assertThrows(NotaFiscalException.class,
                () -> service.ler(user, "p=" + CHAVE + "|2|1"));

        assertTrue(erro.getMessage().contains("cancelada"));
        verify(pantryService, never()).aplicarCompra(any(), anyString(), any());
    }

    @Test
    void recusaQuantidadeInvalidaNaAplicacao() {
        when(aplicadas.findByHouseholdIdAndChave("household-1", CHAVE)).thenReturn(Optional.empty());

        assertThrows(NotaFiscalException.class,
                () -> service.aplicar(user, CHAVE, List.of(item("Café", "0"))));
    }

    @Test
    void recusaItemSemNome() {
        when(aplicadas.findByHouseholdIdAndChave("household-1", CHAVE)).thenReturn(Optional.empty());

        assertThrows(NotaFiscalException.class,
                () -> service.aplicar(user, CHAVE, List.of(item("  ", "1"))));
    }

    @Test
    void provedorSimuladoEhUsadoQuandoConfigurado() {
        NotaFiscalService comSimulador = new NotaFiscalService(simulado, fiscalApi, aplicadas,
                pantryService, "simulado");

        when(aplicadas.findByHouseholdIdAndChave(anyString(), any())).thenReturn(Optional.empty());
        when(simulado.consultar(any())).thenReturn(notaOk());

        comSimulador.ler(user, "p=" + CHAVE + "|2|1");

        verify(simulado).consultar(any());
        verify(fiscalApi, never()).consultar(any());
    }

    private void quandoNotaOk() {
        when(aplicadas.findByHouseholdIdAndChave(anyString(), any())).thenReturn(Optional.empty());
        when(fiscalApi.consultar(any())).thenReturn(notaOk());
    }

    private NotaFiscalLida notaOk() {
        return new NotaFiscalLida(
                new ChaveAcesso(CHAVE),
                "Mercado de Homologação",
                "99999999000191",
                Instant.parse("2026-12-29T12:00:00Z"),
                new BigDecimal("30.70"),
                false,
                true,
                List.of(
                        new ItemNota("1", "CAFÉ TORRADO E MOÍDO 500G", BigDecimal.ONE, "UN",
                                new BigDecimal("18.90"), new BigDecimal("18.90"), "7896006712341", null),
                        new ItemNota("2", "LEITE INTEGRAL 1L", new BigDecimal("2"), "UN",
                                new BigDecimal("5.90"), new BigDecimal("11.80"), "7891000312345", null)));
    }

    private NotaFiscalService.ItemConferencia item(String nome, String quantidade) {
        return new NotaFiscalService.ItemConferencia(
                "1", nome, nome.toLowerCase(), new BigDecimal(quantidade), "un",
                new BigDecimal("10"), new BigDecimal("10"), "Mercearia", null, true);
    }
}
