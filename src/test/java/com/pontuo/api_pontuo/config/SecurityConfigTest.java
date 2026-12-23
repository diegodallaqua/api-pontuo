package com.pontuo.api_pontuo.config;

import com.pontuo.api_pontuo.entity.User;
import com.pontuo.api_pontuo.repository.UserRepository;
import com.pontuo.api_pontuo.security.AppUserDetails;
import com.pontuo.api_pontuo.security.JwtService;
import com.pontuo.api_pontuo.security.RevokedTokenValidator;
import com.pontuo.api_pontuo.security.TokenRevocationService;
import com.pontuo.api_pontuo.security.TokenVersionValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import javax.crypto.SecretKey;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("SecurityConfig")
class SecurityConfigTest {

    private static final String ISSUER = "api-pontuo";
    private static final String SECRET = "segredo-de-teste-com-mais-de-32-bytes!!";
    private static final Environment DEV = new MockEnvironment();
    private static final Environment PROD = new MockEnvironment().withProperty("spring.profiles.active", "prod");

    private final SecurityConfig config = new SecurityConfig();
    private final UserRepository userRepository = mock(UserRepository.class);

    /** Conta id=7 na versão 0, a dona dos tokens dos testes. */
    @BeforeEach
    void simularConta() {
        when(userRepository.existsByIdAndTokenVersion(7L, 0)).thenReturn(true);
    }

    @Nested
    @DisplayName("jwtSecretKey")
    class JwtSecretKey {

        @Test
        @DisplayName("impede a aplicação de subir com segredo de 31 bytes")
        void deveRecusarSegredoCurto() {
            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> config.jwtSecretKey("a".repeat(31), DEV));

            assertEquals("security.jwt.secret deve ter no mínimo 32 caracteres.", ex.getMessage());
        }

        @Test
        @DisplayName("aceita segredo de exatamente 32 bytes como chave HmacSHA256")
        void deveAceitarSegredoNoLimite() {
            SecretKey chave = config.jwtSecretKey("a".repeat(32), DEV);

            assertEquals("HmacSHA256", chave.getAlgorithm());
        }

        @Test
        @DisplayName("mede bytes, não caracteres: 16 letras acentuadas somam 32 bytes e passam")
        void deveMedirTamanhoEmBytes() {
            assertDoesNotThrow(() -> config.jwtSecretKey("é".repeat(16), DEV));
        }

        @ParameterizedTest(name = "perfil prod não sobe com o segredo público {0}")
        @ValueSource(strings = {
                "segredo-apenas-para-ci-com-mais-de-32-bytes",
                "outro-segredo-com-mais-de-32-bytes!!",
                SECRET
        })
        void deveRecusarSegredoPublicoEmProducao(String segredo) {
            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> config.jwtSecretKey(segredo, PROD));

