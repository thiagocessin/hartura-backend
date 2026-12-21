package com.hartura.auth;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import com.hartura.list.IdempotencyConflictException;
import com.hartura.list.ListCompletionService;
import com.hartura.list.NenhumItemCompradoException;
import com.hartura.list.ShoppingListVersionMigration;

@SpringBootTest(properties = {
        "spring.mongodb.uri=mongodb://localhost:27017/hartura-test",
        "spring.data.mongodb.auto-index-creation=false",
        "spring.data.redis.url=redis://127.0.0.1:6379",
        "hartura.auth.google-client-id=test-client-id",
        "CORS_ORIGINS=http://localhost:4200,capacitor://localhost",
        "app.cors.allowed-origins=https://app.example.com, https://second.example.com"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class OpenApiTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private ListCompletionService listCompletionService;

    @MockitoBean
    private ShoppingListVersionMigration shoppingListVersionMigration;

    @Test
    void documentacaoAbertaDescreveRotasEAutenticacao() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/auth/google'].post").exists())
                .andExpect(jsonPath("$.paths['/auth/refresh'].post").exists())
                .andExpect(jsonPath("$.paths['/auth/logout'].post.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/me'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.paths['/actuator/health'].get").exists())
                .andExpect(jsonPath("$.paths['/actuator/info'].get").exists())
                .andExpect(jsonPath("$.paths['/api/me'].get.parameters").doesNotExist())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
        mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs.yaml")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void preflightPermiteOrigemConfiguradaEHeaderDeIdempotencia() throws Exception {
        mvc.perform(options("/api/lists/list-id/complete")
                .header(HttpHeaders.ORIGIN, "capacitor://localhost")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,idempotency-key"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "capacitor://localhost"))
                .andExpect(header().string(
                        HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsString("idempotency-key")));
    }

    @Test
    void preflightPermiteNovasOrigensEIfMatch() throws Exception {
        for (String origin : new String[] { "https://app.example.com", "https://second.example.com" }) {
            for (String method : new String[] { "POST", "DELETE" }) {
                mvc.perform(options("/api/lists/list-id/items/item-id")
                        .header(HttpHeaders.ORIGIN, origin)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,if-match"))
                        .andExpect(status().isOk())
                        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin))
                        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsString("if-match")));
            }
        }
    }

    @Test
    void finalizacaoRetornaStatusDeConflitoEValidacao() throws Exception {
        User user = new User();
        user.setId("user-1");
        when(jwtService.isValid("token")).thenReturn(true);
        when(jwtService.getType("token")).thenReturn("access");
        when(jwtService.getUserId("token")).thenReturn("user-1");
        when(userRepository.findById("user-1")).thenReturn(Optional.of(user));
        when(listCompletionService.completar(any(), eq("list-1"), eq("key"), eq(true)))
                .thenThrow(new IdempotencyConflictException("chave em uso"))
                .thenThrow(new NenhumItemCompradoException());

        mvc.perform(post("/api/lists/list-1/complete")
                .header(HttpHeaders.AUTHORIZATION, "Bearer token")
                .header("Idempotency-Key", "key"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/lists/list-1/complete")
                .header(HttpHeaders.AUTHORIZATION, "Bearer token")
                .header("Idempotency-Key", "key"))
                .andExpect(status().isBadRequest());
    }
}
