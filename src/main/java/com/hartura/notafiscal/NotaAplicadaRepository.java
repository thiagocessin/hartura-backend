package com.hartura.notafiscal;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface NotaAplicadaRepository extends MongoRepository<NotaAplicada, String> {

    Optional<NotaAplicada> findByHouseholdIdAndChave(String householdId, String chave);
}
