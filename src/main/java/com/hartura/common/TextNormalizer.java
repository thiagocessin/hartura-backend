package com.hartura.common;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Normaliza textos para facilitar comparações: remove acentos e espaços nas
 * extremidades, converte para minúsculas e reduz espaços consecutivos a um.
 * Valores nulos ou em branco resultam em {@code null}.
 */
public final class TextNormalizer {

    private TextNormalizer() {
    }

    public static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String semAcento = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
        return semAcento.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ");
    }
}