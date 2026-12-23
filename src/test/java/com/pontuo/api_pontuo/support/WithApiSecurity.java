package com.pontuo.api_pontuo.support;

import com.pontuo.api_pontuo.config.SecurityConfig;
import com.pontuo.api_pontuo.repository.UserRepository;
import com.pontuo.api_pontuo.security.RevokedTokenValidator;
import com.pontuo.api_pontuo.security.TokenRevocationService;
import com.pontuo.api_pontuo.security.TokenVersionValidator;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Carrega a configuração de segurança real da API num teste {@code @WebMvcTest}.
 * O segredo fica fixo aqui para o teste não depender do .env, que não existe na CI.
 * A classe de teste ainda precisa fornecer um UserDetailsService (real ou mock),
 * exigido pelo AuthenticationManager do SecurityConfig. O UserRepository, usado
 * na validação do token, já vem como mock.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import({SecurityConfig.class, RevokedTokenValidator.class, TokenRevocationService.class,
        TokenVersionValidator.class})
@MockitoBean(types = UserRepository.class)
@TestPropertySource(properties = {
        "security.jwt.secret=segredo-de-teste-com-mais-de-32-bytes!!",
        "security.jwt.issuer=api-pontuo",
        "security.jwt.expiration-minutes=120",
        "security.cors.allowed-origins=http://localhost:*"
})
public @interface WithApiSecurity {
}
