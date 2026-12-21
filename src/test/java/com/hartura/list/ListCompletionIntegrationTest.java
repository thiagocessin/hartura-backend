package com.hartura.list;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.hartura.auth.JwtService;
import com.hartura.auth.User;
import com.hartura.pantry.PantryItem;
import com.hartura.purchase.Purchase;

@EnabledIfEnvironmentVariable(named = "HARTURA_TEST_MONGODB_URI", matches = ".+")
@SpringBootTest(properties = {
        "spring.data.mongodb.auto-index-creation=false",
        "hartura.auth.google-client-id=test-client",
        "hartura.auth.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class ListCompletionIntegrationTest {

    @DynamicPropertySource
    static void mongoUri(DynamicPropertyRegistry registry) {
        String uri = System.getenv("HARTURA_TEST_MONGODB_URI");
        if (uri == null || !uri.startsWith("mongodb://127.0.0.1:")
                || !uri.contains("/hartura_idempotency_test_")) {
            throw new IllegalStateException("Teste exige banco local isolado hartura_idempotency_test_*");
        }
        registry.add("spring.mongodb.uri", () -> uri);
    }

    @Autowired
    private MongoTemplate mongo;
    @Autowired
    private ListCompletionService service;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JwtService jwtService;
    @MockitoBean
    private StringRedisTemplate redis;
    @MockitoBean
    private ValueOperations<String, String> values;

    private User user;

    @BeforeEach
    void setUp() {
        assertTrue(mongo.getDb().getName().startsWith("hartura_idempotency_test_"));
        for (Class<?> type : List.of(User.class, ShoppingList.class, Purchase.class, PantryItem.class,
                ListCompletionRecord.class)) {
            if (!mongo.collectionExists(type)) {
                mongo.createCollection(type);
            }
            mongo.remove(new Query(), type);
        }
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn(null);
        user = new User();
        user.setId("user-1");
        user.setEmail("test@example.invalid");
        user.setHouseholdId("household-1");
        mongo.insert(user);
    }

    @Test
    void replayRetornaRespostaOriginalESoGravaUmaCompra() {
        ShoppingList list = createList(false);
        ListItem remaining = new ListItem();
        remaining.setId("item-2");
        remaining.setName("Arroz");
        remaining.setQuantity(BigDecimal.ONE);
        list.getItems().add(remaining);
        mongo.save(list);
        CompleteListResponse first = service.completar(user, list.getId(), "key-1", true);
        assertEquals(first, service.completar(user, list.getId(), "key-1", true));
        assertThrows(IdempotencyConflictException.class,
                () -> service.completar(user, "another-list", "key-1", true));
        assertThrows(ListaNaoConcluivelException.class,
                () -> service.completar(user, list.getId(), "other-key", true));

        assertCounts(1, 1, 1, 1);
        assertEquals(1, first.itemsRemaining());
        assertEquals(null, first.nextListId());
        assertEquals(new BigDecimal("10"), mongo.findAll(Purchase.class).get(0).getTotal());
        assertEquals(new BigDecimal("2"), mongo.findAll(PantryItem.class).get(0).getQuantity());
        ListCompletionRecord record = mongo.findAll(ListCompletionRecord.class).get(0);
        assertTrue(record.expiresAt().isAfter(Instant.now().plus(Duration.ofHours(23))));
        assertEquals(first, record.response());
    }

    @Test
    void falhaDepoisDeCriarCompraReverteTudo() {
        ShoppingList list = createList(true);
        assertThrows(NullPointerException.class, () -> service.completar(user, list.getId(), "key", true));
        assertCounts(0, 0, 0, 1);
        assertEquals(ShoppingList.ListStatus.ACTIVE, mongo.findById(list.getId(), ShoppingList.class).getStatus());
    }

    @Test
    void conflitoDeChaveRetorna409NaApi() throws Exception {
        ShoppingList list = createList(false);
        service.completar(user, list.getId(), "key", true);

        mvc.perform(post("/api/lists/{id}/complete", "another-list")
                .header("Authorization", "Bearer " + jwtService.generateAccessToken(user))
                .header("Idempotency-Key", "key"))
                .andExpect(status().isConflict());
    }

    @Test
    void listaSemItensMarcadosRetorna400SemGravarResultado() throws Exception {
        ShoppingList list = createList(false);
        list.getItems().get(0).setChecked(false);
        mongo.save(list);

        mvc.perform(post("/api/lists/{id}/complete", list.getId())
                .header("Authorization", "Bearer " + jwtService.generateAccessToken(user))
                .header("Idempotency-Key", "key"))
                .andExpect(status().isBadRequest());
        assertCounts(0, 0, 0, 1);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void chamadasSimultaneasNaoDuplicamCompra(boolean sameKey) throws Exception {
        ShoppingList list = createList(false);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<CompleteListResponse>> requests = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                String key = sameKey ? "key" : "key-" + i;
                requests.add(executor.submit(() -> {
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Tempo esgotado aguardando teste concorrente");
                    }
                    return service.completar(user, list.getId(), key, true);
                }));
            }
            start.countDown();
            int successes = 0;
            CompleteListResponse response = null;
            for (Future<CompleteListResponse> request : requests) {
                try {
                    CompleteListResponse result = request.get(30, TimeUnit.SECONDS);
                    if (response != null) {
                        assertEquals(response, result);
                    }
                    response = result;
                    successes++;
                } catch (ExecutionException e) {
                    assertTrue(e.getCause() instanceof OperacaoEmAndamentoException
                            || e.getCause() instanceof ListaNaoConcluivelException,
                            () -> "Falha inesperada: " + e.getCause());
                }
            }
            assertTrue(successes >= 1);
            if (!sameKey) {
                assertEquals(1, successes);
            }
            assertInstanceOf(CompleteListResponse.class, response);
            assertCounts(1, 1, 1, 1);
            assertEquals(new BigDecimal("2"), mongo.findAll(PantryItem.class).get(0).getQuantity());
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
        }
    }

    private ShoppingList createList(boolean invalidItem) {
        ListItem item = new ListItem();
        item.setId("item-1");
        item.setName(invalidItem ? null : "Café");
        item.setNormalizedName("cafe");
        item.setChecked(true);
        item.setQuantity(new BigDecimal("2"));
        item.setPrice(new BigDecimal("5"));
        ShoppingList list = new ShoppingList();
        list.setOwnerId(user.getId());
        list.setHouseholdId(user.getHouseholdId());
        list.setName("Compras");
        list.setType(ShoppingList.ListType.WEEKLY);
        list.setStatus(ShoppingList.ListStatus.ACTIVE);
        list.getItems().add(item);
        return mongo.insert(list);
    }

    private void assertCounts(long purchases, long pantryItems, long records, long lists) {
        assertEquals(purchases, mongo.count(new Query(), Purchase.class));
        assertEquals(pantryItems, mongo.count(new Query(), PantryItem.class));
        assertEquals(records, mongo.count(new Query(), ListCompletionRecord.class));
        assertEquals(lists, mongo.count(new Query(), ShoppingList.class));
    }
}
