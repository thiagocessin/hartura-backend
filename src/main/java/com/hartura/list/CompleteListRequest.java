package com.hartura.list;

/**
 * Corpo opcional de POST /api/lists/{id}/complete.
 *
 * NOVO ARQUIVO: permite ao usuário escolher se os itens comprados
 * entram no estoque. Se o corpo não for enviado, o padrão é enviar,
 * que é o comportamento anterior.
 *
 * Usei Boolean (com B maiúsculo) para distinguir "não informado" de false.
 * O método deveEnviarParaEstoque() trata o null como true.
 * Não usei o nome enviarParaEstoque() porque colidiria com o acessor
 * gerado pelo record.
 */
public record CompleteListRequest(Boolean enviarParaEstoque) {

    /** true quando o corpo não veio ou veio com true. */
    public boolean deveEnviarParaEstoque() {
        return enviarParaEstoque == null || enviarParaEstoque;
    }
}