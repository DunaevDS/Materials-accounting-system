package ru.example.materials.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Прокидывает идентификатор запроса в MDC и заголовок ответа {@code X-Request-Id}.
 */
@Component
public class RequestIdFilter extends OncePerRequestFilter {
    private static final String HEADER = "X-Request-Id";
    private static final Pattern SAFE_REQUEST_ID = Pattern.compile("[A-Za-z0-9._:-]{1,128}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        // Чужой X-Request-Id принимаем, только если он состоит из безопасных символов:
        // так посторонний текст не попадёт в логи и заголовок ответа.
        String requestId = header != null && SAFE_REQUEST_ID.matcher(header).matches() ? header : UUID.randomUUID().toString();
        MDC.put("requestId", requestId);
        MDC.put("httpMethod", request.getMethod());
        MDC.put("requestPath", request.getRequestURI());
        try {
            response.setHeader(HEADER, requestId);
            chain.doFilter(request, response);
        } finally {
            // Потоки сервера переиспользуются, поэтому MDC очищаем после запроса,
            // иначе значения попадут в логи следующего запроса.
            MDC.remove("requestId");
            MDC.remove("httpMethod");
            MDC.remove("requestPath");
        }
    }
}
