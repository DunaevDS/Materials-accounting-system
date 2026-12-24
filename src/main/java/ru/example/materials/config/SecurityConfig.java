package ru.example.materials.config;

import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import ru.example.materials.security.AuthenticatedUserMdcFilter;
import ru.example.materials.security.RequestIdFilter;

/**
 * Конфигурация безопасности: выдача и проверка JWT.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    /** Значение JWT-секрета по умолчанию для профиля demo. */
    static final String DEMO_JWT_SECRET =
            "bWF0ZXJpYWxzLWFjY291bnRpbmctc3lzdGVtLWRldi1zZWNyZXQta2V5LTEyMzQ1Ng==";

    @Bean
    public SecretKey jwtSecretKey(JwtProperties properties) {
        // Встроенный секрет подходит только для локального demo. Если он используется,
        // пишем предупреждение: вне demo нужен собственный JWT_SECRET.
        if (DEMO_JWT_SECRET.equals(properties.secret())) {
            log.warn("demo_jwt_secret_in_use: задайте собственный JWT_SECRET вне локального demo-окружения");
        }
        byte[] key = Base64.getDecoder().decode(properties.secret());
        // Если ключ короче 32 байт, приложение не стартует: слабый секрет должен быть заметен сразу при запуске.
        if (key.length < 32) { throw new IllegalArgumentException("JWT_SECRET должен содержать не менее 32 байт после Base64-декодирования"); }
        return new SecretKeySpec(key, "HmacSHA256");
    }

    /** Кодировщик JWT на симметричном ключе (HS256: достаточно одного секрета, отдельный auth-сервер не нужен). */
    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return NimbusJwtEncoder.withSecretKey(jwtSecretKey).build();
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtSecretKey, JwtProperties properties) {
        var decoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        // Токен без срока действия (exp) отклоняем, даже если подпись верна.
        OAuth2TokenValidator<Jwt> expirationRequired = jwt -> jwt.getExpiresAt() != null
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "JWT must contain exp claim", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuer()), expirationRequired));
        return decoder;
    }

    /**
     * PasswordEncoder с поддержкой префиксов алгоритмов ({@code {bcrypt}}).
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    /**
     * Преобразует claim {@code roles} в authorities с префиксом {@code ROLE_}.
     */
    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        var authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("ROLE_");
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    /**
     * Отключает автоматическую регистрацию {@link RequestIdFilter} в servlet-контейнере.
     */
    @Bean
    public FilterRegistrationBean<RequestIdFilter> requestIdRegistration(RequestIdFilter filter) {
        // Автоматическую регистрацию фильтра в контейнере отключаем: иначе он сработает вне security-цепочки.
        // В цепочку его вставляет securityFilterChain — строго до BearerTokenAuthenticationFilter.
        var registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationConverter jwtConverter,
                                                   RequestIdFilter requestIdFilter) throws Exception {
        AuthenticationEntryPoint unauthorized = (request, response, ex) -> {
            response.setHeader("WWW-Authenticate", "Bearer");
            writeProblem(response, 401, "Unauthorized", "UNAUTHORIZED");
        };
        AccessDeniedHandler forbidden = (request, response, ex) -> writeProblem(response, 403, "Forbidden", "FORBIDDEN");
        http
                // Сервер не хранит сессии: каждый запрос несёт JWT, поэтому CSRF, form-login и httpBasic не нужны.
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Без токена доступны только вход и Actuator для мониторинга, остальное — по JWT.
                        // Учтите: health, prometheus и metrics открыты во всех профилях, а не только в demo.
                        .requestMatchers("/api/v1/auth/login", "/actuator/health/**", "/actuator/info",
                                "/actuator/prometheus", "/actuator/metrics/**").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .oauth2ResourceServer(oauth2 -> oauth2.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter)))
                // Порядок важен: requestId нужен в логах ещё до проверки токена,
                // а имя пользователя известно только после неё.
                .addFilterBefore(requestIdFilter, BearerTokenAuthenticationFilter.class)
                .addFilterAfter(new AuthenticatedUserMdcFilter(), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    /**
     * Записывает ответ в формате {@code application/problem+json}.
     * Фильтры безопасности срабатывают до {@code @RestControllerAdvice}, поэтому формат пишется вручную.
     */
    private static void writeProblem(HttpServletResponse response, int status, String title, String code) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"code\":\"" + code + "\"}");
    }
}