            assertEquals("security.jwt.secret deve ser gerado com: openssl rand -base64 48", ex.getMessage());
        }

        @ParameterizedTest(name = "perfil prod aceita {0} bytes aleatórios em Base64")
        @ValueSource(ints = {32, 48})
        void deveAceitarSegredoGeradoEmProducao(int tamanho) {
            assertDoesNotThrow(() -> config.jwtSecretKey(base64Aleatorio(tamanho), PROD));
        }

        @Test
        @DisplayName("perfil prod recusa Base64 de menos de 32 bytes")
        void deveRecusarSegredoGeradoCurtoEmProducao() {
            assertThrows(IllegalStateException.class, () -> config.jwtSecretKey(base64Aleatorio(31), PROD));
        }

        private static String base64Aleatorio(int tamanho) {
            byte[] bytes = new byte[tamanho];
            new SecureRandom().nextBytes(bytes);
            return Base64.getEncoder().encodeToString(bytes);
        }
    }

    @Nested
    @DisplayName("jwtDecoder")
    class Decoder {

        private JwtEncoder encoder;
        private TokenRevocationService revocationService;
        private JwtDecoder decoder;

        @BeforeEach
        void setUp() {
            SecretKey chave = config.jwtSecretKey(SECRET, DEV);
            encoder = config.jwtEncoder(chave);
            revocationService = new TokenRevocationService();
            decoder = config.jwtDecoder(chave, ISSUER, new RevokedTokenValidator(revocationService),
                    new TokenVersionValidator(userRepository));
        }

        @Test
        @DisplayName("aceita token assinado com a chave e o emissor da API")
        void deveAceitarTokenValido() {
            Jwt jwt = decoder.decode(assinar(encoder, claimsValidas().build()));

            assertEquals("7", jwt.getSubject());
        }

        @Test
        @DisplayName("recusa token assinado com outra chave")
        void deveRecusarAssinaturaDeOutraChave() {
            JwtEncoder outraChave = config.jwtEncoder(config.jwtSecretKey("outro-segredo-com-mais-de-32-bytes!!", DEV));
            String token = assinar(outraChave, claimsValidas().build());

            assertThrows(BadJwtException.class, () -> decoder.decode(token));
        }

        @Test
        @DisplayName("recusa token de outro emissor")
        void deveRecusarOutroEmissor() {
            String token = assinar(encoder, claimsValidas().issuer("outra-api").build());

            assertThrows(BadJwtException.class, () -> decoder.decode(token));
        }

        @Test
        @DisplayName("recusa token sem jti")
        void deveRecusarTokenSemJti() {
            String token = assinar(encoder, claimsValidas().claims(claims -> claims.remove(JwtClaimNames.JTI)).build());

            assertThrows(BadJwtException.class, () -> decoder.decode(token));
        }

        @Test
        @DisplayName("recusa token que passou pelo logout")
        void deveRecusarTokenRevogado() {
            String token = assinar(encoder, claimsValidas().build());
            revocationService.revoke(decoder.decode(token));

            assertThrows(BadJwtException.class, () -> decoder.decode(token));
        }

        @Test
        @DisplayName("recusa token de uma versão anterior da conta")
        void deveRecusarVersaoAnterior() {
            String token = assinar(encoder, claimsValidas().build());
            when(userRepository.existsByIdAndTokenVersion(7L, 0)).thenReturn(false);

            assertThrows(BadJwtException.class, () -> decoder.decode(token));
        }

        @Test
        @DisplayName("recusa token expirado há mais que a tolerância de 60 s")
        void deveRecusarTokenExpirado() {
            Instant agora = Instant.now();
            String token = assinar(encoder, claimsValidas()
                    .issuedAt(agora.minus(Duration.ofHours(2)))
                    .expiresAt(agora.minus(Duration.ofHours(1)))
                    .build());

            assertThrows(BadJwtException.class, () -> decoder.decode(token));
        }

        @Test
        @DisplayName("ainda aceita token expirado há 30 s, dentro da tolerância de relógio")
        void deveAceitarTokenDentroDaTolerancia() {
            Instant agora = Instant.now();
            String token = assinar(encoder, claimsValidas()
                    .issuedAt(agora.minus(Duration.ofMinutes(10)))
                    .expiresAt(agora.minus(Duration.ofSeconds(30)))
                    .build());

            assertDoesNotThrow(() -> decoder.decode(token));
        }
    }

    @Nested
    @DisplayName("ida e volta")
    class IdaEVolta {

        @Test
        @DisplayName("token do JwtService é aceito pelo decoder e vira ROLE_ADMINISTRADOR no conversor")
        void deveIntegrarEmissaoLeituraEConversao() {
            SecretKey chave = config.jwtSecretKey(SECRET, DEV);
            JwtService jwtService = new JwtService(config.jwtEncoder(chave), ISSUER, 120);
            JwtDecoder decoder = config.jwtDecoder(chave, ISSUER, new RevokedTokenValidator(new TokenRevocationService()),
                    new TokenVersionValidator(userRepository));
            User maria = new User("maria", "maria@pontuo.com", null, null);
            maria.setId(7L);
            Authentication login = UsernamePasswordAuthenticationToken.authenticated(new AppUserDetails(maria), null, List.of(
                    new SimpleGrantedAuthority("ROLE_ADMINISTRADOR"),
                    FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY)));

            Jwt jwt = decoder.decode(jwtService.issue(login).value());
            AbstractAuthenticationToken autenticacao = config.jwtAuthenticationConverter().convert(jwt);

            assertAll(
                    () -> assertEquals("7", autenticacao.getName()),
                    () -> assertEquals(Set.of("ROLE_ADMINISTRADOR"), roles(autenticacao)));
        }

        private Set<String> roles(Authentication autenticacao) {
            return autenticacao.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .filter(authority -> authority.startsWith("ROLE_"))
                    .collect(Collectors.toSet());
        }
    }

    private static JwtClaimsSet.Builder claimsValidas() {
        Instant agora = Instant.now();
        return JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject("7")
                .id(UUID.randomUUID().toString())
                .issuedAt(agora)
                .expiresAt(agora.plus(Duration.ofHours(1)))
                .claim(JwtService.ROLES_CLAIM, "ESTUDANTE")
                .claim(JwtService.VERSION_CLAIM, 0);
    }

    private static String assinar(JwtEncoder encoder, JwtClaimsSet claims) {
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
