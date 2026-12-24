package ru.example.materials.unit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import ru.example.materials.domain.WriteOffStatus;

@DisplayName("Машина состояний WriteOffStatus")
class WriteOffStatusTest {

    @Test
    @DisplayName("NEW -> APPROVED разрешён")
    void newToApprovedAllowed() {
        assertThat(WriteOffStatus.NEW.canTransitionTo(WriteOffStatus.APPROVED)).isTrue();
    }

    @Test
    @DisplayName("APPROVED -> DONE разрешён")
    void approvedToDoneAllowed() {
        assertThat(WriteOffStatus.APPROVED.canTransitionTo(WriteOffStatus.DONE)).isTrue();
    }

    @Test
    @DisplayName("NEW -> DONE запрещён (нельзя пропустить APPROVED)")
    void newToDoneForbidden() {
        assertThat(WriteOffStatus.NEW.canTransitionTo(WriteOffStatus.DONE)).isFalse();
    }

    @Test
    @DisplayName("APPROVED -> APPROVED запрещён")
    void approvedToApprovedForbidden() {
        assertThat(WriteOffStatus.APPROVED.canTransitionTo(WriteOffStatus.APPROVED)).isFalse();
    }

    @Test
    @DisplayName("NEW -> NEW запрещён")
    void newToNewForbidden() {
        assertThat(WriteOffStatus.NEW.canTransitionTo(WriteOffStatus.NEW)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(WriteOffStatus.class)
    @DisplayName("DONE является терминальным состоянием")
    void doneIsTerminal(WriteOffStatus target) {
        assertThat(WriteOffStatus.DONE.canTransitionTo(target)).isFalse();
    }

    @Test
    @DisplayName("Полный набор допустимых переходов: только NEW->APPROVED и APPROVED->DONE")
    void onlyTwoTransitionsAreAllowed() {
        int allowed = 0;
        for (WriteOffStatus from : WriteOffStatus.values()) {
            for (WriteOffStatus to : WriteOffStatus.values()) {
                if (from.canTransitionTo(to)) {
                    allowed++;
                    assertThat(from == WriteOffStatus.NEW ? to == WriteOffStatus.APPROVED : to == WriteOffStatus.DONE)
                            .as("недопустимый переход %s -> %s", from, to)
                            .isTrue();
                }
            }
        }
        assertThat(allowed).isEqualTo(2);
    }
}
