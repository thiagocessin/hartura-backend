package com.hartura.auth;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/auth")
@Tag(name = "Autenticação")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/google")
    @Operation(summary = "Autenticar com um ID token do Google")
    public AuthService.Tokens loginComGoogle(@RequestBody LoginRequest request) {
        return authService.loginComGoogle(request.idToken());
    }

    @PostMapping("/refresh")
    @Operation(summary = "Renovar o par de tokens usando um refresh token")
    public AuthService.Tokens renovar(@RequestBody TokenRequest request) {
        return authService.renovar(request.refreshToken());
    }

    @PostMapping("/logout")
    @Operation(summary = "Revogar o refresh token da sessão")
    @ApiResponse(responseCode = "204", description = "Sessão encerrada")
    public ResponseEntity<Void> logout(@RequestBody TokenRequest request) {
        authService.logout(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    public record LoginRequest(String idToken) {
    }

    public record TokenRequest(String refreshToken) {
    }
}