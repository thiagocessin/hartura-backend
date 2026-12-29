package com.hartura.notafiscal;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Consulta da NFC-e pela chave de acesso na FiscalAPI.
 *
 * A API devolve tudo em JSON a partir dos 44 dígitos; não precisa de
 * certificado digital e ela já resolve captcha e TLS do portal da SEFAZ — que é
 * justamente o que o backend não consegue fazer sozinho.
 *
 * Duas decisões que valem registro:
 *
 * 1. O status vem no CORPO, sempre com HTTP 200 quando a chave é válida. Tratar
 *    só pelo código HTTP faria "nota não encontrada" parecer sucesso.
 * 2. Cobrança: só {@code ok} é cobrado, e nota CANCELADA volta como ok (é nota
 *    encontrada) e é cobrada. Por isso ela é lida e marcada, não descartada em
 *    silêncio.
 */
@Component
public class FiscalApiProvedor implements ProvedorNotaFiscal {

    private static final String CAMINHO = "/api/consultar-nfce";

    private final RestClient http;
    private final ObjectMapper json;
    private final String chaveApi;
    private final String base;

    public FiscalApiProvedor(
            ObjectMapper json,
            @Value("${hartura.notafiscal.fiscalapi.chave-api:}") String chaveApi,
            @Value("${hartura.notafiscal.fiscalapi.base-url:https://api.fiscalapi.com.br}") String base) {

        this.json = json;
        this.chaveApi = chaveApi;
        this.base = base;

        /*
         * A consulta pode levar até 60s em alguns estados, e a própria API
         * encerra em 95s. O timeout do cliente tem de ser maior que isso,
         * senão desistimos de uma consulta que ia ser cobrada e responder.
         */
        HttpClient cliente = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(cliente);
        fabrica.setReadTimeout(Duration.ofSeconds(100));

        this.http = RestClient.builder()
                .baseUrl(base)
                .requestFactory(fabrica)
                .defaultHeader("X-API-Key", chaveApi == null ? "" : chaveApi.trim())
                .build();
    }

    @Override
    public NotaFiscalLida consultar(ChaveAcesso chave) {
        if (chaveApi == null || chaveApi.isBlank()) {
            throw new NotaIndisponivelException(
                    "A leitura de nota fiscal ainda não está configurada. Peça ao administrador para "
                            + "definir a chave da FiscalAPI.");
        }

        JsonNode resposta;

        try {
            String corpo = http.post()
                    .uri(CAMINHO)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("chave", chave.valor()))
                    .retrieve()
                    .body(String.class);

            resposta = json.readTree(corpo);
        } catch (RestClientException e) {
            throw new NotaIndisponivelException(
                    "Não foi possível consultar a nota agora. Tente de novo em alguns minutos.", e);
        } catch (Exception e) {
            throw new NotaIndisponivelException(
                    "Resposta inesperada ao consultar a nota. Tente de novo.", e);
        }

        String status = texto(resposta, "status");
        String mensagem = texto(resposta, "mensagem");

        return switch (status == null ? "" : status) {
            case "ok" -> converter(resposta, chave);
            case "nao_encontrado" -> throw new NotaNaoEncontradaException(
                    mensagem == null || mensagem.isBlank()
                            ? "Nota não encontrada. Confira a chave e, se o cupom acabou de ser emitido, tente mais tarde."
                            : mensagem);
            case "uf_indisponivel" -> throw new NotaIndisponivelException(
                    "A nota completa ainda não está disponível para este estado.");
            default -> throw new NotaIndisponivelException(
                    mensagem == null || mensagem.isBlank()
                            ? "Não foi possível ler a nota agora. Tente de novo em alguns minutos."
                            : mensagem);
        };
    }

    private NotaFiscalLida converter(JsonNode raiz, ChaveAcesso chave) {
        JsonNode nota = raiz.path("nota");
        JsonNode emitente = nota.path("emitente");
        JsonNode situacao = raiz.path("situacao");

        String codigoSituacao = texto(situacao, "codigo");
        boolean cancelada = "cancelada".equals(codigoSituacao) || "denegada".equals(codigoSituacao);

        Instant emitidaEm = instante(texto(nota, "emissao"));
        BigDecimal valorTotal = decimal(nota, "valor_total");

        List<ItemNota> itens = new ArrayList<>();

        for (JsonNode item : nota.path("itens")) {
            itens.add(new ItemNota(
                    texto(item, "codigo"),
                    texto(item, "descricao"),
                    decimal(item, "quantidade"),
                    texto(item, "unidade"),
                    decimal(item, "valor_unitario"),
                    decimal(item, "valor_total"),
                    texto(item, "codigo_barras"),
                    null));
        }

        return new NotaFiscalLida(
                chave,
                texto(emitente, "razao_social"),
                texto(emitente, "cnpj"),
                emitidaEm,
                valorTotal,
                cancelada,
                ehHomologacao(raiz),
                itens);
    }

    /**
     * Homologação é identificada pela chave começar com {@code fapi_test_}.
     * O campo {@code creditos_cobrados} zero não serve como sinal: nota não
     * encontrada e resposta em cache também não debitam.
     */
    private boolean ehHomologacao(JsonNode raiz) {
        return chaveApi != null && chaveApi.startsWith("fapi_test_");
    }

    private static String texto(JsonNode no, String campo) {
        JsonNode valor = no.path(campo);
        return valor.isMissingNode() || valor.isNull() ? null : valor.asString();
    }

    private static BigDecimal decimal(JsonNode no, String campo) {
        JsonNode valor = no.path(campo);
        return valor.isMissingNode() || valor.isNull() ? null : valor.decimalValue();
    }

    private static Instant instante(String iso) {
        if (iso == null || iso.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(iso).toInstant();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
