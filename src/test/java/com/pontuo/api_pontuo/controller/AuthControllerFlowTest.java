package com.pontuo.api_pontuo.controller;

import com.jayway.jsonpath.JsonPath;
import com.pontuo.api_pontuo.entity.User;
import com.pontuo.api_pontuo.entity.UserRole;
import com.pontuo.api_pontuo.repository.UserRepository;
import com.pontuo.api_pontuo.repository.UserRoleRepository;
import com.pontuo.api_pontuo.security.AppUserDetailsService;
import com.pontuo.api_pontuo.security.JwtService;
import com.pontuo.api_pontuo.service.UserService;
import com.pontuo.api_pontuo.support.WithApiSecurity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AuthController.class, UserController.class})
@WithApiSecurity
@Import({UserService.class, AppUserDetailsService.class, JwtService.class})
@DisplayName("Fluxo de autenticação")
class AuthControllerFlowTest {

    private static final String CADASTRO_JSON = """
            {"username": "maria", "email": "maria@pontuo.com", "birthDate": "2001-03-09", "password": "SenhaForte123"}
            """;

    @Autowired
    private MockMvc mockMvc;

    /** Mock fornecido por {@link WithApiSecurity}. */
    @Autowired
    private UserRepository userRepository;

    @MockitoBean
    private UserRoleRepository userRoleRepository;

    @Autowired
    private JwtEncoder jwtEncoder;

    private final Map<Long, User> usuarios = new HashMap<>();
    private long ultimoId;

