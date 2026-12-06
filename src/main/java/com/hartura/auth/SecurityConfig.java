package com.hartura.auth;

import java.util.Arrays;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import org.springframework.beans.factory.annotation.Value;

/**
 * Configura a segurança HTTP da aplicação: autenticação por JWT, regras de
 * acesso às rotas e política de CORS para chamadas feitas pelo navegador.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

        // Filtro que identifica o usuário a partir do token de acesso Bearer.
        private final JwtAuthenticationFilter jwtAuthenticationFilter;

        public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
                this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        }

        /** Define a cadeia de filtros e as regras de acesso às requisições HTTP. */
        @Bean
        public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
                http
                                // Desativa a proteção CSRF e aplica a configuração de CORS.
                                .csrf(csrf -> csrf.disable())
                                .cors(cors -> cors.configurationSource(corsConfigurationSource(null)))
                                // Não usa sessão HTTP para manter a autenticação entre requisições.
                                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                                // Libera saúde, informações, autenticação, documentação e erros.
                                .authorizeHttpRequests(auth -> auth
                                                .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                                                .requestMatchers("/auth/**").permitAll()
                                                .requestMatchers("/swagger-ui.html", "/swagger-ui/**",
                                                                "/v3/api-docs", "/v3/api-docs.yaml",
                                                                "/v3/api-docs/**")
                                                .permitAll()
                                                .requestMatchers("/error").permitAll()
                                                .anyRequest().authenticated())
                                // Retorna 401 quando uma rota protegida exige autenticação.
                                .exceptionHandling(ex -> ex
                                                .authenticationEntryPoint(
                                                                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                                // Executa o filtro JWT antes do filtro de autenticação por usuário e senha.
                                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                                // Desativa os mecanismos padrão de HTTP Basic e login por formulário.
                                .httpBasic(basic -> basic.disable())
                                .formLogin(form -> form.disable());

                return http.build();
        }

        /**
         * Define as regras de CORS para todas as rotas. As origens vêm de
         * CORS_ORIGINS, separadas por vírgula; por padrão, localhost:4200 é permitido.
         */
        @Bean
        public CorsConfigurationSource corsConfigurationSource(
                        @Value("${CORS_ORIGINS:http://localhost:4200}") String origins) {
                CorsConfiguration config = new CorsConfiguration();
                // Remove espaços e entradas vazias da lista de origens.
                config.setAllowedOrigins(Arrays.stream(origins.split(","))
                                .map(String::trim)
                                .filter(o -> !o.isEmpty())
                                .toList());
                // Limita métodos e cabeçalhos aceitos em requisições entre origens.
                config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
                config.setAllowedHeaders(List.of("*"));
                // Permite que o JavaScript leia Authorization na resposta.
                config.setExposedHeaders(List.of("Authorization"));
                // Não permite credenciais CORS e mantém o preflight em cache por uma hora.
                config.setAllowCredentials(false);
                config.setMaxAge(3600L);

                // Aplica a mesma política de CORS a todos os caminhos.
                UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
                source.registerCorsConfiguration("/**", config);
                return source;
        }
}
