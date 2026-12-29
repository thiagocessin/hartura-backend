package com.hartura.notafiscal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * A chave e o filtro entre "texto de camera" e "consulta paga". Validar aqui e
 * que evita gastar consulta com QR de outro produto.
 */
class ChaveAcessoTest {

    /** Chave ficticia do manual, com DV correto (modelo 65, SP). */
    private static final String VALIDA = "35261199999999000191650010000000011000000017";

    @Test
    void aceitaChaveValida() {
        ChaveAcesso chave = new ChaveAcesso(VALIDA);

        assertEquals(VALIDA, chave.valor());
        assertEquals(35, chave.uf());
        assertEquals("99999999000191", chave.cnpjEmitente());
    }

    @Test
    void resumeOsUltimosSeisDigitos() {
        assertEquals("...000017", new ChaveAcesso(VALIDA).resumo());
    }

    @Test
    void recusaTamanhoDiferenteDe44() {
        assertThrows(ChaveInvalidaException.class, () -> new ChaveAcesso("123"));
    }

    @Test
    void recusaLetras() {
        assertThrows(ChaveInvalidaException.class,
                () -> new ChaveAcesso("3526119999999900019165001000000001100000001X"));
    }

    @Test
    void recusaDigitoVerificadorErrado() {
        String errada = VALIDA.substring(0, 43) + "0";

        ChaveInvalidaException erro = assertThrows(ChaveInvalidaException.class,
                () -> new ChaveAcesso(errada));

        assertTrue(erro.getMessage().contains("nao confere") || erro.getMessage().contains("não confere"));
    }

    /** Chave de NF-e (modelo 55) tem 44 digitos e DV valido, mas nao e cupom. */
    @Test
    void recusaModeloDiferenteDeNfce() {
        String modelo55 = "35261199999999000191550010000000011000000073";

        ChaveInvalidaException erro = assertThrows(ChaveInvalidaException.class,
                () -> new ChaveAcesso(modelo55));

        assertTrue(erro.getMessage().contains("cupom fiscal"));
    }

    @Test
    void removeSeparadores() {
        assertEquals(VALIDA, ChaveAcesso.apenasDigitos(
                "3526 1199 9999 9900 0191 6500 1000 0000 0110 0000 0017"));
    }
}
