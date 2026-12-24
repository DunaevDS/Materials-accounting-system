package ru.example.materials.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import ru.example.materials.web.dto.PageResponse;

@DisplayName("PageResponse.from(Page)")
class PageResponseTest {

    @Test
    @DisplayName("Заполняет content, page, size, totalElements, totalPages")
    void mapsPageFields() {
        List<String> content = List.of("a", "b");
        Page<String> page = new PageImpl<>(content, PageRequest.of(1, 2), 5);

        PageResponse<String> response = PageResponse.from(page);

        assertThat(response.content()).containsExactly("a", "b");
        assertThat(response.page()).isEqualTo(1);
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalElements()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
    }

    @Test
    @DisplayName("Пустая страница: totalPages=0, totalElements=0")
    void mapsEmptyPage() {
        PageResponse<String> response = PageResponse.from(Page.empty(PageRequest.of(0, 10)));

        assertThat(response.content()).isEmpty();
        assertThat(response.page()).isZero();
        assertThat(response.size()).isEqualTo(10);
        assertThat(response.totalElements()).isZero();
        assertThat(response.totalPages()).isZero();
    }

    @Test
    @DisplayName("Последняя неполная страница корректно считает totalPages")
    void mapsLastPartialPage() {
        Page<String> page = new PageImpl<>(List.of("z"), PageRequest.of(2, 2), 5);

        PageResponse<String> response = PageResponse.from(page);

        assertThat(response.page()).isEqualTo(2);
        assertThat(response.totalPages()).isEqualTo(3);
        assertThat(response.totalElements()).isEqualTo(5);
    }
}
