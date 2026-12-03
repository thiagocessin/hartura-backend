package com.hartura.auth;

import java.util.Locale;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.hartura.auth.GoogleTokenVerifier.GoogleUser;

/**
 * Coordena o login com Google, a emissão e renovação de tokens e o encerramento
 * de sessões.
 */
@Service
public class AuthService {

    // Acesso aos usuários, validação do Google, geração de JWTs e controle de sessões.
    private final UserRepository userRepository;
    private final GoogleTokenVerifier googleTokenVerifier;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

    /** Recebe as dependências necessárias para autenticação e controle de sessões. */
    public AuthService(UserRepository userRepository,
            GoogleTokenVerifier googleTokenVerifier,
            JwtService jwtService,
            RefreshTokenService refreshTokenService) {
        this.userRepository = userRepository;
        this.googleTokenVerifier = googleTokenVerifier;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
    }

    /**
     * Valida o ID token do Google, normaliza o e-mail, cria ou atualiza o usuário
     * e emite os tokens da aplicação.
     */
    public Tokens loginComGoogle(String idToken) {
        GoogleUser googleUser = googleTokenVerifier.verify(idToken);
        String email = normalizar(googleUser.email());
        return emitir(criarOuAtualizar(email, googleUser));
    }

    /**
     * Valida o refresh token e verifica se a sessão ainda existe. Em seguida,
     * revoga o token anterior e emite um novo par para o mesmo usuário.
     */
    public Tokens renovar(String refreshToken) {
        if (!jwtService.isValid(refreshToken)) {
            throw new InvalidTokenException("Refresh token inválido ou expirado");
        }
        if (!"refresh".equals(jwtService.getType(refreshToken))) {
            throw new InvalidTokenException("Token informado não é um refresh token");
        }
        if (!refreshTokenService.existe(refreshToken)) {
            throw new InvalidTokenException("Sessão encerrada");
        }

        User user = userRepository.findById(jwtService.getUserId(refreshToken))
                .orElseThrow(() -> new InvalidTokenException("Usuário não encontrado"));

        refreshTokenService.revogar(refreshToken);
        return emitir(user);
    }

    /**
     * Revoga a sessão associada a um refresh token válido; tokens inválidos ou
     * expirados são ignorados.
     */
    public void logout(String refreshToken) {
        if (!jwtService.isValid(refreshToken)) {
            return;
        }
        refreshTokenService.revogar(refreshToken);
    }

    /** Gera o par de tokens e registra o refresh token para controle da sessão. */
    private Tokens emitir(User user) {
        String accessToken = jwtService.generateAccessToken(user);
        String refreshToken = jwtService.generateRefreshToken(user);
        refreshTokenService.salvar(refreshToken);
        return new Tokens(accessToken, refreshToken);
    }

    /**
     * Busca o usuário pelo e-mail normalizado; atualiza nome e ID do Google se
     * existir ou cria um novo usuário caso contrário.
     */
    private User criarOuAtualizar(String email, GoogleUser googleUser) {
        return userRepository.findByEmail(email)
                .map(existente -> {
                    existente.setName(googleUser.name());
                    existente.setGoogleId(googleUser.googleId());
                    return userRepository.save(existente);
                })
                .orElseGet(() -> criarNovo(email, googleUser));
    }

    /**
     * Salva um novo usuário. Se outro cadastro com o mesmo e-mail surgir
     * simultaneamente, recupera o usuário existente.
     */
    private User criarNovo(String email, GoogleUser googleUser) {
        User novo = new User();
        novo.setEmail(email);
        novo.setName(googleUser.name());
        novo.setGoogleId(googleUser.googleId());
        try {
            return userRepository.save(novo);
        } catch (DuplicateKeyException e) {
            return userRepository.findByEmail(email).orElseThrow(() -> e);
        }
    }

    /** Remove espaços nas extremidades e converte o e-mail para minúsculas. */
    private String normalizar(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    /** Par retornado ao cliente: token de acesso e token para renovação. */
    public record Tokens(String accessToken, String refreshToken) {
    }
}