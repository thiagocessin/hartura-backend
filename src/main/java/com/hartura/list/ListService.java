package com.hartura.list;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import com.hartura.auth.User;
import com.hartura.common.TextNormalizer;

@Service
public class ListService {

    private final ShoppingListRepository repository;
    private final ListCompletionService completionService;

    public ListService(ShoppingListRepository repository,
            ListCompletionService completionService) {
        this.repository = repository;
        this.completionService = completionService;
    }

    public ShoppingList criar(User user, CreateListRequest request) {
        exigirNome(request.name());

        ShoppingList lista = new ShoppingList();
        lista.setOwnerId(user.getId());
        lista.setHouseholdId(householdDe(user));
        lista.setName(request.name().trim());
        lista.setType(request.type() != null ? request.type() : ShoppingList.ListType.ONE_OFF);
        lista.setStatus(ShoppingList.ListStatus.ACTIVE);

        if (request.items() != null) {
            request.items().forEach(item -> lista.getItems().add(novoItem(item)));
        }
        return comTotal(repository.save(lista));
    }

    public Page<ShoppingList> listar(User user,
            ShoppingList.ListStatus status,
            Pageable pageable) {
        String household = householdDe(user);
        Page<ShoppingList> pagina = status == null
                ? repository.findByHouseholdId(household, pageable)
                : repository.findByHouseholdIdAndStatus(household, status, pageable);

        pagina.forEach(this::comTotal);
        return pagina;
    }

    /**
     * Listas que o usuário criou em outra casa (depois de sair ou ser removido).
     * São somente leitura: edição e conclusão continuam bloqueadas, porque
     * buscarDoUsuario só enxerga a casa atual.
     */
    public Page<ShoppingList> historicoDoMembro(User user, Pageable pageable) {
        Page<ShoppingList> pagina = repository.findByOwnerIdAndHouseholdIdNot(
                user.getId(), householdDe(user), pageable);

        pagina.forEach(this::comTotal);
        return pagina;
    }

    public ShoppingList buscar(User user, String id) {
        return comTotal(buscarDoUsuario(user, id));
    }

    /*
     * ALTERADO: ao reativar uma lista concluída (COMPLETED -> ACTIVE), os itens
     * voltam desmarcados. Reativar inicia uma nova compra; sem isso, a tela de
     * compras abria com os itens da compra anterior já marcados.
     */
    public ShoppingList atualizar(User user, String id, PatchListRequest request) {
        ShoppingList lista = buscarDoUsuario(user, id);
        conferirVersao(lista, request.version());

        if (request.name() != null) {
            exigirNome(request.name());
            lista.setName(request.name().trim());
        }
        if (request.type() != null) {
            lista.setType(request.type());
        }
        if (request.status() != null) {
            boolean reativando = request.status() == ShoppingList.ListStatus.ACTIVE
                    && lista.getStatus() == ShoppingList.ListStatus.COMPLETED;

            lista.setStatus(request.status());

            if (reativando) {
                lista.getItems().forEach(item -> item.setChecked(false));
            }
        }
        return comTotal(repository.save(lista));
    }

    public void remover(User user, String id) {
        repository.delete(buscarDoUsuario(user, id));
    }

    // ALTERADO: recebe a versão do header If-Match (opcional).
    public ShoppingList adicionarItem(User user,
            String listId,
            Long versao,
            CreateListRequest.ItemRequest request) {
        exigirNome(request.name());

        ShoppingList lista = buscarDoUsuario(user, listId);
        conferirVersao(lista, versao);
        lista.getItems().add(novoItem(request));
        return comTotal(repository.save(lista));
    }

    // ALTERADO: confere a versão enviada no corpo antes de alterar o item.
    public ShoppingList atualizarItem(User user,
            String listId,
            String itemId,
            PatchItemRequest request) {
        ShoppingList lista = buscarDoUsuario(user, listId);
        conferirVersao(lista, request.version());
        ListItem item = encontrarItem(lista, itemId);

        if (request.name() != null && !request.name().isBlank()) {
            item.setName(request.name().trim());
            item.setNormalizedName(TextNormalizer.normalize(request.name()));
        }
        if (request.quantity() != null)
            item.setQuantity(request.quantity());
        if (request.unit() != null)
            item.setUnit(request.unit());
        if (request.category() != null)
            item.setCategory(request.category());
        if (request.checked() != null)
            item.setChecked(request.checked());
        if (request.price() != null)
            item.setPrice(request.price());
        if (request.notes() != null)
            item.setNotes(request.notes());

        return comTotal(repository.save(lista));
    }

    // ALTERADO: recebe a versão do header If-Match (opcional).
    public ShoppingList removerItem(User user,
            String listId,
            String itemId,
            Long versao) {
        ShoppingList lista = buscarDoUsuario(user, listId);
        conferirVersao(lista, versao);
        lista.getItems().removeIf(item -> item.getId().equals(itemId));
        return comTotal(repository.save(lista));
    }

    // Corpo opcional: sem corpo (request == null) ou com enviarParaEstoque ausente,
    // o padrão é enviar ao estoque.
    public CompleteListResponse completar(User user,
            String listId,
            String idempotencyKey,
            CompleteListRequest request) {
        boolean enviarParaEstoque = request == null || request.deveEnviarParaEstoque();

        return completionService.completar(user, listId, idempotencyKey, enviarParaEstoque);
    }

    private ShoppingList buscarDoUsuario(User user, String id) {
        return repository.findByIdAndHouseholdId(id, householdDe(user))
                .orElseThrow(() -> new ListaNaoEncontradaException(id));
    }

    // Compara a versão que o cliente leu com a versão atual da lista.
    // Se o cliente não enviou versão (null), a alteração segue sem essa checagem.
    // Lança IllegalStateException, que o GlobalExceptionHandler devolve como 409.
    private void conferirVersao(ShoppingList lista, Long versaoCliente) {
        if (versaoCliente != null && !versaoCliente.equals(lista.getVersion())) {
            throw new IllegalStateException(
                    "Esta lista foi alterada por outra pessoa. Atualize a tela e tente novamente.");
        }
    }

    private ShoppingList comTotal(ShoppingList lista) {
        BigDecimal total = BigDecimal.ZERO;
        for (ListItem item : lista.getItems()) {
            if (item.getPrice() != null && item.getQuantity() != null) {
                total = total.add(item.getPrice().multiply(item.getQuantity()));
            }
        }
        lista.setTotalEstimated(total);
        return lista;
    }

    private ListItem novoItem(CreateListRequest.ItemRequest request) {
        ListItem item = new ListItem();
        item.setId(UUID.randomUUID().toString());
        item.setName(request.name().trim());
        item.setNormalizedName(TextNormalizer.normalize(request.name()));
        item.setQuantity(request.quantity() != null ? request.quantity() : BigDecimal.ONE);
        item.setUnit(request.unit());
        item.setCategory(request.category());
        item.setNotes(request.notes());
        return item;
    }

    private ListItem encontrarItem(ShoppingList lista, String itemId) {
        return lista.getItems().stream()
                .filter(item -> item.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ItemNaoEncontradoException(itemId));
    }

    private String householdDe(User user) {
        return user.getHouseholdId() != null ? user.getHouseholdId() : user.getId();
    }

    private void exigirNome(String nome) {
        if (nome == null || nome.isBlank()) {
            throw new IllegalArgumentException("O nome da lista e do item é obrigatório");
        }
    }
}