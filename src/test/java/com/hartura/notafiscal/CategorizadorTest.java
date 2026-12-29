package com.hartura.notafiscal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** Descricao de cupom e hostil; a categoria sugerida evita classificar 20 itens na mao. */
class CategorizadorTest {

    @Test
    void classificaItensComunsDeCupom() {
        assertEquals("Mercearia", Categorizador.sugerir("CAFE TORRADO E MOIDO 500G"));
        assertEquals("Frios", Categorizador.sugerir("LEITE INTEGRAL 1L"));
        assertEquals("Hortifruti", Categorizador.sugerir("BANANA PRATA KG"));
        assertEquals("Limpeza", Categorizador.sugerir("DETERGENTE 500ML"));
        assertEquals("Carnes", Categorizador.sugerir("PEITO DE FRANGO KG"));
        assertEquals("Higiene", Categorizador.sugerir("PAPEL HIGIENICO 12 ROLOS"));
    }

    /**
     * A ordem das regras existe por causa destes dois: se Mercearia viesse
     * antes, "sabao em po" cairia nela errado.
     */
    @Test
    void respeitaOrdemDasRegras() {
        assertEquals("Limpeza", Categorizador.sugerir("SABAO EM PO 1KG"));
        assertEquals("Bebidas", Categorizador.sugerir("CAFE SOLUVEL 100G"));
    }

    /** Null e resposta legitima: inventar categoria esconde o item a classificar. */
    @Test
    void devolveNullQuandoNaoReconhece() {
        assertNull(Categorizador.sugerir("PRODUTO ESPECIAL DA LOJA 12345"));
        assertNull(Categorizador.sugerir(null));
    }

    @Test
    void traduzUnidadeDaNotaParaAFormaCurta() {
        assertEquals("kg", Categorizador.unidade("KG"));
        assertEquals("kg", Categorizador.unidade("KILO"));
        assertEquals("un", Categorizador.unidade("UN"));
        assertEquals("L", Categorizador.unidade("LITRO"));
        assertEquals("un", Categorizador.unidade(null));
        assertEquals("un", Categorizador.unidade("XPTO"));
    }
}
