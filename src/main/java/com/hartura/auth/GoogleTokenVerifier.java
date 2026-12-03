package com.hartura.auth;

import java.util.Collections;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;

/**
 * Valida tokens de identidade do Google usando o client ID configurado como
 * audiência
 * e extrai do token os dados básicos do usuário autenticado.
 */

@Component
public class GoogleTokenVerifier {

    private final GoogleIdTokenVerifier verifier;

    public GoogleTokenVerifier(@Value("${hartura.auth.google-client-id}") String clientId) {
        this.verifier = new GoogleIdTokenVerifier.Builder(
                new NetHttpTransport(), GsonFactory.getDefaultInstance())
                .setAudience(Collections.singletonList(clientId))
                .build();
    }

    public GoogleUser verify(String idToken) {
        try {
            GoogleIdToken token = verifier.verify(idToken);
            if (token == null) {
                throw new InvalidTokenException("Token do Google inválido ou expirado");
            }
            GoogleIdToken.Payload payload = token.getPayload();
            return new GoogleUser(
                    payload.getSubject(),
                    payload.getEmail(),
                    (String) payload.get("name"));
        } catch (InvalidTokenException e) {
            throw e;
        } catch (Exception e) {
            throw new InvalidTokenException("Falha ao validar token do Google", e);
        }
    }

    public record GoogleUser(String googleId, String email, String name) {
    }
}