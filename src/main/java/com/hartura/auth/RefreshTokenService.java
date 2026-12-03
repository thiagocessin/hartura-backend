package com.hartura.auth;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class RefreshTokenService {

    private final StringRedisTemplate redis;
    private final JwtService jwtService;
    private final String prefix;

    public RefreshTokenService(StringRedisTemplate redis,
            JwtService jwtService,
            @Value("${hartura.redis.prefix}") String prefix) {
        this.redis = redis;
        this.jwtService = jwtService;
        this.prefix = prefix;
    }

    public void salvar(String refreshToken) {
        redis.opsForValue().set(
                chave(refreshToken),
                "1",
                Duration.ofSeconds(jwtService.getRefreshTtlSeconds()));
    }

    public boolean existe(String refreshToken) {
        return Boolean.TRUE.equals(redis.hasKey(chave(refreshToken)));
    }

    public void revogar(String refreshToken) {
        redis.delete(chave(refreshToken));
    }

    public void revogarTodos(String userId) {
        ScanOptions options = ScanOptions.scanOptions()
                .match(prefix + ":refresh:" + userId + ":*")
                .count(100)
                .build();
        try (Cursor<String> cursor = redis.scan(options)) {
            while (cursor.hasNext()) {
                redis.delete(cursor.next());
            }
        }
    }

    private String chave(String refreshToken) {
        return prefix + ":refresh:"
                + jwtService.getUserId(refreshToken) + ":"
                + jwtService.getJti(refreshToken);
    }
}