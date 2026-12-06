package com.hartura.list;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.ObjectMapper;
import com.hartura.auth.User;
import com.hartura.common.TextNormalizer;
import com.hartura.pantry.PantryService;
import com.hartura.purchase.Purchase;
import com.hartura.purchase.PurchaseService;

@Service
public class ListService {

    private static final String PROCESSING = "PROCESSING";
    private static final Duration IDEM_TTL = Duration.ofHours(24);

    private final ShoppingListRepository repository;
    private final PantryService pantryService;
    private final PurchaseService purchaseService;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public ListService(ShoppingListRepository repository,
            PantryService pantryService,
            PurchaseService purchaseService,
            StringRedisTemplate redis,
            ObjectMapper objectMapper) {
        this.repository = repository;
        this.pantryService = pantryService;
        this.purchaseService = purchaseService;
        this.redis = redis;
        this.objectMapper = objectMapper;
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

    public ShoppingList buscar(User user, String id) {
        return comTotal(buscarDoUsuario(user, id));
    }

    public ShoppingList atualizar(User user, String id, PatchListRequest request) {
        ShoppingList lista = buscarDoUsuario(user, id);

        if (request.name() != null) {
            exigirNome(request.name());
            lista.setName(request.name().trim());
        }
        if (request.type() != null) {
            lista.setType(request.type());
        }
        if (request.status() != null) {
            lista.setStatus(request.status());
        }
        return comTotal(repository.save(lista));
    }

    public void remover(User user, String id) {
        repository.delete(buscarDoUsuario(user, id));
    }

    public ShoppingList adicionarItem(User user, String listId, CreateListRequest.ItemRequest request) {
        exigirNome(request.name());

        ShoppingList lista = buscarDoUsuario(user, listId);
        lista.getItems().add(novoItem(request));
        return comTotal(repository.save(lista));
    }

    public ShoppingList atualizarItem(User user,
            String listId,
            String itemId,
            PatchItemRequest request) {
        ShoppingList lista = buscarDoUsuario(user, listId);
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

    public ShoppingList removerItem(User user, String listId, String itemId) {
        ShoppingList lista = buscarDoUsuario(user, listId);
        lista.getItems().removeIf(item -> item.getId().equals(itemId));
        return comTotal(repository.save(lista));
    }

    @Transactional
    public CompleteListResponse completar(User user, String listId, String idempotencyKey) {
        exigirIdempotencyKey(idempotencyKey);

        String chave = "hartura:idem:" + user.getId() + ":" + idempotencyKey;

        String cache = redis.opsForValue().get(chave);
        if (cache != null) {
            return respostaDoCache(cache);
        }

        Boolean reservou = redis.opsForValue().setIfAbsent(chave, PROCESSING, IDEM_TTL);
        if (!Boolean.TRUE.equals(reservou)) {
            String atual = redis.opsForValue().get(chave);
            if (atual != null && !PROCESSING.equals(atual)) {
                return respostaDoCache(atual);
            }
            throw new OperacaoEmAndamentoException();
        }

        try {
            CompleteListResponse resposta = finalizar(user, listId);
            gravarNoCache(chave, resposta);
            return resposta;
        } catch (RuntimeException e) {
            redis.delete(chave);
            throw e;
        }
    }

    private CompleteListResponse finalizar(User user, String listId) {
        String household = householdDe(user);

        ShoppingList lista = repository.findByIdAndHouseholdId(listId, household)
                .orElseThrow(() -> new ListaNaoEncontradaException(listId));

        if (lista.getStatus() != ShoppingList.ListStatus.ACTIVE) {
            throw new ListaNaoConcluivelException(lista.getStatus().name());
        }

        List<ListItem> comprados = lista.getItems().stream()
                .filter(ListItem::isChecked)
                .toList();

        if (comprados.isEmpty()) {
            throw new NenhumItemCompradoException();
        }

        List<ListItem> restantes = lista.getItems().stream()
                .filter(item -> !item.isChecked())
                .toList();

        Purchase purchase = purchaseService.registrar(lista, user.getId(), household, comprados);

        int naDespensa = pantryService.aplicarCompra(user, household, comprados);

        String proximaListaId = null;
        if (!restantes.isEmpty()) {
            ShoppingList proxima = criarListaComRestantes(user, household, lista, restantes);
            proximaListaId = repository.save(proxima).getId();
        }

        lista.setStatus(ShoppingList.ListStatus.COMPLETED);
        lista.setCompletedAt(Instant.now());
        repository.save(lista);

        return new CompleteListResponse(lista.getId(),
                purchase.getId(),
                naDespensa,
                restantes.size(),
                proximaListaId,
                purchase.getTotal(),
                lista.getCompletedAt());
    }

    private ShoppingList criarListaComRestantes(User user,
            String household,
            ShoppingList original,
            List<ListItem> restantes) {
        ShoppingList nova = new ShoppingList();
        nova.setOwnerId(user.getId());
        nova.setHouseholdId(household);
        nova.setName(original.getName() + " (continuação)");
        nova.setType(original.getType());
        nova.setStatus(ShoppingList.ListStatus.ACTIVE);
        nova.getItems().addAll(restantes);
        return nova;
    }

    private ShoppingList buscarDoUsuario(User user, String id) {
        return repository.findByIdAndHouseholdId(id, householdDe(user))
                .orElseThrow(() -> new ListaNaoEncontradaException(id));
    }

    private CompleteListResponse respostaDoCache(String valor) {
        if (PROCESSING.equals(valor)) {
            throw new OperacaoEmAndamentoException();
        }
        try {
            return objectMapper.readValue(valor, CompleteListResponse.class);
        } catch (Exception e) {
            throw new OperacaoEmAndamentoException();
        }
    }

    private void gravarNoCache(String chave, CompleteListResponse resposta) {
        try {
            redis.opsForValue().set(chave, objectMapper.writeValueAsString(resposta), IDEM_TTL);
        } catch (Exception ignored) {
            // resposta já foi calculada; falhar no cache não deve derrubar a operação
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

    private void exigirIdempotencyKey(String chave) {
        if (chave == null || chave.isBlank()) {
            throw new IllegalArgumentException("O header Idempotency-Key é obrigatório");
        }
    }
}