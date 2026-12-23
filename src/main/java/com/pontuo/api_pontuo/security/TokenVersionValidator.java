package com.pontuo.api_pontuo.security;

import com.pontuo.api_pontuo.repository.UserRepository;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/** Recusa o token quando a conta foi alterada ou excluída depois do login. */
@Component
public class TokenVersionValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error OUTDATED = new OAuth2Error(
            "invalid_token", "O token não é mais válido.", null);

    private final UserRepository userRepository;

    public TokenVersionValidator(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        // Token sem versão é anterior à V17 e tem o username no subject.
        Number version = token.getClaim(JwtService.VERSION_CLAIM);
        if (version == null || !userRepository.existsByIdAndTokenVersion(
                Long.valueOf(token.getSubject()), version.intValue())) {
            return OAuth2TokenValidatorResult.failure(OUTDATED);
        }
        return OAuth2TokenValidatorResult.success();
    }
}
