package com.pontuo.api_pontuo.security;

import com.pontuo.api_pontuo.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TokenVersionValidator")
class TokenVersionValidatorTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private TokenVersionValidator validator;

    @Test
    @DisplayName("aceita token com a versão atual da conta")
    void deveAceitarVersaoAtual() {
        when(userRepository.existsByIdAndTokenVersion(7L, 3)).thenReturn(true);

        assertFalse(validator.validate(token("7", 3L)).hasErrors());
    }

    @Test
    @DisplayName("recusa token de conta excluída ou que mudou de versão")
    void deveRecusarContaAlteradaOuExcluida() {
        when(userRepository.existsByIdAndTokenVersion(7L, 3)).thenReturn(false);

        assertEquals(List.of("invalid_token"), codigosDeErro(validator.validate(token("7", 3L))));
    }

    @Test
    @DisplayName("recusa token sem versão, cujo subject ainda é o username, sem consultar o banco")
    void deveRecusarTokenSemVersao() {
        Jwt antigo = Jwt.withTokenValue("token").header("alg", "HS256").subject("maria").build();

        assertEquals(List.of("invalid_token"), codigosDeErro(validator.validate(antigo)));
        verifyNoInteractions(userRepository);
    }

    private static Jwt token(String userId, Long version) {
        return Jwt.withTokenValue("token").header("alg", "HS256")
                .subject(userId).claim(JwtService.VERSION_CLAIM, version).build();
    }

    private static List<String> codigosDeErro(OAuth2TokenValidatorResult result) {
        return result.getErrors().stream().map(OAuth2Error::getErrorCode).toList();
    }
}