    @BeforeEach
    void simularBanco() {
        UserRole administrador = new UserRole("Administrador");
        administrador.setId(1L);
        UserRole estudante = new UserRole("Estudante");
        estudante.setId(2L);
        when(userRoleRepository.findById(1L)).thenReturn(Optional.of(administrador));
        when(userRoleRepository.findById(2L)).thenReturn(Optional.of(estudante));
        when(userRoleRepository.findByDescription("Estudante")).thenReturn(Optional.of(estudante));

        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            if (user.getId() == null) {
                user.setId(++ultimoId);
            }
            usuarios.put(user.getId(), user);
            return user;
        });
        when(userRepository.findById(anyLong()))
                .thenAnswer(invocation -> Optional.ofNullable(usuarios.get(invocation.<Long>getArgument(0))));
        when(userRepository.existsById(anyLong()))
                .thenAnswer(invocation -> usuarios.containsKey(invocation.<Long>getArgument(0)));
        when(userRepository.existsByIdAndTokenVersion(anyLong(), anyInt()))
                .thenAnswer(invocation -> buscar(user -> user.getId().equals(invocation.getArgument(0))
                        && user.getTokenVersion() == invocation.<Integer>getArgument(1)).isPresent());
        when(userRepository.existsByUsername(anyString()))
                .thenAnswer(invocation -> buscar(user -> user.getUsername().equals(invocation.getArgument(0))).isPresent());
        when(userRepository.existsByEmail(anyString()))
                .thenAnswer(invocation -> buscar(user -> user.getEmail().equals(invocation.getArgument(0))).isPresent());
        when(userRepository.findByUsername(anyString()))
                .thenAnswer(invocation -> buscar(user -> user.getUsername().equals(invocation.getArgument(0))));
        when(userRepository.findByEmail(anyString()))
                .thenAnswer(invocation -> buscar(user -> user.getEmail().equals(invocation.getArgument(0))));
        when(userRepository.search(any(), any(), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(List.copyOf(usuarios.values())));
        doAnswer(invocation -> usuarios.remove(invocation.<Long>getArgument(0)))
                .when(userRepository).deleteById(anyLong());
    }

    private Optional<User> buscar(Predicate<User> criterio) {
        return usuarios.values().stream().filter(criterio).findFirst();
    }

    @Test
    @DisplayName("cadastra, faz login, consulta /me, sai e o mesmo token passa a ser recusado")
    void deveCumprirOCicloDeVidaDoToken() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(CADASTRO_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userRole.description").value("Estudante"))
                .andExpect(jsonPath("$.password").doesNotExist());

        String bearer = bearer(login("maria", "SenhaForte123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(7200))
                .andExpect(jsonPath("$.user.username").value("maria"))
                .andExpect(jsonPath("$.user.password").doesNotExist()));

        consultar("/api/auth/me", bearer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("maria"))
                .andExpect(jsonPath("$.password").doesNotExist());

        mockMvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isNoContent());

        consultar("/api/auth/me", bearer).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("grava a senha como hash BCrypt, nunca em texto puro")
    void deveGravarSenhaComHash() throws Exception {
        cadastrarMaria();

        String senhaGravada = usuarios.get(1L).getPassword();
        assertAll(
                () -> assertNotEquals("SenhaForte123", senhaGravada),
                () -> assertTrue(senhaGravada.startsWith("$2"), "esperado hash BCrypt, veio " + senhaGravada));
    }

    @Test
    @DisplayName("cadastro público ignora userRoleId enviado no corpo e cria estudante")
    void naoDeveCriarAdministradorPeloCadastroPublico() throws Exception {
        String cadastroPedindoAdmin = """
                {"username": "maria", "email": "maria@pontuo.com", "birthDate": "2001-03-09",
                 "password": "SenhaForte123", "userRoleId": 1}
                """;

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(cadastroPedindoAdmin))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userRole.description").value("Estudante"));
    }

    @Test
    @DisplayName("aceita o email no lugar do username no login")
    void deveLogarComEmail() throws Exception {
        cadastrarMaria();

        login("maria@pontuo.com", "SenhaForte123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("maria"));
    }

    @Test
    @DisplayName("ninguém cadastra como username o email de outra pessoa")
    void deveRecusarEmailComoUsername() throws Exception {
        cadastrarMaria();
        String corpo = """
                {"username": "maria@pontuo.com", "email": "outra@pontuo.com", "birthDate": "2001-03-09",
                 "password": "OutraSenha123", "userRoleId": 2}
                """;

        for (MockHttpServletRequestBuilder rota : List.of(
                post("/api/auth/register"), post("/api/users"), put("/api/users/1"))) {
            mockMvc.perform(rota.with(administrador()).contentType(MediaType.APPLICATION_JSON).content(corpo))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.username").exists());
        }
    }

    @Test
    @DisplayName("conta antiga cujo username é o email de outra pessoa não bloqueia o login dela")
    void deveLogarComEmailUsadoComoUsernameAlheio() throws Exception {
        cadastrarMaria();
        userRepository.save(new User("maria@pontuo.com", "outra@pontuo.com", null, "hash", null));

        login("maria@pontuo.com", "SenhaForte123")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("maria"));
    }

    @Test
    @DisplayName("senha errada e usuário inexistente recebem a mesma resposta")
    void deveResponderIgualParaQualquerFalhaDeLogin() throws Exception {
        cadastrarMaria();

        String senhaErrada = login("maria", "SenhaErrada123")
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String usuarioInexistente = login("ninguem", "SenhaForte123")
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertAll(
                () -> assertEquals(senhaErrada, usuarioInexistente),
                () -> assertEquals("Credenciais inválidas.", JsonPath.read(senhaErrada, "$.message")));
    }

    @Test
    @DisplayName("mudar papel ou senha derruba o token antigo, e o novo login vale com o papel atual")
    void deveInvalidarTokenAoAlterarConta() throws Exception {
        cadastrarMaria();
        alterarMaria("SenhaForte123", 1).andExpect(status().isOk());
        String tokenDeAdministrador = bearer(login("maria", "SenhaForte123"));
        consultar("/api/users", tokenDeAdministrador).andExpect(status().isOk());

        alterarMaria("OutraSenha123", 2).andExpect(status().isOk());

        consultar("/api/users", tokenDeAdministrador).andExpect(status().isUnauthorized());
        String tokenNovo = bearer(login("maria", "OutraSenha123").andExpect(status().isOk()));
        consultar("/api/users", tokenNovo).andExpect(status().isForbidden());
        consultar("/api/auth/me", tokenNovo)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userRole.description").value("Estudante"));
    }

    @Test
    @DisplayName("excluir a conta derruba o token, mesmo que outra pessoa cadastre o mesmo username")
    void deveInvalidarTokenDeContaExcluida() throws Exception {
        cadastrarMaria();
        String bearer = bearer(login("maria", "SenhaForte123"));

        mockMvc.perform(delete("/api/users/1").with(administrador())).andExpect(status().isNoContent());
        consultar("/api/auth/me", bearer).andExpect(status().isUnauthorized());

        cadastrarMaria();
        consultar("/api/auth/me", bearer).andExpect(status().isUnauthorized());
        consultar("/api/auth/me", bearer(login("maria", "SenhaForte123"))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("token emitido antes de existir a versão recebe 401, e não 500")
    void deveRecusarTokenSemVersao() throws Exception {
        cadastrarMaria();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("api-pontuo")
                .subject("maria")
                .id("jti-antigo")
                .expiresAt(Instant.now().plus(Duration.ofHours(1)))
                .claim(JwtService.ROLES_CLAIM, "ESTUDANTE")
                .build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        consultar("/api/auth/me", "Bearer " + token).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("listagem de usuários não expõe a senha")
    void naoDeveExporSenhaNaListagem() throws Exception {
        cadastrarMaria();

        mockMvc.perform(get("/api/users").with(administrador()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].username").value("maria"))
                .andExpect(jsonPath("$.content[0].password").doesNotExist());
    }

    private void cadastrarMaria() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(CADASTRO_JSON))
                .andExpect(status().isCreated());
    }

    /** Alteração feita por um administrador: {@code userRoleId} 1 é Administrador e 2 é Estudante. */
    private ResultActions alterarMaria(String password, long userRoleId) throws Exception {
        String corpo = """
                {"username": "maria", "email": "maria@pontuo.com", "birthDate": "2001-03-09",
                 "password": "%s", "userRoleId": %d}
                """.formatted(password, userRoleId);
        return mockMvc.perform(put("/api/users/1").with(administrador())
                .contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    private ResultActions consultar(String rota, String bearer) throws Exception {
        return mockMvc.perform(get(rota).header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private static JwtRequestPostProcessor administrador() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"));
    }

    private static String bearer(ResultActions login) throws Exception {
        return "Bearer " + JsonPath.read(login.andReturn().getResponse().getContentAsString(), "$.accessToken");
    }

    private ResultActions login(String username, String password) throws Exception {
        String corpo = "{\"username\": \"%s\", \"password\": \"%s\"}".formatted(username, password);
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(corpo));
    }
}
