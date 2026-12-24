package ru.example.materials.service.exception;

import ru.example.materials.domain.WriteOffStatus;

public class InvalidStatusTransitionException extends RuntimeException {
    private final WriteOffStatus from;
    private final WriteOffStatus to;

    public InvalidStatusTransitionException(WriteOffStatus from, WriteOffStatus to) {
        super("Недопустимый переход статуса: " + from + " -> " + to);
        this.from = from;
        this.to = to;
    }

    public WriteOffStatus getFrom() { return from; }
    public WriteOffStatus getTo() { return to; }
}
