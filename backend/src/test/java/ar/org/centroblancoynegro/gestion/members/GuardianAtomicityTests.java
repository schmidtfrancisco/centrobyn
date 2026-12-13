package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.members.GuardianDtos.LinkGuardianRequest;
import ar.org.centroblancoynegro.gestion.people.PeopleDtos.PersonData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.sql.Date;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

/**
 * US-9, atomicidad: si falla el vínculo, no queda creada la persona nueva ni
 * completados los datos de la existente. Sin la transacción del test, para ver
 * lo que realmente quedó guardado.
 */
@SpringBootTest
class GuardianAtomicityTests {

    private static final String CATEGORY = "Categoría de prueba de atomicidad de responsables";
    private static final String MEMBER_DOCUMENT = "90090001";
    private static final String GUARDIAN_DOCUMENT = "90090002";
    private static final String EXISTING_DOCUMENT = "90090003";

    @Autowired
    GuardianService service;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoSpyBean
    MemberGuardianRepository guardians;

    private int categoryId;
    private int memberId;

    @BeforeEach
    void setUp() {
        categoryId = jdbc.queryForObject("INSERT INTO member_categories (name) VALUES (?) RETURNING id",
                Integer.class, CATEGORY);
        int personId = jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_number, birth_date)
                VALUES ('Rodrigo', 'Prueba', ?, ?) RETURNING id
                """, Integer.class, MEMBER_DOCUMENT, Date.valueOf(LocalDate.of(2016, 1, 1)));
        memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, (SELECT coalesce(max(member_number), 0) + 1 FROM members), ?, 'ACTIVE', DATE '2020-01-01')
                RETURNING id
                """, Integer.class, personId, categoryId);
        doThrow(new IllegalStateException("Falla simulada")).when(guardians).saveAndFlush(any());
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM member_guardians WHERE member_id = ?", memberId);
        jdbc.update("DELETE FROM members WHERE id = ?", memberId);
        jdbc.update("DELETE FROM people WHERE document_number IN (?, ?, ?)", MEMBER_DOCUMENT, GUARDIAN_DOCUMENT,
                EXISTING_DOCUMENT);
        jdbc.update("DELETE FROM member_categories WHERE id = ?", categoryId);
    }

    @Test
    void link_whenTheLinkFails_doesNotCreateThePerson() {
        LinkGuardianRequest request = new LinkGuardianRequest(null,
                new PersonData("Claudia", "Prueba", "DNI", GUARDIAN_DOCUMENT, LocalDate.of(1980, 1, 1),
                        "atomicidad.us9@correo.com", "351", null),
                null, "Madre", true);

        assertThatThrownBy(() -> service.link(memberId, request)).hasMessage("Falla simulada");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM people WHERE document_number = ?", Integer.class,
                GUARDIAN_DOCUMENT)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM member_guardians WHERE member_id = ?", Integer.class,
                memberId)).isZero();
    }

    @Test
    void link_whenTheLinkFails_doesNotCompleteTheExistingPerson() {
        int existingId = jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_number, email)
                VALUES ('Norma', 'Prueba', ?, 'norma.us9@correo.com') RETURNING id
                """, Integer.class, EXISTING_DOCUMENT);
        LinkGuardianRequest request = new LinkGuardianRequest(existingId, null,
                new GuardianDtos.CompleteData(LocalDate.of(1955, 2, 2), null, "351"), null, false);

        assertThatThrownBy(() -> service.link(memberId, request)).hasMessage("Falla simulada");

        assertThat(jdbc.queryForMap("SELECT birth_date, phone FROM people WHERE id = ?", existingId))
                .containsEntry("birth_date", null)
                .containsEntry("phone", null);
    }
}
