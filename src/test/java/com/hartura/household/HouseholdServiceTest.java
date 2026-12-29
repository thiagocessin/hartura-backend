package com.hartura.household;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import com.hartura.auth.User;

/**
 * As duas portas de entrada numa casa — token e convite por e-mail — precisam
 * aplicar a mesma regra: dono de casa com membros nao sai, porque os membros
 * apontam com householdId para o id dele.
 *
 * Antes, entrar() por token deixava passar o que aceitarConvite() barrava.
 */
@ExtendWith(MockitoExtension.class)
class HouseholdServiceTest {

    @Mock
    private MongoTemplate mongo;

    @Mock
    private StringRedisTemplate redis;

    @Mock
    private ValueOperations<String, String> valores;

    private HouseholdService service;
    private User dono;

    @BeforeEach
    void setUp() {
        service = new HouseholdService(mongo, redis, "hartura");

        dono = new User();
        dono.setId("dono-1");
        dono.setName("Dono");
        dono.setEmail("dono@hartura.test");
        // Casa propria: householdId igual ao proprio id.
        dono.setHouseholdId("dono-1");
    }

    @Test
    void donoComMembrosNaoEntraEmOutraCasaPorToken() {
        when(mongo.exists(any(Query.class), eq(User.class))).thenReturn(true);

        IllegalStateException erro = assertThrows(IllegalStateException.class,
                () -> service.entrar(dono, "token-qualquer"));

        assertEquals("Remova os membros da sua casa antes de entrar em outra",
                erro.getMessage());
    }

    /**
     * O token nao pode ser queimado por uma recusa: getAndDelete e destrutivo e
     * a pessoa precisa poder tentar de novo depois de resolver o bloqueio.
     */
    @Test
    void recusaNaoConsomeOConvite() {
        when(mongo.exists(any(Query.class), eq(User.class))).thenReturn(true);

        assertThrows(IllegalStateException.class, () -> service.entrar(dono, "token-qualquer"));

        verify(redis, never()).opsForValue();
    }

    @Test
    void donoSemMembrosEntraNormalmentePorToken() {
        when(mongo.exists(any(Query.class), eq(User.class))).thenReturn(false);
        when(redis.opsForValue()).thenReturn(valores);
        when(valores.getAndDelete("hartura:invite:token-1")).thenReturn("outra-casa");

        service.entrar(dono, "token-1");

        verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(User.class));
    }

    /** Quem entrou na casa de outra pessoa nao tem grupo para deixar orfao. */
    @Test
    void membroSemGrupoProprioEntraEmOutraCasa() {
        User membro = new User();
        membro.setId("membro-1");
        membro.setHouseholdId("dono-1");

        when(redis.opsForValue()).thenReturn(valores);
        when(valores.getAndDelete("hartura:invite:token-2")).thenReturn("terceira-casa");

        service.entrar(membro, "token-2");

        verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(User.class));
        // Nao consultou membros: nao havia casa propria para proteger.
        verify(mongo, never()).exists(any(Query.class), eq(User.class));
    }

    @Test
    void conviteJaUsadoDevolveErroClaro() {
        when(mongo.exists(any(Query.class), eq(User.class))).thenReturn(false);
        when(redis.opsForValue()).thenReturn(valores);
        when(valores.getAndDelete(anyString())).thenReturn(null);

        IllegalArgumentException erro = assertThrows(IllegalArgumentException.class,
                () -> service.entrar(dono, "token-expirado"));

        assertEquals("Convite inválido ou expirado", erro.getMessage());
    }
}
