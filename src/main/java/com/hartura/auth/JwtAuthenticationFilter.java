package com.hartura.auth;

import java.io.IOException;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Extrai o token Bearer da requisição e, quando ele é um token de acesso válido
 * de um usuário existente, registra a autenticação no contexto do Spring Security.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String PREFIXO = "Bearer ";

    // O serviço valida e lê o JWT; o repositório recupera o usuário associado.
    private final JwtService jwtService;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");

        // Sem um cabeçalho Bearer, a requisição continua sem autenticação feita aqui.
        if (header != null && header.startsWith(PREFIXO)) {
            autenticar(header.substring(PREFIXO.length()).trim());
        }

        // Os próximos filtros decidem se a requisição pode acessar o recurso.
        chain.doFilter(request, response);
    }

    /** Aceita apenas tokens de acesso válidos e autentica usuários encontrados. */
    private void autenticar(String token) {
        if (!jwtService.isValid(token) || !"access".equals(jwtService.getType(token))) {
            return;
        }
        userRepository.findById(jwtService.getUserId(token)).ifPresent(user -> {
            // A autoridade atribuída aqui é fixa, independentemente dos papéis do usuário.
            var autenticacao = new UsernamePasswordAuthenticationToken(
                    user, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
            // Guarda o identificador do JWT, que pode estar ausente no token.
            autenticacao.setDetails(jwtService.getJti(token));
            SecurityContextHolder.getContext().setAuthentication(autenticacao);
        });
    }
}