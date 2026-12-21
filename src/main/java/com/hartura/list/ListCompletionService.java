package com.hartura.list;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.hartura.auth.User;
import com.hartura.purchase.Purchase;
import com.mongodb.MongoException;

import tools.jackson.databind.ObjectMapper;

@Service
public class ListCompletionService {

    private final MongoTemplate mongo;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final ListCompletionTransaction transaction;

    public ListCompletionService(MongoTemplate mongo, StringRedisTemplate redis, ObjectMapper objectMapper,
            ListCompletionTransaction transaction) {
        this.mongo = mongo;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.transaction = transaction;
    }

    // ALTERADO: recebe o boolean enviarParaEstoque, vindo do ListService.
    // Ele é repassado à transação, que decide se aplica os comprados na despensa.
    // A chamada transaction.completar(...) com esse parâmetro é ajustada no passo
    // 5/12.
    public CompleteListResponse completar(User user, String listId, String key, boolean enviarParaEstoque) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("O header Idempotency-Key é obrigatório");
        }

        String household = user.getHouseholdId() != null ? user.getHouseholdId() : user.getId();
        String recordId = recordId(user.getId(), key);
        ListCompletionRecord record = mongo.findById(recordId, ListCompletionRecord.class);
        if (record != null) {
            if (!listId.equals(record.listId()) || !household.equals(record.householdId())) {
                throw new IdempotencyConflictException("Esta chave de idempotência já foi usada em outra lista");
            }
            if (record.response() == null) {
                throw new IllegalStateException("Resultado de idempotência armazenado sem resposta");
            }
            return record.response();
        }

        String legacy = redis.opsForValue().get("hartura:idem:" + user.getId() + ":" + key);
        if (legacy != null) {
            return legacyResponse(legacy, user, household, listId);
        }

        try {
            // ALTERADO: enviarParaEstoque é repassado para a transação.
            return transaction.completar(user, household, listId, recordId, enviarParaEstoque);
        } catch (RuntimeException e) {
            if (isWriteConflict(e)) {
                throw new OperacaoEmAndamentoException();
            }
            throw e;
        }
    }

    private CompleteListResponse legacyResponse(String value, User user, String household, String listId) {
        if ("PROCESSING".equals(value)) {
            throw new OperacaoEmAndamentoException();
        }
        CompleteListResponse response = objectMapper.readValue(value, CompleteListResponse.class);
        if (!listId.equals(response.listId())) {
            throw new IdempotencyConflictException("Esta chave de idempotência já foi usada em outra lista");
        }
        if (response.purchaseId() == null || response.purchaseId().isBlank()) {
            throw new IllegalStateException("Resposta legada de idempotência sem identificador de compra");
        }
        Query list = Query.query(Criteria.where("_id").is(listId).and("householdId").is(household)
                .and("status").is(ShoppingList.ListStatus.COMPLETED));
        Query purchase = Query.query(Criteria.where("_id").is(response.purchaseId()).and("listId").is(listId)
                .and("householdId").is(household).and("ownerId").is(user.getId()));
        if (!mongo.exists(list, ShoppingList.class) || !mongo.exists(purchase, Purchase.class)) {
            throw new IdempotencyConflictException(
                    "Não foi possível confirmar o resultado anterior; verifique a compra antes de tentar novamente");
        }
        return response;
    }

    private static String recordId(String userId, String key) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(userId.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            return "k" + HexFormat.of().formatHex(digest.digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }

    private static boolean isWriteConflict(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof MongoException mongoError && mongoError.getCode() == 112) {
                return true;
            }
        }
        return false;
    }
}