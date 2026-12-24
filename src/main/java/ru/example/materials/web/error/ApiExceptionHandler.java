package ru.example.materials.web.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import ru.example.materials.service.exception.*;

/**
 * Единый обработчик ошибок API в формате RFC 7807 ({@code application/problem+json}).
 * Дополнительное поле {@code code} — машинный код ошибки: клиент опирается на него, а не на текст.
 * 500 отдаётся без деталей, причина пишется в лог.
 */
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidStatusTransitionException.class)
    ProblemDetail invalidTransition(InvalidStatusTransitionException ex, HttpServletRequest request) {
        var problem = conflict(HttpStatus.CONFLICT, "INVALID_STATUS_TRANSITION", ex.getMessage(), request);
        problem.setProperty("from", ex.getFrom().name());
        problem.setProperty("to", ex.getTo().name());
        return problem;
    }

    @ExceptionHandler(InsufficientBalanceException.class)
    ProblemDetail insufficientBalance(InsufficientBalanceException ex, HttpServletRequest request) {
        return conflict(HttpStatus.CONFLICT, "INSUFFICIENT_BALANCE", ex.getMessage(), request);
    }

    @ExceptionHandler(IdempotencyKeyReuseException.class)
    ProblemDetail idempotencyKeyReuse(IdempotencyKeyReuseException ex, HttpServletRequest request) {
        return conflict(HttpStatus.UNPROCESSABLE_CONTENT, "IDEMPOTENCY_KEY_REUSE", ex.getMessage(), request);
    }

    @ExceptionHandler(BadRequestException.class)
    ProblemDetail badRequest(BadRequestException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "BAD_REQUEST", ex.getMessage(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidBody(MethodArgumentNotValidException ex, HttpServletRequest request) {
        var problem = problem(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Проверьте поля запроса", request);
        problem.setProperty("errors", ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(error.getField(), Objects.toString(error.getDefaultMessage(), "Недопустимое значение")))
                .toList());
        return problem;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail invalidParameters(ConstraintViolationException ex, HttpServletRequest request) {
        var problem = problem(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Проверьте параметры запроса", request);
        problem.setProperty("errors", ex.getConstraintViolations().stream()
                .map(error -> new FieldViolation(error.getPropertyPath().toString(), error.getMessage())).toList());
        return problem;
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail invalidFormat(HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Некорректный формат данных запроса", request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail dataConflict(HttpServletRequest request) {
        // Нарушение уникальности или другого ограничения БД (например, дубль кода материала) —
        // это конфликт данных (409), а не внутренняя ошибка (500).
        return conflict(HttpStatus.CONFLICT, "DATA_INTEGRITY_VIOLATION", "Конфликт данных", request);
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<ProblemDetail> badCredentials(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problem(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Неверные учётные данные", request));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail forbidden(HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "FORBIDDEN", "Недостаточно прав", request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> unexpected(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse error && error.getStatusCode().is4xxClientError()) {
            var status = HttpStatus.valueOf(error.getStatusCode().value());
            return ResponseEntity.status(status).headers(error.getHeaders())
                    .body(problem(status, status.name(), "Некорректный запрос", request));
        }
        log.error("request_failed", ex);
        return ResponseEntity.internalServerError()
                .body(problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Внутренняя ошибка сервера", request));
    }

    private static ProblemDetail conflict(HttpStatus status, String code, String detail, HttpServletRequest request) {
        log.warn("request_conflict code={}", code);
        return problem(status, code, detail, request);
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail, HttpServletRequest request) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code);
        problem.setInstance(URI.create(request.getRequestURI()));
        return problem;
    }

    private record FieldViolation(String field, String message) {}
}
