package com.pontuo.api_pontuo.security;

import com.pontuo.api_pontuo.entity.User;
import com.pontuo.api_pontuo.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Estratégia de carga do usuário no login (<b>Strategy</b>): o
 * {@code DaoAuthenticationProvider} depende apenas da interface
 * {@code UserDetailsService} e chama esta implementação, que busca no banco por
 * username ou email. Uma origem diferente de usuários entraria como outra
 * implementação, sem mudar o fluxo de autenticação.
 */
@Service
public class AppUserDetailsService implements UserDetailsService {

    private final UserRepository repository;

    public AppUserDetailsService(UserRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String login) throws UsernameNotFoundException {
        // O username não aceita "@", então o email de uma pessoa nunca encontra a conta de outra.
        User user = (login.contains("@") ? repository.findByEmail(login) : repository.findByUsername(login))
                .orElseThrow(() -> new UsernameNotFoundException("Credenciais inválidas."));
        return new AppUserDetails(user);
    }
}
