package com.hartura.list;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

class ListCompletionRecordMappingTest {

    @Test
    void respostaOriginalSobreviveAoMapeamentoMongo() throws Exception {
        MongoCustomConversions conversions = MongoCustomConversions.create(adapter -> {});
        MongoMappingContext context = new MongoMappingContext();
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        context.setInitialEntitySet(Set.of(ListCompletionRecord.class));
        context.afterPropertiesSet();
        MappingMongoConverter converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();

        CompleteListResponse response = new CompleteListResponse("list-1", "purchase-1", 2, 1, "list-2",
                new BigDecimal("12.50"), Instant.parse("2026-01-01T10:00:00.123Z"));
        ListCompletionRecord record = new ListCompletionRecord("key-1", "user-1", "household-1", "list-1",
                response, Instant.parse("2026-01-02T10:00:00Z"));
        Document stored = new Document();
        converter.write(record, stored);

        assertEquals(record, converter.read(ListCompletionRecord.class, stored));
    }
}
