package com.hartura.pantry;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface PantryRepository extends MongoRepository<PantryItem, String> {

    /**
     * Todos os itens da residência.
     *
     * Substitui a consulta por status gravado, que não serve para o status
     * exibido: a régua hoje é aplicada sobre a estimativa de consumo, calculada
     * na leitura. O motor de sugestões precisa ver o mesmo status que a tela.
     */
    List<PantryItem> findByHouseholdId(String householdId);

    Optional<PantryItem> findByIdAndHouseholdId(String id, String householdId);

    Optional<PantryItem> findByHouseholdIdAndNormalizedName(String householdId, String normalizedName);
}
