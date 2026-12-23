package com.hartura.household;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.mongodb.client.result.UpdateResult;

import com.hartura.auth.User;
import com.mongodb.client.result.UpdateResult;

/**
 * NOVO ARQUIVO: regras de casa (família).
 *
 * - Gera convites: token aleatório no Redis, validade de 24 horas, uso único.
 * - Aceita convite: troca User.householdId pelo da casa que convidou.
 * - Lista os membros da casa.
 *
 * Decisão do plano: as listas que o usuário criou antes de entrar continuam
 * na casa antiga (o id dele). Depois de entrar, ele vê só as listas da nova
 * casa.
 */
@Service
public class HouseholdService {

    /** Validade do convite. */
    private static final Duration VALIDADE_CONVITE = Duration.ofHours(24);

    private final MongoTemplate mongo;
    private final StringRedisTemplate redis;
    private final String prefixo;
    private final SecureRandom random = new SecureRandom();

    public HouseholdService(MongoTemplate mongo,
            StringRedisTemplate redis,
            @Value("${hartura.redis.prefix:hartura}") String prefixo) {
        this.mongo = mongo;
        this.redis = redis;
        this.prefixo = prefixo;
    }

    /**
     * Gera um convite para a casa do usuário autenticado.
     * O token vai no Redis apontando para o householdId.
     */
    public ConviteResponse criarConvite(User user) {
        String householdId = householdDe(user);

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        redis.opsForValue().set(chave(token), householdId, VALIDADE_CONVITE);

        return new ConviteResponse(token, Instant.now().plus(VALIDADE_CONVITE));
    }

    /**
     * Usa o convite e move o usuário para a casa de quem convidou.
     * getAndDelete é atômico: se duas pessoas usarem o mesmo token ao mesmo
     * tempo, só uma consegue.
     */
    public void entrar(User user, String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Convite não informado");
        }

        String novaCasa = redis.opsForValue().getAndDelete(chave(token.trim()));
        if (novaCasa == null) {
            throw new IllegalArgumentException("Convite inválido ou expirado");
        }

        String casaAtual = householdDe(user);
        if (novaCasa.equals(casaAtual)) {
            throw new IllegalArgumentException("Você já faz parte desta casa");
        }

        // Atualiza só o campo, sem regravar o documento inteiro do usuário.
        mongo.updateFirst(
                Query.query(Criteria.where("_id").is(user.getId())),
                new Update().set("householdId", novaCasa),
                User.class);
    }

    /** Membros da casa do usuário autenticado. Expõe só id e nome. */
    public List<MembroResponse> membros(User user) {
        String householdId = householdDe(user);

        Query query = Query.query(
                new Criteria().orOperator(
                        Criteria.where("_id").is(householdId),
                        Criteria.where("householdId").is(householdId)));

        return mongo.find(query, User.class).stream()
                .map(u -> new MembroResponse(u.getId(), u.getName()))
                .toList();
    }

    /**
     * Remove um membro da casa. Só o dono (quem criou a casa) pode remover.
     * O membro volta a ter casa própria, vazia; as listas que criou continuam com
     * ele.
     */
    public void removerMembro(User dono, String membroId) {
        String casa = householdDe(dono);

        if (!dono.getId().equals(casa)) {
            throw new IllegalArgumentException("Só quem criou a casa pode remover membros");
        }
        if (membroId == null || membroId.isBlank()) {
            throw new IllegalArgumentException("Membro não informado");
        }
        if (membroId.equals(dono.getId())) {
            throw new IllegalArgumentException("Você não pode se remover da própria casa");
        }

        UpdateResult resultado = mongo.updateFirst(
                Query.query(Criteria.where("_id").is(membroId).and("householdId").is(casa)),
                new Update().set("householdId", null),
                User.class);

        if (resultado.getMatchedCount() == 0) {
            throw new IllegalArgumentException("Membro não encontrado nesta casa");
        }
    }

    /* ---------- Privados ---------- */

    /** Mesma regra de ListService e ListCompletionService. */
    private String householdDe(User user) {
        return user.getHouseholdId() != null ? user.getHouseholdId() : user.getId();
    }

    private String chave(String token) {
        return prefixo + ":invite:" + token;
    }

    /** Resposta do convite: token e data de expiração. */
    public record ConviteResponse(String token, Instant expiraEm) {
    }

    /** Membro visível para a própria casa. */
    public record MembroResponse(String id, String name) {
    }
}