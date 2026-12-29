package com.hartura.notafiscal;

/**
 * Chave de acesso da NFC-e: 44 dígitos, modelo 65.
 *
 * A chave é a única informação confiável que sai do QR code — o resto do
 * conteúdo do código é URL, versão, ambiente e hash. Por isso ela é validada
 * aqui, antes de qualquer chamada externa: uma chave com dígito verificador
 * errado não deve gastar consulta paga nem virar erro confuso depois.
 *
 * Leiaute (Manual de especificações técnicas do DANFE NFC-e):
 * 1-2 UF | 3-6 AAMM | 7-20 CNPJ | 21-22 modelo | 23-25 série
 * 26-34 número | 35 tipo de emissão | 36-43 código | 44 DV (módulo 11)
 */
public record ChaveAcesso(String valor) {

    public static final int TAMANHO = 44;
    private static final int MODELO_NFCE = 65;

    public ChaveAcesso {
        if (valor == null || valor.length() != TAMANHO || !valor.chars().allMatch(Character::isDigit)) {
            throw new ChaveInvalidaException("A chave de acesso precisa ter 44 dígitos.");
        }
        if (!digitoVerificadorConfere(valor)) {
            throw new ChaveInvalidaException("A chave de acesso não confere. Confira os números do cupom.");
        }
        if (modelo(valor) != MODELO_NFCE) {
            throw new ChaveInvalidaException(
                    "Esta chave não é de um cupom fiscal (NFC-e). Confira o código do cupom.");
        }
    }

    /** UF que emitiu a nota, pelos dois primeiros dígitos. */
    public int uf() {
        return Integer.parseInt(valor.substring(0, 2));
    }

    public String cnpjEmitente() {
        return valor.substring(6, 20);
    }

    /** Últimos seis dígitos, para exibir sem poluir a tela. */
    public String resumo() {
        return "…" + valor.substring(TAMANHO - 6);
    }

    static int modelo(String chave) {
        return Integer.parseInt(chave.substring(20, 22));
    }

    /**
     * Módulo 11 do manual: pesos 2 a 9 da direita para a esquerda sobre os 43
     * primeiros dígitos; resto 0 ou 1 dá DV 0, senão DV = 11 - resto.
     */
    static boolean digitoVerificadorConfere(String chave) {
        int soma = 0;
        int peso = 2;

        for (int i = TAMANHO - 2; i >= 0; i--) {
            soma += Character.getNumericValue(chave.charAt(i)) * peso;
            peso = peso == 9 ? 2 : peso + 1;
        }

        int resto = soma % 11;
        int esperado = (resto == 0 || resto == 1) ? 0 : 11 - resto;

        return esperado == Character.getNumericValue(chave.charAt(TAMANHO - 1));
    }

    /** Aceita a chave com espaços, pontos ou blocos de quatro dígitos. */
    public static String apenasDigitos(String bruto) {
        return bruto == null ? "" : bruto.replaceAll("\\D", "");
    }
}
