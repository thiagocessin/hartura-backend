package com.hartura.list;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import com.hartura.auth.User;
import com.hartura.purchase.Purchase;
import com.mongodb.MongoException;

import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class ListCompletionServiceTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @Mock
    private ValueOperations<String, String> values;
    private final ListCompletionTransaction transaction = mock(ListCompletionTransaction.class);
    private final ListCompletionService service = new ListCompletionService(mongo, redis, new ObjectMapper(),
            transaction);
    private final User user = new User();
    private final CompleteListResponse response = new CompleteListResponse("list-1", "purchase-1", 1, 0,
            null, BigDecimal.TEN, Instant.parse("2026-01-01T10:00:00Z"));

    @BeforeEach
    void setUp() {
        user.setId("user-1");
        user.setHouseholdId("household-1");
    }

    @Test
    void replayDoMongoNaoDependeDoRedis() {
        when(mongo.findById(anyString(), org.mockito.ArgumentMatchers.eq(ListCompletionRecord.class)))
                .thenReturn(new ListCompletionRecord("id", "user-1", "household-1", "list-1", response,
                        Instant.now()));

        assertEquals(response, service.completar(user, "list-1", "key", true));
        verify(redis, never()).opsForValue();
        verify(transaction, never()).completar(any(), anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void mesmaChaveEmOutraListaRetornaConflito() {
        when(mongo.findById(anyString(), org.mockito.ArgumentMatchers.eq(ListCompletionRecord.class)))
                .thenReturn(new ListCompletionRecord("id", "user-1", "household-1", "list-1", response,
                        Instant.now()));

        assertThrows(IdempotencyConflictException.class, () -> service.completar(user, "list-2", "key", true));
        verify(transaction, never()).completar(any(), anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void chaveLegadaSoRetornaRespostaSeCompraEListaEstiveremConfirmadas() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn(new ObjectMapper().writeValueAsString(response));
        when(mongo.exists(any(), org.mockito.ArgumentMatchers.eq(ShoppingList.class))).thenReturn(true);
        when(mongo.exists(any(), org.mockito.ArgumentMatchers.eq(Purchase.class))).thenReturn(true);

        assertEquals(response, service.completar(user, "list-1", "key", true));
        verify(transaction, never()).completar(any(), anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void chaveLegadaSemCompraConfirmadaNaoRetornaSucesso() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn(new ObjectMapper().writeValueAsString(response));
        when(mongo.exists(any(), org.mockito.ArgumentMatchers.eq(ShoppingList.class))).thenReturn(true);
        when(mongo.exists(any(), org.mockito.ArgumentMatchers.eq(Purchase.class))).thenReturn(false);

        assertThrows(IdempotencyConflictException.class, () -> service.completar(user, "list-1", "key", true));
        verify(transaction, never()).completar(any(), anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void chaveLegadaEmProcessamentoNaoExecutaCompra() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn("PROCESSING");

        assertThrows(OperacaoEmAndamentoException.class, () -> service.completar(user, "list-1", "key", true));
        verify(transaction, never()).completar(any(), anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void conflitoDeEscritaRetornaConflitoParaRetry() {
        when(redis.opsForValue()).thenReturn(values);
        when(transaction.completar(any(), anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenThrow(new RuntimeException(new MongoException(112, "write conflict")));

        assertThrows(OperacaoEmAndamentoException.class,
                () -> service.completar(user, "list-1", "key", true));
    }

    @Test
    void falhaDeCommitNaoEhConvertidaEmSucesso() {
        when(redis.opsForValue()).thenReturn(values);
        when(transaction.completar(any(), anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenThrow(new RuntimeException(new MongoException(91, "commit unavailable")));

        assertThrows(RuntimeException.class,
                () -> service.completar(user, "list-1", "key", true));
    }
}
