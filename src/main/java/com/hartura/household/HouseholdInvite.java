package com.hartura.household;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Convite pendente enviado pelo dono para um e-mail.
 * A pessoa vê o convite no perfil, dentro do app, e aceita ou recusa.
 */
@Document(collection = "household_invites")
@CompoundIndex(name = "idx_convite_email_status", def = "{'emailConvidado': 1, 'status': 1}")
public class HouseholdInvite {

    public enum Status {
        PENDENTE, ACEITO, CANCELADO, RECUSADO
    }

    @Id
    private String id;

    @Indexed
    private String householdId;

    /** E-mail do convidado, sempre em minúsculas e sem espaços. */
    private String emailConvidado;

    private Status status = Status.PENDENTE;

    private Instant criadoEm;

    /** Índice TTL: o MongoDB remove o documento depois desta data. */
    @Indexed(expireAfter = "0s")
    private Instant expiraEm;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(String householdId) {
        this.householdId = householdId;
    }

    public String getEmailConvidado() {
        return emailConvidado;
    }

    public void setEmailConvidado(String emailConvidado) {
        this.emailConvidado = emailConvidado;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public Instant getCriadoEm() {
        return criadoEm;
    }

    public void setCriadoEm(Instant criadoEm) {
        this.criadoEm = criadoEm;
    }

    public Instant getExpiraEm() {
        return expiraEm;
    }

    public void setExpiraEm(Instant expiraEm) {
        this.expiraEm = expiraEm;
    }
}