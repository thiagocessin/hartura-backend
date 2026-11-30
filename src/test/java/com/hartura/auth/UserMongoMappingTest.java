package com.hartura.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

class UserMongoMappingTest {

    @Test
    void preservesExistingUserTypeIdentifier() throws Exception {
        MongoCustomConversions conversions = MongoCustomConversions.create(adapter -> {});
        MongoMappingContext context = new MongoMappingContext();
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        context.setInitialEntitySet(Set.of(User.class));
        context.afterPropertiesSet();
        MappingMongoConverter converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();

        Document existing = new Document("_class", "com.wellstock.auth.User")
                .append("email", "teste@example.com");
        User user = (User) converter.read(Object.class, existing);
        assertEquals("teste@example.com", user.getEmail());

        Document saved = new Document();
        converter.write(user, saved);
        assertEquals("com.wellstock.auth.User", saved.getString("_class"));
    }
}
