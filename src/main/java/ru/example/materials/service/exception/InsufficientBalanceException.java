package ru.example.materials.service.exception;

public class InsufficientBalanceException extends RuntimeException {
    public InsufficientBalanceException() { super("Недостаточно остатка материала"); }
}
