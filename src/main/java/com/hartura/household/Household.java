package com.hartura.household;

import java.time.Instant;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * NOVO ARQUIVO: a casa (família) que agrupa os usuários.
 *
 * Documento na coleção "households". O id desta coleção é o valor que vai em
 * User.householdId e ShoppingList.householdId, então não muda nenhuma consulta
 * existente.
 */
@Document("households")
public class Household {

    @Id
    private String id;

    private String name;

    /** Usuário que criou a casa. Não dá privilégio extra no MVP; é só registro. */
    private String createdBy;

    @CreatedDate
    private Instant createdAt;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}