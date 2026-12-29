package com.hartura.household;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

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
     *
     * ALTERADO: aplica a mesma trava de aceitarConvite. Dono de casa com
     * membros não pode sair por aqui. Antes, entrar por token deixava passar o
     * que o convite por e-mail já barrava: os membros apontam com householdId
     * para o id do dono, e trocar o householdId dele deixaria o grupo apontando
     * para quem já saiu.
     */
    public void entrar(User user, String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Convite não informado");
        }

        String casaAtual = householdDe(user);

        /*
         * ALTERADO: a trava de dono com membros roda ANTES do getAndDelete.
         *
         * getAndDelete consome o token em qualquer caso. Verificando depois,
         * uma recusa deixaria o convite queimado e a pessoa sem como entrar
         * mais tarde, depois de resolver o que a travou. Nada do convite é
         * consumido quando a operação não vai acontecer.
         */
        impedirSaidaQueDeixaMembros(user, casaAtual);

        String novaCasa = redis.opsForValue().getAndDelete(chave(token.trim()));
        if (novaCasa == null) {
            throw new IllegalArgumentException("Convite inválido ou expirado");
        }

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
                .map(u -> new MembroResponse(
                        u.getId(),
                        u.getName(),
                        u.getId().equals(householdId),
                        u.getId().equals(user.getId())))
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

    /**
     * Dono convida uma conta existente pelo e-mail. O convite aparece no perfil
     * dela.
     */
    public ConviteEmailResponse convidarPorEmail(User dono, String emailBruto) {
        String casa = householdDe(dono);
        if (!dono.getId().equals(casa)) {
            throw new IllegalArgumentException("Só quem criou a casa pode convidar pessoas");
        }

        String email = normalizarEmail(emailBruto);

        User convidado = mongo.findOne(
                Query.query(Criteria.where("email").is(email)), User.class);
        if (convidado == null) {
            throw new IllegalArgumentException("Nenhuma conta encontrada com este e-mail");
        }
        if (convidado.getId().equals(dono.getId())) {
            throw new IllegalArgumentException("Você não pode convidar a si mesmo");
        }
        if (casa.equals(householdDe(convidado))) {
            throw new IllegalArgumentException("Esta pessoa já faz parte da sua casa");
        }

        Instant agora = Instant.now();
        Query pendente = Query.query(Criteria.where("householdId").is(casa)
                .and("emailConvidado").is(email)
                .and("status").is(HouseholdInvite.Status.PENDENTE)
                .and("expiraEm").gt(agora));
        if (mongo.exists(pendente, HouseholdInvite.class)) {
            throw new IllegalStateException("Já existe um convite pendente para este e-mail");
        }

        HouseholdInvite convite = new HouseholdInvite();
        convite.setHouseholdId(casa);
        convite.setEmailConvidado(email);
        convite.setCriadoEm(agora);
        convite.setExpiraEm(agora.plus(VALIDADE_CONVITE));

        HouseholdInvite salvo = mongo.insert(convite);
        return new ConviteEmailResponse(salvo.getId(), email, salvo.getExpiraEm());
    }

    /** Convites pendentes e válidos enviados ao e-mail do usuário logado. */
    public List<ConvitePendenteResponse> pendentes(User user) {
        Query query = Query.query(Criteria.where("emailConvidado").is(normalizarEmail(user.getEmail()))
                .and("status").is(HouseholdInvite.Status.PENDENTE)
                .and("expiraEm").gt(Instant.now()));

        return mongo.find(query, HouseholdInvite.class).stream()
                .map(c -> new ConvitePendenteResponse(
                        c.getId(),
                        nomeDaCasa(c.getHouseholdId()),
                        c.getExpiraEm()))
                .toList();
    }

    /** Aceita o convite e troca a casa do usuário. */
    public void aceitarConvite(User user, String conviteId) {
        Query query = consultaPendenteDoUsuario(user, conviteId);

        HouseholdInvite convite = mongo.findOne(query, HouseholdInvite.class);
        if (convite == null) {
            throw new IllegalArgumentException("Convite não encontrado, expirado ou já respondido");
        }

        String casaAtual = householdDe(user);
        if (casaAtual.equals(convite.getHouseholdId())) {
            throw new IllegalArgumentException("Você já faz parte desta casa");
        }

        // ALTERADO: extraído para impedirSaidaQueDeixaMembros, usado também por entrar().
        impedirSaidaQueDeixaMembros(user, casaAtual);

        // findAndModify só marca como ACEITO se ainda estiver PENDENTE (evita aceite
        // duplo).
        HouseholdInvite marcado = mongo.findAndModify(
                query,
                new Update().set("status", HouseholdInvite.Status.ACEITO),
                HouseholdInvite.class);
        if (marcado == null) {
            throw new IllegalStateException("Este convite já foi respondido");
        }

        mongo.updateFirst(
                Query.query(Criteria.where("_id").is(user.getId())),
                new Update().set("householdId", convite.getHouseholdId()),
                User.class);
    }

    /** Recusa o convite. Ele deixa de aparecer nos pendentes. */
    public void recusarConvite(User user, String conviteId) {
        HouseholdInvite recusado = mongo.findAndModify(
                consultaPendenteDoUsuario(user, conviteId),
                new Update().set("status", HouseholdInvite.Status.RECUSADO),
                HouseholdInvite.class);
        if (recusado == null) {
            throw new IllegalArgumentException("Convite não encontrado, expirado ou já respondido");
        }
    }

    private Query consultaPendenteDoUsuario(User user, String conviteId) {
        return Query.query(Criteria.where("_id").is(conviteId)
                .and("emailConvidado").is(normalizarEmail(user.getEmail()))
                .and("status").is(HouseholdInvite.Status.PENDENTE)
                .and("expiraEm").gt(Instant.now()));
    }

    private String nomeDaCasa(String householdId) {
        User dono = mongo.findById(householdId, User.class);
        return dono != null && dono.getName() != null ? dono.getName() : "Casa compartilhada";
    }

    /**
     * Impede que o dono de uma casa com membros entre em outra casa.
     *
     * Casa própria é identificada por householdId igual ao próprio id do
     * usuário — a mesma convenção de ListService e PantryService. Só nesse caso
     * a pessoa é dona; quem entrou na casa de outra pessoa não tem grupo para
     * deixar órfão e sai quando quiser.
     */
    private void impedirSaidaQueDeixaMembros(User user, String casaAtual) {
        if (casaAtual.equals(user.getId()) && temMembros(user)) {
            throw new IllegalStateException(
                    "Remova os membros da sua casa antes de entrar em outra");
        }
    }

    private boolean temMembros(User user) {
        return mongo.exists(
                Query.query(Criteria.where("householdId").is(user.getId())),
                User.class);
    }

    private String normalizarEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("E-mail não informado");
        }
        return email.trim().toLowerCase(Locale.ROOT);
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
    public record MembroResponse(String id, String name, boolean dono, boolean eu) {

    }

    /** Resposta ao criar convite por e-mail. */
    public record ConviteEmailResponse(String id, String email, Instant expiraEm) {
    }

    /** Convite pendente visível para o convidado. */
    public record ConvitePendenteResponse(String id, String nomeDaCasa, Instant expiraEm) {
    }
}
