package com.hartura.notafiscal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.hartura.auth.User;
import com.hartura.common.TextNormalizer;
import com.hartura.list.ListItem;
import com.hartura.pantry.PantryService;

/**
 * Orquestra a leitura de um cupom e a aplicação no estoque.
 *
 * A regra de produto que este serviço protege: o cupom NÃO altera o estoque
 * sozinho. Ele produz a lista de itens e a decisão de cada um é do usuário. O
 * serviço só escreve no estoque no aceite, e só nos itens que vieram
 * selecionados.
 */
@Service
public class NotaFiscalService {

    private final ProvedorNotaFiscal provedorSimulado;
    private final ProvedorNotaFiscal provedorFiscalApi;
    private final NotaAplicadaRepository aplicadas;
    private final PantryService pantryService;
    private final String provedorEscolhido;

    public NotaFiscalService(
            SimuladorProvedor simulado,
            FiscalApiProvedor fiscalApi,
            NotaAplicadaRepository aplicadas,
            PantryService pantryService,
            @Value("${hartura.notafiscal.provedor:simulado}") String provedorEscolhido) {

        this.provedorSimulado = simulado;
        this.provedorFiscalApi = fiscalApi;
        this.aplicadas = aplicadas;
        this.pantryService = pantryService;
        this.provedorEscolhido = provedorEscolhido;
    }

    /**
     * Lê o cupom e devolve os itens já enriquecidos com o que a tela precisa:
     * categoria sugerida e quantidade na forma do app.
     *
     * Nada é gravado aqui — a leitura é consulta, e pode ser repetida.
     */
    public LeituraNota ler(User user, String textoQrCode) {
        ChaveAcesso chave = QrCodeNfce.extrair(textoQrCode);

        var anterior = jaAplicada(user, chave);
        if (anterior.isPresent()) {
            return LeituraNota.repetida(chave, anterior.get());
        }

        NotaFiscalLida nota = provedor().consultar(chave);

        if (nota.cancelada()) {
            throw new NotaFiscalException(
                    "Esta nota está cancelada e não pode ir para o estoque. Confira o cupom com a loja.");
        }

        if (nota.itens().isEmpty()) {
            throw new NotaFiscalException(
                    "A nota não trouxe itens. Se o cupom acabou de ser emitido, tente de novo em alguns minutos.");
        }

        List<ItemConferencia> itens = new ArrayList<>();

        for (ItemNota item : nota.itens()) {
            String normalizado = TextNormalizer.normalize(item.descricao());
            String categoria = item.categoria() != null ? item.categoria() : Categorizador.sugerir(item.descricao());

            itens.add(new ItemConferencia(
                    item.codigo(),
                    titulo(item.descricao()),
                    normalizado,
                    item.quantidade() != null ? item.quantidade() : BigDecimal.ONE,
                    Categorizador.unidade(item.unidade()),
                    item.valorUnitario(),
                    item.valorTotal(),
                    categoria,
                    item.codigoBarras(),
                    false));
        }

        return new LeituraNota(
                chave.valor(),
                chave.resumo(),
                nota.emitente(),
                nota.emitidaEm(),
                nota.valorTotal(),
                nota.homologacao(),
                false,
                itens);
    }

