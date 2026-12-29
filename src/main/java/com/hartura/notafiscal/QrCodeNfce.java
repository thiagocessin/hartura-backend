package com.hartura.notafiscal;

/**
 * Extrai a chave de acesso do texto lido no QR code do cupom.
 *
 * O conteúdo do código é uma URL da SEFAZ cujo parâmetro {@code p} carrega a
 * chave separada por barras verticais. A posição da chave depende da versão do
 * QR code:
 *
 * - versão 3: {@code p=CHAVE|versao|ambiente|...}      (Nota Técnica 2025.001)
 * - versão 2: {@code p=CHAVE|versao|ambiente|CSC|hash}
 * - versão 1: {@code ...?chNFe=CHAVE&...}              (formato antigo)
 *
 * Em vez de confiar na versão, procuramos os 44 dígitos: eles aparecem como
 * primeiro campo de {@code p} em 2 e 3, e como valor de {@code chNFe} em 1. Um
 * cupom emitido em contingência acrescenta campos ao fim, o que não afeta a
 * leitura porque só olhamos o começo.
 *
 * Nada aqui acessa a rede. O texto do QR é dado não confiável vindo de uma
 * câmera: pode ser qualquer coisa, e por isso a saída é chave validada ou
 * exceção — nunca uma string repassada adiante.
 */
public final class QrCodeNfce {

    private static final int TAMANHO_CHAVE = 44;

    private QrCodeNfce() {
    }

    /**
     * @throws ChaveInvalidaException quando o texto não é de uma NFC-e
     */
    public static ChaveAcesso extrair(String textoLido) {
        String candidata = primeiraSequenciaDe44Digitos(textoLido);

        if (candidata == null) {
            throw new ChaveInvalidaException(
                    "Este QR code não parece ser de um cupom fiscal. Confira se apontou para o código do cupom.");
        }

        return new ChaveAcesso(candidata);
    }

    /**
     * Devolve a sequência de exatamente 44 dígitos, ou null.
     *
     * Não usamos "44 dígitos seguidos em qualquer lugar" porque a URL também
     * tem números: só consideramos o começo do valor de {@code p} e o valor de
     * {@code chNFe}, que é onde a especificação coloca a chave.
     */
    static String primeiraSequenciaDe44Digitos(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }

        String chNFe = valorDoParametro(texto, "chNFe");
        if (chNFe != null) {
            String limpa = ChaveAcesso.apenasDigitos(chNFe);
            if (limpa.length() == TAMANHO_CHAVE) {
                return limpa;
            }
        }

        String p = valorDoParametro(texto, "p");
        if (p != null) {
            String primeiroCampo = p.split("\\|", -1)[0].trim();
            String limpa = ChaveAcesso.apenasDigitos(primeiroCampo);
            if (limpa.length() == TAMANHO_CHAVE) {
                return limpa;
            }
        }

        return null;
    }

    /**
     * Valor bruto de um parâmetro de query. Feito à mão, sem URLDecoder: a URL
     * vem de uma câmera e pode não ser uma URL válida; um parser rígido
     * recusaria o cupom por causa do pipe, que não é codificado em muitos
     * emissores.
     */
    private static String valorDoParametro(String texto, String nome) {
        String marcador = nome + "=";
        int inicio = texto.indexOf(marcador);

        if (inicio < 0) {
            return null;
        }

        int de = inicio + marcador.length();
        int ate = de;

        /*
         * Não paramos no espaço: a chave às vezes chega em blocos separados
         * ("3526 1199 ..."), e cortar ali devolveria 22 dígitos e recusaria um
         * cupom legítimo. A limpeza de separadores acontece depois.
         */
        while (ate < texto.length() && texto.charAt(ate) != '&' && texto.charAt(ate) != '#'
                && texto.charAt(ate) != '\n') {
            ate++;
        }

        return ate > de ? texto.substring(de, ate) : null;
    }
}
