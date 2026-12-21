package com.hartura.household;

import org.springframework.data.mongodb.repository.MongoRepository;

/**
 * NOVO ARQUIVO: acesso à coleção "households".
 *
 * Segue o padrão do ShoppingListRepository. Por enquanto só traz os métodos
 * herdados (findById, save, existsById). Consultas específicas, como a de
 * membros, entram nas fases seguintes, quando forem usadas.
 */
public interface HouseholdRepository extends MongoRepository<Household, String> {
}