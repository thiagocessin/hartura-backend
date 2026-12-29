package com.hartura.notafiscal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * O conteudo do QR code vem de uma camera e nao e confiavel: pode ser QR de
 * cardapio, de pix ou de wifi. Estes casos cobrem os tres formatos de NFC-e e o
 * lixo.
 */
class QrCodeNfceTest {

    private static final String CHAVE = "35261199999999000191650010000000011000000017";

    @Test
    void extraiChaveDoFormatoVersao2() {
        String qr = "https://nfce.fazenda.sp.gov.br/qrcode?p=" + CHAVE + "|2|1|1|ABCDEF123456";

        assertEquals(CHAVE, QrCodeNfce.extrair(qr).valor());
    }

    @Test
    void extraiChaveDoFormatoVersao3() {
        String qr = "https://nfce.fazenda.sp.gov.br/qrcode?p=" + CHAVE + "|3|1|1";

        assertEquals(CHAVE, QrCodeNfce.extrair(qr).valor());
    }

    @Test
    void extraiChaveDoFormatoAntigoChNFe() {
        String qr = "https://www.nfce.fazenda.sp.gov.br/consulta?chNFe=" + CHAVE
                + "&nVersao=1&tpAmb=1";

        assertEquals(CHAVE, QrCodeNfce.extrair(qr).valor());
    }

    /** Cupom em contingencia acrescenta campos ao fim: a chave continua em primeiro. */
    @Test
    void extraiChaveDeCupomEmContingencia() {
        String qr = "https://nfce.fazenda.sp.gov.br/qrcode?p=" + CHAVE
                + "|2|1|1|HASH|20261115|2590|123456789";

        assertEquals(CHAVE, QrCodeNfce.extrair(qr).valor());
    }

    @Test
    void aceitaChaveDigitadaComEspacos() {
        String qr = "p=" + CHAVE.substring(0, 22) + " " + CHAVE.substring(22) + "|2|1";

        assertEquals(CHAVE, QrCodeNfce.extrair(qr).valor());
    }

    @Test
    void recusaQrQueNaoEhDeNfce() {
        ChaveInvalidaException erro = assertThrows(ChaveInvalidaException.class,
                () -> QrCodeNfce.extrair("https://exemplo.com/cardapio?mesa=12"));

        assertTrue(erro.getMessage().contains("cupom"));
    }

    @Test
    void recusaTextoVazio() {
        assertThrows(ChaveInvalidaException.class, () -> QrCodeNfce.extrair(""));
        assertThrows(ChaveInvalidaException.class, () -> QrCodeNfce.extrair(null));
    }

    @Test
    void naoConfundeNumeroSoltoComChave() {
        assertNull(QrCodeNfce.primeiraSequenciaDe44Digitos("https://exemplo.com/p?id=123"));
    }
}
