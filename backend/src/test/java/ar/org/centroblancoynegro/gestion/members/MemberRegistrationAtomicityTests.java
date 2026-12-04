package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.members.EnrollmentChargeRepository.BillingPeriod;
import ar.org.centroblancoynegro.gestion.members.EnrollmentChargeRepository.EnrollmentConcept;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.FamilyGroupRequest;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.GuardianRequest;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberRequest;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.PersonData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

/**
 * US-1, atomicidad: si falla el último paso del alta (el cargo de inscripción),
 * no queda ni la persona, ni el responsable, ni el grupo, ni el socio. Sin la
 * transacción del test, para ver lo que realmente quedó guardado.
 */
@SpringBootTest
class MemberRegistrationAtomicityTests {

    private static final String CATEGORY = "Categoría de prueba de atomicidad del alta";
    private static final String GROUP = "Familia de prueba de atomicidad";
    private static final String MEMBER_DOCUMENT = "90000001";
    private static final String GUARDIAN_DOCUMENT = "90000002";

    @Autowired
    MemberRegistrationService service;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EnrollmentChargeRepository enrollment;

    private int categoryId;

    @BeforeEach
    void setUp() {
        categoryId = jdbc.queryForObject("""
                INSERT INTO member_categories (name, charges_enrollment) VALUES (?, true) RETURNING id
                """, Integer.class, CATEGORY);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM member_guardians WHERE member_id IN (SELECT id FROM members WHERE member_category_id = ?)",
                categoryId);
        jdbc.update("DELETE FROM members WHERE member_category_id = ?", categoryId);
        jdbc.update("DELETE FROM people WHERE document_number IN (?, ?)", MEMBER_DOCUMENT, GUARDIAN_DOCUMENT);
        jdbc.update("DELETE FROM family_groups WHERE name = ?", GROUP);
        jdbc.update("DELETE FROM member_categories WHERE id = ?", categoryId);
    }

    @Test
    void register_whenTheEnrollmentChargeFails_leavesNothing() {
        when(enrollment.findConcept(any())).thenReturn(Optional.of(
                new EnrollmentConcept(1, "Inscripción", true, 1, new BigDecimal("4500.00"))));
        when(enrollment.findPeriod(anyInt(), anyInt())).thenReturn(Optional.of(new BillingPeriod(1, "OPEN")));
        doThrow(new IllegalStateException("Falla simulada"))
                .when(enrollment).insertCharge(anyInt(), anyInt(), anyInt(), any(), any());

        MemberRequest request = new MemberRequest(
                null,
                new PersonData("Rodrigo", "Prueba", "DNI", MEMBER_DOCUMENT, LocalDate.of(2015, 1, 1),
                        null, null, null),
                categoryId,
                LocalDate.of(2026, 1, 10),
                987_654,
                new GuardianRequest(null, new PersonData("Gabriela", "Prueba", "DNI", GUARDIAN_DOCUMENT,
                        LocalDate.of(1985, 1, 1), "gabi@prueba.com", "351 000-0000", null), "Madre"),
                new FamilyGroupRequest(null, GROUP));

        assertThatThrownBy(() -> service.register(request)).isInstanceOf(IllegalStateException.class);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM people WHERE document_number IN (?, ?)",
                Integer.class, MEMBER_DOCUMENT, GUARDIAN_DOCUMENT)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM members WHERE member_category_id = ?",
                Integer.class, categoryId)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM family_groups WHERE name = ?",
                Integer.class, GROUP)).isZero();
    }
}
