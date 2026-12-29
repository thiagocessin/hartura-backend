package com.hartura.notafiscal;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import com.hartura.common.TextNormalizer;

/**
 * Sugere categoria por palavra-chave no nome do item.
 *
 * A descrição de cupom é hostil: vem em maiúsculas, abreviada, com marca e
 * embalagem coladas ("CAFE TORRADO E MOIDO 500G"). Pedir que a pessoa
 * classifique 20 itens na mão anularia o ganho de ler a nota, então a categoria
 * é deduzida e vai para a tela como sugestão — sempre editável depois no
 * estoque.
 *
 * A ordem importa: "sabao em po" precisa ser Limpeza, não Mercearia, e
 * "leite condensado" precisa ser Mercearia, não Frios. Por isso a lista é
 * percorrida de cima para baixo e a primeira regra que casa vence.
 */
public final class Categorizador {

    /** Categorias alinhadas com as sugestões já usadas na tela de estoque. */
    private static final Map<String, String[]> REGRAS = new LinkedHashMap<>();

    static {
        REGRAS.put("Limpeza", new String[] {
                "sabao", "detergente", "amaciante", "desinfetante", "agua sanitaria",
                "multiuso", "limpa vidro", "esponja", "saco de lixo", "alvejante" });

        REGRAS.put("Higiene", new String[] {
                "papel higienico", "shampoo", "condicionador", "sabonete", "creme dental",
                "escova de dente", "desodorante", "fralda", "absorvente" });

        REGRAS.put("Bebidas", new String[] {
                "refrigerante", "cerveja", "vinho", "suco", "agua mineral", "cafe soluvel",
                "cha ", "energetico", "vodka", "whisky" });

        REGRAS.put("Carnes", new String[] {
                "carne", "frango", "file", "picanha", "alcatra", "costela", "linguica",
                "salsicha", "bacon", "peixe", "tilapia", "salmao", "camarao", "peru",
                "bovina", "suina", "mortadela", "presunto", "salame" });

        REGRAS.put("Hortifruti", new String[] {
                "banana", "maca", "laranja", "limao", "tomate", "batata", "cebola",
                "alface", "cenoura", "abobrinha", "brocolis", "mamao", "melancia",
                "uva", "manga", "pera", "morango", "abacaxi", "alho", "pimentao",
                "cheiro verde", "salsinha", "couve", "beterraba", "chuchu", "pepino" });

        REGRAS.put("Congelados", new String[] {
                "congelad", "sorvete", "pizza congelada", "nuggets", "batata frita congelada" });

        REGRAS.put("Frios", new String[] {
                "leite", "iogurte", "queijo", "manteiga", "margarina", "requeijao",
                "cream cheese", "ovo", "mussarela", "prato", "ricota", "nata" });

        REGRAS.put("Mercearia", new String[] {
                "arroz", "feijao", "macarrao", "farinha", "acucar", "sal ", "oleo",
                "vinagre", "molho", "extrato", "atum", "milho", "ervilha", "azeite",
                "cafe", "achocolatado", "bolacha", "biscoito", "pao", "aveia", "granola",
                "cereal", "mel", "geleia", "doce", "chocolate", "tempero",
                "caldo", "maionese", "ketchup", "mostarda", "leite condensado",
                "creme de leite", "pipoca", "salgadinho" });
    }

    private Categorizador() {
    }

    /**
     * Categoria sugerida, ou null quando nenhuma palavra-chave casa. Null é
     * resposta legítima: inventar "Mercearia" para tudo esconderia o item que
     * precisa de classificação e poluiria a busca por categoria no estoque.
     */
    public static String sugerir(String descricao) {
        String normalizado = TextNormalizer.normalize(descricao);

        if (normalizado == null) {
            return null;
        }

        String cercado = " " + normalizado + " ";

        for (Map.Entry<String, String[]> regra : REGRAS.entrySet()) {
            for (String palavra : regra.getValue()) {
                // "cha " tem espaço para não casar "chave"; o resto casa por prefixo de palavra.
                if (cercado.contains(" " + palavra) || normalizado.startsWith(palavra)) {
                    return regra.getKey();
                }
            }
        }

        return null;
    }

    /** Unidade da nota (UN, KG, L) traduzida para a forma curta do app. */
    public static String unidade(String bruta) {
        if (bruta == null || bruta.isBlank()) {
            return "un";
        }

        return switch (bruta.trim().toUpperCase(Locale.ROOT)) {
            case "KG", "KGM", "QUILO", "KILO", "KILOS" -> "kg";
            case "G", "GR", "GRAMA" -> "g";
            case "L", "LT", "LITRO", "LITROS" -> "L";
            case "ML", "MILILITRO" -> "ml";
            case "UN", "UND", "UNID", "UNIDADE", "PC", "PCT" -> "un";
            case "CX", "CAIXA" -> "caixa";
            case "DZ", "DUZIA" -> "dúzia";
            default -> "un";
        };
    }
}
