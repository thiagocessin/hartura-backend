package com.hartura.auth;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/google")
    public AuthService.Tokens loginComGoogle(@RequestBody LoginRequest request) {
        return authService.loginComGoogle(request.idToken());
    }

    @PostMapping("/refresh")
    public AuthService.Tokens renovar(@RequestBody TokenRequest request) {
        return authService.renovar(request.refreshToken());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestBody TokenRequest request) {
        authService.logout(request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    public record LoginRequest(String idToken) {
    }

    public record TokenRequest(String refreshToken) {
    }
}