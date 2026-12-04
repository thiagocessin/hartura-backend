package com.hartura.auth;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api")
@Tag(name = "Usuário")
public class UserController {

    @GetMapping("/me")
    @Operation(summary = "Consultar o usuário autenticado")
    @SecurityRequirement(name = "bearerAuth")
    public MeResponse me(@Parameter(hidden = true) @AuthenticationPrincipal User user) {
        return new MeResponse(
                user.getId(),
                user.getEmail(),
                user.getName(),
                user.getRoles(),
                user.isActive(),
                user.getCreatedAt());
    }

    public record MeResponse(String id,
            String email,
            String name,
            Set<String> roles,
            boolean active,
            Instant createdAt) {
    }

}
