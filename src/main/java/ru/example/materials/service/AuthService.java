package ru.example.materials.service;

import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import ru.example.materials.security.JwtTokenService;
import ru.example.materials.web.dto.TokenResponse;

/**
 * Аутентификация по логину и паролю.
 */
@Service
public class AuthService {
    private final AuthenticationManager authenticationManager;
    private final JwtTokenService tokens;

    public AuthService(AuthenticationManager authenticationManager, JwtTokenService tokens) {
        this.authenticationManager = authenticationManager;
        this.tokens = tokens;
    }

    public TokenResponse login(String username, String password) {
        try {
            var authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(username, password));
            return tokens.issue(authentication);
        } catch (AccountStatusException ex) {
            // Отключённый пользователь получает тот же ответ 401, что и при неверном пароле:
            // по ответу нельзя узнать, существует ли аккаунт и активен ли он.
            throw new BadCredentialsException("Неверные учётные данные", ex);
        }
    }
}
