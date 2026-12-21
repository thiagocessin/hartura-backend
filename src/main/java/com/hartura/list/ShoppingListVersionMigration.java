package com.hartura.list;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * NOVO ARQUIVO: migração única. Grava version = 0 nas listas que ainda não têm
 * o campo, para que o @Version funcione em documentos antigos.
 *
 * É idempotente: listas que já têm version são ignoradas.
 * Pode ser removida depois da primeira execução em produção.
 */
@Component
public class ShoppingListVersionMigration implements ApplicationRunner {

    private final MongoTemplate mongo;

    public ShoppingListVersionMigration(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        mongo.updateMulti(
                Query.query(Criteria.where("version").exists(false)),
                new Update().set("version", 0L),
                ShoppingList.class);
    }
}