    /**
     * Aplica os itens escolhidos no estoque.
     *
     * Os itens chegam do front com tudo o que foi exibido (nome, quantidade,
     * unidade, categoria). Reaproveitar o que o cliente mandou é o que permite
     * a pessoa corrigir um nome estranho do cupom antes de gravar — e evita uma
     * segunda consulta paga só para reler a mesma nota.
     *
     * Reaproveitar também exige cuidado: quantidade negativa e nome vazio são
     * recusados aqui, não no banco.
     */
    public NotaAplicada aplicar(User user, String chaveTexto, List<ItemConferencia> escolhidos) {
        ChaveAcesso chave = new ChaveAcesso(ChaveAcesso.apenasDigitos(chaveTexto));
        String household = householdDe(user);

        if (jaAplicada(user, chave).isPresent()) {
            throw new NotaJaAplicadaException(
                    "Esta nota já foi aplicada ao estoque. Repetir a leitura não soma os itens de novo.");
        }

        if (escolhidos == null) {
            escolhidos = List.of();
        }

        List<ListItem> paraEstoque = new ArrayList<>();

        for (ItemConferencia escolhido : escolhidos) {
            if (escolhido == null || escolhido.descricao() == null || escolhido.descricao().isBlank()) {
                throw new NotaFiscalException("Há item sem nome na seleção.");
            }
            if (escolhido.quantidade() == null || escolhido.quantidade().signum() <= 0) {
                throw new NotaFiscalException(
                        "A quantidade de " + escolhido.descricao() + " precisa ser maior que zero.");
            }

            ListItem item = new ListItem();
            item.setId(java.util.UUID.randomUUID().toString());
            item.setName(escolhido.descricao().trim());
            item.setNormalizedName(TextNormalizer.normalize(escolhido.descricao()));
            item.setQuantity(escolhido.quantidade());
            item.setUnit(escolhido.unidade());
            item.setCategory(escolhido.categoria());
            item.setPrice(escolhido.valorUnitario());
            paraEstoque.add(item);
        }

        int aplicados = paraEstoque.isEmpty()
                ? 0
                : pantryService.aplicarCompra(user, household, paraEstoque);

        NotaAplicada registro = new NotaAplicada(
                household + ":" + chave.valor(),
                chave.valor(),
                household,
                user.getId(),
                null,
                aplicados,
                0,
                Instant.now());

        try {
            return aplicadas.save(registro);
        } catch (DuplicateKeyException e) {
            /*
             * Duas abas aplicando a mesma nota ao mesmo tempo: a segunda bate
             * na chave primária. O estoque já foi somado pela primeira, então a
             * resposta correta é a recusa de duplicidade, não um erro técnico.
             */
            throw new NotaJaAplicadaException(
                    "Esta nota já foi aplicada ao estoque. Repetir a leitura não soma os itens de novo.");
        }
    }

    private java.util.Optional<NotaAplicada> jaAplicada(User user, ChaveAcesso chave) {
        return aplicadas.findByHouseholdIdAndChave(householdDe(user), chave.valor());
    }

    private ProvedorNotaFiscal provedor() {
        return "fiscalapi".equalsIgnoreCase(provedorEscolhido) ? provedorFiscalApi : provedorSimulado;
    }

    /** Nome de cupom vem em caixa alta e abreviado: deixa apresentável na tela. */
    static String titulo(String descricao) {
        if (descricao == null) {
            return null;
        }
        String limpo = descricao.trim().replaceAll("\\s+", " ");
        return limpo.charAt(0) + limpo.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    private String householdDe(User user) {
        return user.getHouseholdId() != null ? user.getHouseholdId() : user.getId();
    }

    /**
     * O que a tela recebe de uma leitura.
     *
     * {@code jaAplicada} existe para a tela poder dizer "você já aplicou esta
     * nota" em vez de fingir que é nova.
     */
    public record LeituraNota(
            String chave,
            String chaveResumo,
            String emitente,
            Instant emitidaEm,
            BigDecimal valorTotal,
            boolean homologacao,
            boolean jaAplicada,
            List<ItemConferencia> itens) {

        static LeituraNota repetida(ChaveAcesso chave, NotaAplicada anterior) {
            return new LeituraNota(
                    chave.valor(),
                    chave.resumo(),
                    anterior.emitente(),
                    anterior.aplicadaEm(),
                    null,
                    false,
                    true,
                    List.of());
        }
    }

    /**
     * Um item na tela de conferência. Todos os campos são necessários para a
     * tela decidir o que mostrar e para o aceite não precisar de nova consulta.
     */
    public record ItemConferencia(
            String codigo,
            String descricao,
            String nomeNormalizado,
            BigDecimal quantidade,
            String unidade,
            BigDecimal valorUnitario,
            BigDecimal valorTotal,
            String categoria,
            String codigoBarras,
            boolean selecionado) {
    }
}
