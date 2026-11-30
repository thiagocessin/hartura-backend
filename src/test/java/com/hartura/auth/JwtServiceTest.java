package com.hartura.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private final JwtService service = new JwtService(
            "dGVzdGUtc2VjcmV0LWNvbS1tYWlzLWRlLXRyaW50YS1lLWRvaXMtYnl0ZXMtYXF1aS0xMjM0NTY3OA==",
            900, 2592000);

    @Test
    void geraEValidaAccessToken() {
        User user = new User();
        user.setId("123");
        user.setEmail("teste@x.com");

        String token = service.generateAccessToken(user);

        assertTrue(service.isValid(token));
        assertEquals("123", service.getUserId(token));
        assertEquals("access", service.getType(token));
    }

    @Test
    void rejeitaTokenAdulterado() {
        assertFalse(service.isValid("isto.nao.e.um.token"));
    }
}