package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-1: registrar el alta de un socio. Corre contra la base de tests con el
 * reloj fijo en el 10/09/2026 a las 23:30 de Argentina, cuando en UTC ya es
 * 11/09: las fechas de negocio son las de Argentina. Cada test se deshace al
 * terminar. Las cuentas de prueba usan números 9.x.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MemberRegistrationIntegrationTests.FixedClock.class)
class MemberRegistrationIntegrationTests {

    /** 23:30 del 10/09 en Argentina: en UTC ya es 11/09. La fecha de negocio es la de Argentina. */
    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 9, 10, 23, 30, 0, 0, ClockConfig.CLUB_ZONE);
    static final LocalDate TODAY = NOW.toLocalDate();

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW.toInstant(), ClockConfig.CLUB_ZONE);
        }
    }

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/members";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JsonMapper json;

    @Autowired
    EntityManager entityManager;

    private record Login(MockHttpSession session, Cookie xsrf) {
    }

    private Login staff;
    private int incomeAccountId;
    private int adultCategoryId;
    private int enrollmentCategoryId;
    private int people;

    @BeforeEach
    void setUp() throws Exception {
        staff = login("secretaria@test.com", "STAFF");
        int rootId = insertAccount(null, "9", "Cuentas de prueba", false);
        incomeAccountId = insertAccount(rootId, "9.1", "Inscripciones", true);
        adultCategoryId = insertCategory("Activo", false, true);
        enrollmentCategoryId = insertCategory("Cadete", true, true);
        jdbc.update("UPDATE club_settings SET enrollment_concept_id = NULL WHERE id = 1");
    }

    // ---- Alta válida -------------------------------------------------------

    @Test
    void register_newAdult_isActiveWithItsDateAndNumber_andCreatesThePerson() throws Exception {
        Map<String, Object> request = request(newPerson("Rodrigo", "Sosa", "30111222", "1990-05-01"));
        request.put("joinedOn", "2026-08-01");
        request.put("memberNumber", 1848);

        MvcResult result = register(request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.memberNumber").value(1848))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.joinedOn").value("2026-08-01"))
                .andExpect(jsonPath("$.person.firstName").value("Rodrigo"))
                .andExpect(jsonPath("$.person.lastName").value("Sosa"))
                .andExpect(jsonPath("$.category.id").value(adultCategoryId))
                .andExpect(jsonPath("$.category.name").value("Activo prueba"))
                .andExpect(jsonPath("$.familyGroup").value((Object) null))
                .andReturn();

        int id = idOf(result);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo(URL + "/" + id);
        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT m.status::text AS status, m.joined_on, m.member_number, m.left_on, m.category_overridden,
                       m.family_group_id, p.document_type::text AS document_type, p.document_number, p.birth_date
                FROM members m JOIN people p ON p.id = m.person_id WHERE m.id = ?
                """, id);
        assertThat(row)
                .containsEntry("status", "ACTIVE")
                .containsEntry("joined_on", Date.valueOf("2026-08-01"))
                .containsEntry("member_number", 1848)
                .containsEntry("left_on", null)
                .containsEntry("category_overridden", false)
                .containsEntry("family_group_id", null)
                .containsEntry("document_type", "DNI")
                .containsEntry("document_number", "30111222")
                .containsEntry("birth_date", Date.valueOf("1990-05-01"));
        // El historial arranca con el primer cambio; la cuota la emite la facturación mensual.
        assertThat(count("SELECT COUNT(*) FROM member_status_changes WHERE member_id = ?", id)).isZero();
        assertThat(count("SELECT COUNT(*) FROM member_category_changes WHERE member_id = ?", id)).isZero();
        assertThat(count("SELECT COUNT(*) FROM charges WHERE member_id = ?", id)).isZero();
    }

    @Test
    void register_canBeDoneByAnAdministrator() throws Exception {
        Login admin = login("admin@test.com", "ADMIN");
        mvc.perform(mutation(post(URL), admin).content(toJson(request(newPerson("Ana", "Paz", "30000001",
                        "1980-01-01")))))
                .andExpect(status().isCreated());
    }

    @Test
    void register_joinedOnToday_isAccepted_butTomorrowIsRejected() throws Exception {
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("joinedOn", TODAY.plusDays(1).toString());
        register(request)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("FUTURE_JOIN_DATE"));

        request.put("joinedOn", TODAY.toString());
        register(request).andExpect(status().isCreated());
    }

    @Test
    void register_documentNumberIsStoredWithoutDots() throws Exception {
        int id = idOf(register(request(newPerson("Ana", "Paz", "31.204.660", "1980-01-01")))
                .andExpect(status().isCreated()).andReturn());
        entityManager.flush();
        assertThat(jdbc.queryForObject(
                "SELECT p.document_number FROM members m JOIN people p ON p.id = m.person_id WHERE m.id = ?",
                String.class, id)).isEqualTo("31204660");
    }

    // ---- Datos mínimos -------------------------------------------------------

    @Test
    void register_withoutTheMinimumData_listsTheMissingFields() throws Exception {
        Map<String, Object> person = newPerson("  ", null, "", null);
        expectValidationError(register(request(person)),
                "person.firstName", "person.lastName", "person.documentNumber", "person.birthDate");
    }

    @Test
    void register_withoutPersonCategoryDateOrNumber_isRejected() throws Exception {
        Map<String, Object> request = new LinkedHashMap<>();
        expectValidationError(register(request),
                "person.firstName", "person.lastName", "person.documentNumber", "person.birthDate",
                "categoryId", "joinedOn", "memberNumber");
    }

    @Test
    void register_withoutMemberNumber_isRejected() throws Exception {
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.remove("memberNumber");
        expectValidationError(register(request), "memberNumber");
    }

    @Test
    void register_withANonNumericMemberNumber_isRejected() throws Exception {
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("memberNumber", "12A");
        expectValidationError(register(request), "memberNumber");
        request.put("memberNumber", -3);
        expectValidationError(register(request), "memberNumber");
    }

    @Test
    void register_withAnUnknownCategory_isRejected() throws Exception {
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("categoryId", 999_999);
        expectValidationError(register(request), "categoryId");
    }

    @Test
    void register_withABirthDateInTheFuture_isRejected() throws Exception {
        expectValidationError(register(request(newPerson("Ana", "Paz", "30000001",
                TODAY.plusDays(1).toString()))), "person.birthDate");
    }

    @Test
    void register_withAnInvalidEmail_isRejected() throws Exception {
        Map<String, Object> person = newPerson("Ana", "Paz", "30000001", "1980-01-01");
        person.put("email", "no-es-un-mail");
        expectValidationError(register(request(person)), "person.email");
    }

    // ---- Persona existente -------------------------------------------------

    @Test
    void register_existingPerson_reusesItWithoutDuplicating() throws Exception {
        int personId = insertPerson("Gabriela", "Bianchi", "31204660", LocalDate.of(1985, 5, 9), "gabi@correo.com");
        jdbc.update("INSERT INTO teachers (person_id) VALUES (?)", personId);
        int before = count("SELECT COUNT(*) FROM people");

        Map<String, Object> request = request(null);
        request.put("personId", personId);
        // Lo que trae person no reemplaza lo que la persona ya tiene.
        Map<String, Object> person = newPerson("Otra", "Persona", "99999999", "2000-01-01");
        person.put("email", "otro@correo.com");
        person.put("phone", "351 602-7734");
        request.put("person", person);

        register(request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.person.id").value(personId))
                .andExpect(jsonPath("$.person.firstName").value("Gabriela"));
        entityManager.flush();
        assertThat(count("SELECT COUNT(*) FROM people")).isEqualTo(before);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT first_name, document_number, birth_date, email, phone FROM people WHERE id = ?", personId);
        assertThat(row)
                .containsEntry("first_name", "Gabriela")
                .containsEntry("document_number", "31204660")
                .containsEntry("birth_date", Date.valueOf("1985-05-09"))
                .containsEntry("email", "gabi@correo.com")
                // Solo se completan los datos vacíos.
                .containsEntry("phone", "351 602-7734");
    }

    @Test
    void register_existingPersonWithoutDocumentAndBirthDate_needsThem() throws Exception {
        int personId = insertPerson("Ramón", "Ferreyra", null, null, null);
        Map<String, Object> request = request(null);
        request.put("personId", personId);

        expectValidationError(register(request), "person.documentNumber", "person.birthDate");
    }

    @Test
    void register_existingPersonWithoutDocumentAndBirthDate_completesThem() throws Exception {
        int personId = insertPerson("Ramón", "Ferreyra", null, null, null);
        Map<String, Object> request = request(null);
        request.put("personId", personId);
        Map<String, Object> person = new LinkedHashMap<>();
        person.put("documentType", "LE");
        person.put("documentNumber", "5123456");
        person.put("birthDate", "1950-03-02");
        request.put("person", person);

        register(request).andExpect(status().isCreated());
        entityManager.flush();
        assertThat(jdbc.queryForMap(
                "SELECT document_type::text AS document_type, document_number, birth_date FROM people WHERE id = ?",
                personId))
                .containsEntry("document_type", "LE")
                .containsEntry("document_number", "5123456")
                .containsEntry("birth_date", Date.valueOf("1950-03-02"));
    }

    @Test
    void register_completingADocumentThatAnotherPersonHas_isRejected() throws Exception {
        int holderId = insertPerson("Laura", "Fernández", "28111222", LocalDate.of(1980, 1, 1), null);
        int personId = insertPerson("Ramón", "Ferreyra", null, LocalDate.of(1950, 3, 2), null);
        Map<String, Object> request = request(null);
        request.put("personId", personId);
        request.put("person", Map.of("documentType", "DNI", "documentNumber", "28111222"));

        register(request)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"))
                .andExpect(jsonPath("$.details.fields[0]").value("person.documentNumber"))
                .andExpect(jsonPath("$.details.person.id").value(holderId));
    }

    @Test
    void register_withAnUnknownPersonId_isRejected() throws Exception {
        Map<String, Object> request = request(null);
        request.put("personId", 999_999);
        expectValidationError(register(request), "personId");
    }

    // ---- Persona ya socia ----------------------------------------------------

    @Test
    void register_personThatIsAlreadyAnActiveMember_isRejected() throws Exception {
        int personId = insertPerson("Marcelo", "Sosa", "24905771", LocalDate.of(1975, 1, 1), null);
        int memberId = insertMember(personId, 1156, true);
        Map<String, Object> request = request(null);
        request.put("personId", personId);

        register(request)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PERSON_ALREADY_MEMBER"))
                .andExpect(jsonPath("$.details.member.id").value(memberId))
                .andExpect(jsonPath("$.details.member.memberNumber").value(1156))
                .andExpect(jsonPath("$.details.member.status").value("ACTIVE"));
    }

    @Test
    void register_personThatIsAnInactiveMember_isRejectedSayingSo() throws Exception {
        int personId = insertPerson("Héctor", "Gauna", "14552019", LocalDate.of(1960, 1, 1), null);
        insertMember(personId, 412, false);
        Map<String, Object> request = request(null);
        request.put("personId", personId);

        register(request)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PERSON_ALREADY_MEMBER"))
                .andExpect(jsonPath("$.details.member.status").value("INACTIVE"));
    }

    // ---- Categoría -----------------------------------------------------------

    @Test
    void register_withAnInactiveCategory_isRejected() throws Exception {
        int inactiveId = insertCategory("Vitalicio", false, false);
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("categoryId", inactiveId);

        register(request)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_INACTIVE"));
        entityManager.flush();
        assertThat(count("SELECT COUNT(*) FROM people WHERE document_number = '30000001'")).isZero();
    }

    // ---- Número de socio -----------------------------------------------------

    @Test
    void nextNumber_isTheOneAfterTheHighest_countingInactiveMembers_withoutFillingGaps() throws Exception {
        int max = jdbc.queryForObject("SELECT COALESCE(MAX(member_number), 0) FROM members", Integer.class);
        insertMember(insertPerson("Uno", "Prueba", null, null, null), max + 3, true);
        insertMember(insertPerson("Dos", "Prueba", null, null, null), max + 10, false);

        mvc.perform(get(URL + "/next-number").session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberNumber").value(max + 11));
    }

    @Test
    void register_withANumberOfAnInactiveMember_isRejected() throws Exception {
        insertMember(insertPerson("Héctor", "Gauna", null, null, null), 412, false);
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("memberNumber", 412);

        register(request)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_VALUE"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder("memberNumber")));
    }

    // ---- Nueva persona: documento y mail -------------------------------------

    @Test
    void register_newPersonWithARepeatedDocument_saysWhoHasIt() throws Exception {
        int holderId = insertPerson("María Elena", "Gauna", "26731408", LocalDate.of(1978, 1, 1), null);
        insertMember(holderId, 204, true);

        register(request(newPerson("Rodrigo", "Sosa", "26.731.408", "2011-11-27")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder("person.documentNumber")))
                .andExpect(jsonPath("$.details.person.id").value(holderId))
                .andExpect(jsonPath("$.details.person.firstName").value("María Elena"))
                .andExpect(jsonPath("$.details.person.lastName").value("Gauna"))
                .andExpect(jsonPath("$.details.person.member.memberNumber").value(204));
    }

    @Test
    void register_sameNumberWithAnotherDocumentType_isNotADuplicate() throws Exception {
        insertPerson("María Elena", "Gauna", "26731408", LocalDate.of(1978, 1, 1), null);
        Map<String, Object> person = newPerson("Rodrigo", "Sosa", "26731408", "1990-11-27");
        person.put("documentType", "PASSPORT");
        register(request(person)).andExpect(status().isCreated());
    }

    @Test
    void register_newPersonWithARepeatedDocumentOfANonMember_hasNoMember() throws Exception {
        insertPerson("Gabriela", "Bianchi", "31204660", LocalDate.of(1985, 5, 9), null);
        register(request(newPerson("Gabi", "Bianchi", "31204660", "1985-05-09")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.person.member").value((Object) null));
    }

    @Test
    void register_newPersonWithAnEmailThatAnotherPersonHas_isNotBlocked() throws Exception {
        insertPerson("Laura", "Fernández", null, null, "laura@correo.com");
        Map<String, Object> person = newPerson("Rodrigo", "Sosa", "30111222", "1990-05-01");
        person.put("email", "Laura@Correo.com");
        register(request(person)).andExpect(status().isCreated());
    }

    // ---- Responsables --------------------------------------------------------

    @Test
    void register_minorWithoutGuardian_isRejected() throws Exception {
        // Cumple 18 mañana: hoy todavía es menor.
        String birthDate = TODAY.minusYears(18).plusDays(1).toString();
        register(request(newPerson("Rodrigo", "Sosa", "48312905", birthDate)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GUARDIAN_REQUIRED"));
    }

    @Test
    void register_turning18Today_doesNotNeedAGuardian() throws Exception {
        String birthDate = TODAY.minusYears(18).toString();
        register(request(newPerson("Rodrigo", "Sosa", "48312905", birthDate))).andExpect(status().isCreated());
    }

    @Test
    void register_minorWithAnExistingGuardian_linksItAsPrimary() throws Exception {
        int guardianId = insertPerson("Gabriela", "Bianchi", "31204660", LocalDate.of(1985, 5, 9), null);
        Map<String, Object> request = request(newPerson("Rodrigo", "Sosa Bianchi", "48312905", "2011-11-27"));
        request.put("guardian", Map.of("personId", guardianId, "relationship", "Madre"));

        int id = idOf(register(request).andExpect(status().isCreated()).andReturn());
        entityManager.flush();
        assertThat(jdbc.queryForMap(
                "SELECT guardian_person_id, relationship, is_primary FROM member_guardians WHERE member_id = ?", id))
                .containsEntry("guardian_person_id", guardianId)
                .containsEntry("relationship", "Madre")
                .containsEntry("is_primary", true);
    }

    @Test
    void register_minorWithANewGuardian_createsItWithoutLeavingTheForm() throws Exception {
        Map<String, Object> request = request(newPerson("Rodrigo", "Sosa Bianchi", "48312905", "2011-11-27"));
        request.put("guardian", Map.of("person", guardianPerson("31204660", "gabi@correo.com", "351 602-7734"),
                "relationship", "Madre"));

        int id = idOf(register(request).andExpect(status().isCreated()).andReturn());
        entityManager.flush();
        assertThat(jdbc.queryForMap("""
                SELECT p.first_name, p.email, p.phone, mg.is_primary FROM member_guardians mg
                JOIN people p ON p.id = mg.guardian_person_id WHERE mg.member_id = ?
                """, id))
                .containsEntry("first_name", "Gabriela")
                .containsEntry("email", "gabi@correo.com")
                .containsEntry("phone", "351 602-7734")
                .containsEntry("is_primary", true);
    }

    @Test
    void register_newGuardianWithoutPhoneOrEmail_isRejected() throws Exception {
        Map<String, Object> request = request(newPerson("Rodrigo", "Sosa Bianchi", "48312905", "2011-11-27"));
        request.put("guardian", Map.of("person", guardianPerson("31204660", " ", null), "relationship", "Madre"));

        expectValidationError(register(request), "guardian.person.email", "guardian.person.phone");
    }

    @Test
    void register_newGuardianWithARepeatedDocument_isRejected() throws Exception {
        int holderId = insertPerson("Gabriela", "Bianchi", "31204660", LocalDate.of(1985, 5, 9), null);
        Map<String, Object> request = request(newPerson("Rodrigo", "Sosa Bianchi", "48312905", "2011-11-27"));
        request.put("guardian", Map.of("person", guardianPerson("31204660", "gabi@correo.com", "351 602-7734"),
                "relationship", "Madre"));

        register(request)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder("guardian.person.documentNumber")))
                .andExpect(jsonPath("$.details.person.id").value(holderId));
    }

    // ---- Grupo familiar ------------------------------------------------------

    @Test
    void register_withANewFamilyGroup_createsItAndAssignsTheMember() throws Exception {
        Map<String, Object> request = request(newPerson("Rodrigo", "Sosa Bianchi", "30111222", "1990-01-01"));
        request.put("familyGroup", Map.of("name", " Familia Sosa Bianchi "));

        int id = idOf(register(request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.familyGroup.id").isNumber())
                .andExpect(jsonPath("$.familyGroup.name").value("Familia Sosa Bianchi"))
                .andReturn());
        entityManager.flush();
        assertThat(jdbc.queryForMap("""
                SELECT g.name, g.is_active FROM members m JOIN family_groups g ON g.id = m.family_group_id
                WHERE m.id = ?
                """, id))
                .containsEntry("name", "Familia Sosa Bianchi")
                .containsEntry("is_active", true);
    }

    @Test
    void register_withAnExistingFamilyGroup_assignsIt() throws Exception {
        int groupId = insertGroup("Sosa", true);
        Map<String, Object> request = request(newPerson("Julieta", "Sosa", "30111222", "1990-01-01"));
        request.put("familyGroup", Map.of("id", groupId));

        register(request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.familyGroup.id").value(groupId))
                .andExpect(jsonPath("$.familyGroup.name").value("Sosa"));
    }

    @Test
    void register_withAnInactiveOrUnknownFamilyGroup_isRejected() throws Exception {
        int inactiveId = insertGroup("Viejo", false);
        Map<String, Object> request = request(newPerson("Julieta", "Sosa", "30111222", "1990-01-01"));
        request.put("familyGroup", Map.of("id", inactiveId));
        expectValidationError(register(request), "familyGroup.id");

        request.put("familyGroup", Map.of("id", 999_999));
        expectValidationError(register(request), "familyGroup.id");
    }

    @Test
    void register_withAnEmptyNewGroupName_isRejected() throws Exception {
        Map<String, Object> request = request(newPerson("Julieta", "Sosa", "30111222", "1990-01-01"));
        request.put("familyGroup", Map.of("name", "  "));
        expectValidationError(register(request), "familyGroup.name");
    }

    // ---- Inscripción ---------------------------------------------------------

    @Test
    void enrollment_isChargedToTheMinorsPrimaryGuardian_inTheCurrentPeriod() throws Exception {
        int conceptId = configureEnrollment("Inscripción", true, incomeAccountId, "4500.00");
        int periodId = insertPeriod(TODAY.getYear(), TODAY.getMonthValue(), true);
        int guardianId = insertPerson("Gabriela", "Bianchi", "31204660", LocalDate.of(1985, 5, 9), null);
        Map<String, Object> request = request(newPerson("Rodrigo", "Sosa Bianchi", "48312905", "2011-11-27"));
        request.put("categoryId", enrollmentCategoryId);
        request.put("guardian", Map.of("personId", guardianId, "relationship", "Madre"));

        int id = idOf(register(request).andExpect(status().isCreated()).andReturn());
        entityManager.flush();
        List<Map<String, Object>> charges = jdbc.queryForList("""
                SELECT billing_period_id, billed_to_person_id, charge_type::text AS charge_type, concept_id,
                       description, amount, income_account_id, status::text AS status, due_date
                FROM charges WHERE member_id = ?
                """, id);
        assertThat(charges).hasSize(1);
        assertThat(charges.getFirst())
                .containsEntry("billing_period_id", periodId)
                .containsEntry("billed_to_person_id", guardianId)
                .containsEntry("charge_type", "OTHER")
                .containsEntry("concept_id", conceptId)
                .containsEntry("description", "Inscripción - Septiembre 2026")
                .containsEntry("amount", new java.math.BigDecimal("4500.00"))
                .containsEntry("income_account_id", incomeAccountId)
                .containsEntry("status", "PENDING")
                .containsEntry("due_date", null);
    }

    @Test
    void enrollment_ofAnAdult_isChargedToTheMember() throws Exception {
        configureEnrollment("Inscripción", true, incomeAccountId, "4500.00");
        insertPeriod(TODAY.getYear(), TODAY.getMonthValue(), true);
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("categoryId", enrollmentCategoryId);

        int id = idOf(register(request).andExpect(status().isCreated()).andReturn());
        entityManager.flush();
        assertThat(jdbc.queryForObject("""
                SELECT c.billed_to_person_id = m.person_id FROM charges c JOIN members m ON m.id = c.member_id
                WHERE c.member_id = ?
                """, Boolean.class, id)).isTrue();
    }

    @Test
    void enrollment_usesTheCurrentPriceNotAFutureOne() throws Exception {
        int conceptId = configureEnrollment("Inscripción", true, incomeAccountId, "4000.00");
        insertPrice(conceptId, "4500.00", TODAY);
        insertPrice(conceptId, "9999.00", TODAY.plusDays(1));
        insertPeriod(TODAY.getYear(), TODAY.getMonthValue(), true);
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("categoryId", enrollmentCategoryId);

        int id = idOf(register(request).andExpect(status().isCreated()).andReturn());
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT amount FROM charges WHERE member_id = ?", java.math.BigDecimal.class,
                id)).isEqualByComparingTo("4500");
    }

    @Test
    void enrollment_isNotChargedWhenTheCategoryDoesNotChargeIt_evenWithoutConfiguration() throws Exception {
        int id = idOf(register(request(newPerson("Ana", "Paz", "30000001", "1980-01-01")))
                .andExpect(status().isCreated()).andReturn());
        entityManager.flush();
        assertThat(count("SELECT COUNT(*) FROM charges WHERE member_id = ?", id)).isZero();
    }

    @Test
    void enrollment_withPriceZero_createsTheMemberWithoutCharge() throws Exception {
        configureEnrollment("Inscripción", true, incomeAccountId, "0.00");
        insertPeriod(TODAY.getYear(), TODAY.getMonthValue(), true);
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("categoryId", enrollmentCategoryId);

        int id = idOf(register(request).andExpect(status().isCreated()).andReturn());
        entityManager.flush();
        assertThat(count("SELECT COUNT(*) FROM charges WHERE member_id = ?", id)).isZero();
    }

    @Test
    void enrollment_withoutPeriodOrWithAGeneratedPeriod_isRejected() throws Exception {
        configureEnrollment("Inscripción", true, incomeAccountId, "4500.00");
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("categoryId", enrollmentCategoryId);

        expectNoOpenPeriod(register(request));
        insertPeriod(TODAY.getYear(), TODAY.getMonthValue(), false);
        expectNoOpenPeriod(register(request));
        entityManager.flush();
        assertThat(count("SELECT COUNT(*) FROM people WHERE document_number = '30000001'")).isZero();
    }

    @Test
    void enrollment_notConfigured_isRejectedWithTheReason() throws Exception {
        insertPeriod(TODAY.getYear(), TODAY.getMonthValue(), true);
        Map<String, Object> request = request(newPerson("Ana", "Paz", "30000001", "1980-01-01"));
        request.put("categoryId", enrollmentCategoryId);

        expectEnrollmentNotConfigured(register(request), "NOT_SET");

        int conceptId = configureEnrollment("Inscripción", false, incomeAccountId, "4500.00");
        expectEnrollmentNotConfigured(register(request), "INACTIVE");

        jdbc.update("UPDATE billable_concepts SET is_active = true, income_account_id = NULL WHERE id = ?", conceptId);
        expectEnrollmentNotConfigured(register(request), "NO_ACCOUNT");

        int noPriceId = configureEnrollment("Inscripción sin precio", true, incomeAccountId, null);
        insertPrice(noPriceId, "4500.00", TODAY.plusDays(1));
        expectEnrollmentNotConfigured(register(request), "NO_PRICE");
    }

    @Test
    void enrollmentFee_returnsTheCurrentPrice_orTheSameErrorAsTheRegistration() throws Exception {
        mvc.perform(get(URL + "/enrollment-fee").session(staff.session()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ENROLLMENT_NOT_CONFIGURED"))
                .andExpect(jsonPath("$.details.reason").value("NOT_SET"));

        configureEnrollment("Inscripción", true, incomeAccountId, "4500.00");
        mvc.perform(get(URL + "/enrollment-fee").session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(4500.0));
    }

    // ---- Permisos ------------------------------------------------------------

    @Test
    void onlyStaffAndAdministrators_canUseTheMemberEndpoints() throws Exception {
        Login accountant = login("contador@test.com", "ACCOUNTANT");
        String body = toJson(request(newPerson("Ana", "Paz", "30000001", "1980-01-01")));
        expectForbidden(mvc.perform(mutation(post(URL), accountant).content(body)));
        expectForbidden(mvc.perform(get(URL + "/next-number").session(accountant.session())));
        expectForbidden(mvc.perform(get(URL + "/enrollment-fee").session(accountant.session())));
        expectForbidden(mvc.perform(get("/api/family-groups?search=sosa").session(accountant.session())));
        entityManager.flush();
        assertThat(count("SELECT COUNT(*) FROM people WHERE document_number = '30000001'")).isZero();
    }

    @Test
    void withoutSession_everyEndpointIsUnauthenticated() throws Exception {
        Cookie xsrf = staff.xsrf();
        expectUnauthenticated(mvc.perform(withXsrf(post(URL), xsrf).content("{}")));
        expectUnauthenticated(mvc.perform(get(URL + "/next-number")));
        expectUnauthenticated(mvc.perform(get(URL + "/enrollment-fee")));
        expectUnauthenticated(mvc.perform(get("/api/family-groups?search=sosa")));
        expectUnauthenticated(mvc.perform(get("/api/people/search?q=sosa")));
    }

    // ---- Ayudas --------------------------------------------------------------

    private Map<String, Object> request(Map<String, Object> person) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("personId", null);
        request.put("person", person);
        request.put("categoryId", adultCategoryId);
        request.put("joinedOn", TODAY.toString());
        request.put("memberNumber", 5000 + (++people));
        request.put("guardian", null);
        request.put("familyGroup", null);
        return request;
    }

    private static Map<String, Object> newPerson(String firstName, String lastName, String document,
                                                 String birthDate) {
        Map<String, Object> person = new LinkedHashMap<>();
        person.put("firstName", firstName);
        person.put("lastName", lastName);
        person.put("documentType", "DNI");
        person.put("documentNumber", document);
        person.put("birthDate", birthDate);
        person.put("email", null);
        person.put("phone", null);
        person.put("address", null);
        return person;
    }

    private static Map<String, Object> guardianPerson(String document, String email, String phone) {
        Map<String, Object> person = new LinkedHashMap<>();
        person.put("firstName", "Gabriela");
        person.put("lastName", "Bianchi");
        person.put("documentType", "DNI");
        person.put("documentNumber", document);
        person.put("birthDate", "1985-05-09");
        person.put("email", email);
        person.put("phone", phone);
        return person;
    }

    private ResultActions register(Map<String, Object> request) throws Exception {
        return mvc.perform(mutation(post(URL), staff).content(toJson(request)));
    }

    private String toJson(Object value) {
        return json.writeValueAsString(value);
    }

    private Login login(String email, String role) throws Exception {
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?) RETURNING id", Integer.class, role);
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, personId, email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

        Cookie anonymousXsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .cookie(anonymousXsrf)
                        .header("X-XSRF-TOKEN", anonymousXsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn();
        Cookie xsrf = Arrays.stream(result.getResponse().getCookies())
                .filter(c -> c.getName().equals("XSRF-TOKEN") && !c.getValue().isEmpty())
                .reduce((first, second) -> second)
                .orElseThrow();
        return new Login((MockHttpSession) result.getRequest().getSession(false), xsrf);
    }

    private MockHttpServletRequestBuilder withXsrf(MockHttpServletRequestBuilder request, Cookie xsrf) {
        return request.cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON);
    }

    private MockHttpServletRequestBuilder mutation(MockHttpServletRequestBuilder request, Login login) {
        return withXsrf(request, login.xsrf()).session(login.session());
    }

    private void expectUnauthenticated(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private void expectForbidden(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private void expectValidationError(ResultActions result, String... fields) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder((Object[]) fields)));
    }

    private void expectNoOpenPeriod(ResultActions result) throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_OPEN_PERIOD"))
                .andExpect(jsonPath("$.details.year").value(TODAY.getYear()))
                .andExpect(jsonPath("$.details.month").value(TODAY.getMonthValue()));
    }

    private void expectEnrollmentNotConfigured(ResultActions result, String reason) throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ENROLLMENT_NOT_CONFIGURED"))
                .andExpect(jsonPath("$.details.reason").value(reason));
    }

    private int idOf(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString()).get("id").asInt();
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int insertAccount(Integer parentId, String numberCode, String name, boolean postable) {
        return jdbc.queryForObject("""
                INSERT INTO accounts (parent_id, number_code, name, account_type, is_postable)
                VALUES (?, ?, ?, 'INCOME', ?) RETURNING id
                """, Integer.class, parentId, numberCode, name, postable);
    }

    private int insertCategory(String name, boolean chargesEnrollment, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO member_categories (name, charges_enrollment, is_active) VALUES (?, ?, ?) RETURNING id
                """, Integer.class, name + " prueba", chargesEnrollment, active);
    }

    private int insertPerson(String firstName, String lastName, String document, LocalDate birthDate, String email) {
        return jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_number, birth_date, email)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, Integer.class, firstName, lastName, document,
                birthDate == null ? null : Date.valueOf(birthDate), email);
    }

    private int insertMember(int personId, int number, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, ?, ?, ?::member_status, DATE '2020-01-10', ?) RETURNING id
                """, Integer.class, personId, number, adultCategoryId, active ? "ACTIVE" : "INACTIVE",
                active ? null : Date.valueOf("2024-06-30"));
    }

    private int insertGroup(String name, boolean active) {
        return jdbc.queryForObject("INSERT INTO family_groups (name, is_active) VALUES (?, ?) RETURNING id",
                Integer.class, name, active);
    }

    private int insertPeriod(int year, int month, boolean open) {
        return jdbc.queryForObject("""
                INSERT INTO billing_periods (year, month, due_date, status, generated_at)
                VALUES (?, ?, ?, ?::billing_period_status, ?) RETURNING id
                """, Integer.class, year, month, Date.valueOf(LocalDate.of(year, month, 10)),
                open ? "OPEN" : "GENERATED", open ? null : java.sql.Timestamp.valueOf("2026-09-01 10:00:00"));
    }

    /** Crea un concepto esporádico, le carga un precio vigente desde hace un mes y lo configura como inscripción. */
    private int configureEnrollment(String name, boolean active, Integer accountId, String amount) {
        Integer id = jdbc.queryForObject("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id, is_active)
                VALUES (?, ?, 'OTHER', ?, ?) RETURNING id
                """, Integer.class, "INS-" + (++people), name, accountId, active);
        if (amount != null) {
            insertPrice(id, amount, TODAY.minusMonths(1));
        }
        jdbc.update("UPDATE club_settings SET enrollment_concept_id = ? WHERE id = 1", id);
        return id;
    }

    private void insertPrice(int conceptId, String amount, LocalDate validFrom) {
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, ?::numeric, ?)",
                conceptId, amount, Date.valueOf(validFrom));
    }
}
