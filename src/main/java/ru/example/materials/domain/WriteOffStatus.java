package ru.example.materials.domain;

/**
 * Статусы списания.
 */
public enum WriteOffStatus {
    NEW, APPROVED, DONE;

    /** Проверяет допустимость перехода в указанный статус. */
    public boolean canTransitionTo(WriteOffStatus target) {
        return switch (this) {
            case NEW -> target == APPROVED;
            case APPROVED -> target == DONE;
            case DONE -> false;
        };
    }
}
