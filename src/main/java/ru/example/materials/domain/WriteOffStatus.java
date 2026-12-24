package ru.example.materials.domain;

/**
 * Статусы списания.
 */
public enum WriteOffStatus {
    NEW, APPROVED, DONE;

    /**
     * Проверяет допустимость перехода в указанный статус.
     * Переходы заданы прямо в enum: состояний три, отдельная таблица или Spring Statemachine избыточны.
     * DONE терминальный — повторные approve/complete отклоняются.
     */
    public boolean canTransitionTo(WriteOffStatus target) {
        return switch (this) {
            case NEW -> target == APPROVED;
            case APPROVED -> target == DONE;
            case DONE -> false;
        };
    }
}
