package ru.example.materials.service.exception;

public class IdempotencyKeyReuseException extends RuntimeException {
    public IdempotencyKeyReuseException() { super("Idempotency-Key уже использован для другого запроса"); }
}
