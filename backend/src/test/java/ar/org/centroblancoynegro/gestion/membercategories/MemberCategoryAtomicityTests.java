package ar.org.centroblancoynegro.gestion.membercategories;

import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryDtos.MemberCategoryRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * US-12, atomicidad: si falla la creación del concepto de cuota, la categoría
 * no queda creada. Sin la transacción del test, para ver lo que realmente
 * quedó guardado.
 */
@SpringBootTest
class MemberCategoryAtomicityTests {

    private static final String NAME = "Categoría de prueba de atomicidad";

    @Autowired
    MemberCategoryService service;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    MembershipConceptRepository concepts;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM member_categories WHERE name = ?", NAME);
    }

    @Test
    void create_whenTheConceptFails_doesNotLeaveTheCategory() {
        doThrow(new IllegalStateException("Falla simulada")).when(concepts).createDefault(any());

        assertThatThrownBy(() -> service.create(
                new MemberCategoryRequest(null, NAME, null, null, null, null, false)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM member_categories WHERE name = ?",
                Integer.class, NAME)).isZero();
    }
}
