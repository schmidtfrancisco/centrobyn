package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-29: inscribir un socio a un grupo. Corre contra la base de tests con el
 * reloj fijo en el 09/10/2026 a las 23:30 de Argentina, cuando en UTC ya es
 * 10/10. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(EnrollmentCreationIntegrationTests.FixedClock.class)
class EnrollmentCreationIntegrationTests {

    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 10, 9, 23, 30, 0, 0, ClockConfig.CLUB_ZONE);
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
    private static final String URL = "/api/enrollments";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    EntityManager entityManager;

    private int categoryId;
    private int disciplineId;
    private int groupId;
    private int memberId;
    /** El general del grupo, con precio. */
    private int generalId;
    private MockHttpSession session;

    @BeforeEach
    void setUp() throws Exception {
        categoryId = insertCategory("Cadete US-29");
        disciplineId = jdbc.queryForObject(
                "INSERT INTO disciplines (name, icon) VALUES ('Vóley US-29', 'tabler:swimming') RETURNING id",
                Integer.class);
        groupId = insertGroup("Sub-14");
        generalId = insertConcept(groupId, null, null, true);
        insertPrice(generalId, 8500, LocalDate.of(2026, 1, 1));
        memberId = insertMember(990118, LocalDate.of(2012, 5, 10));
        session = login("STAFF");
    }

    // ---- Alta --------------------------------------------------------------

    @Test
    void enrolls_andReturnsTheActiveEnrollment() throws Exception {
        ResultActions result = enroll(memberId, groupId, "2026-09-14", null);

        long id = lastEnrollmentId();
        result.andExpect(status().isCreated())
                .andExpect(header().string("Location", URL + "/" + id))
                .andExpect(content().json("""
                        {"id": %d, "enrolledOn": "2026-09-14", "endedOn": null, "isActive": true,
                         "member": {"id": %d, "memberNumber": 990118, "firstName": "Juana", "lastName": "Peralta"},
                         "group": {"id": %d, "name": "Sub-14", "discipline": {"id": %d, "name": "Vóley US-29"}},
                         "concept": null, "warnings": []}
                        """.formatted(id, memberId, groupId, disciplineId), JsonCompareMode.STRICT));
        assertThat(jdbc.queryForMap("SELECT * FROM enrollments WHERE id = ?", id))
                .containsEntry("member_id", memberId)
                .containsEntry("discipline_group_id", groupId)
                .containsEntry("concept_id", null)
                .containsEntry("enrolled_on", Date.valueOf("2026-09-14"))
                .containsEntry("ended_on", null);
    }

    @Test
    void aMemberCanBeInSeveralGroups() throws Exception {
        enroll(memberId, groupId, TODAY, null).andExpect(status().isCreated());
        enroll(memberId, insertGroup("Mayores"), TODAY, null).andExpect(status().isCreated());
    }

    // ---- Fechas ------------------------------------------------------------

    /** En UTC ya es 10/10, pero en el club todavía no. */
    @Test
    void aFutureDate_isRejected() throws Exception {
        expectProblem(enroll(memberId, groupId, TODAY.plusDays(1), null), 400, "FUTURE_ENROLLMENT_DATE")
                .andExpect(jsonPath("$.details").doesNotExist());
        assertNothingSaved();
        enroll(memberId, groupId, TODAY, null).andExpect(status().isCreated());
    }

    @Test
    void beforeTheMemberJoined_isRejected_andTellsSinceWhen() throws Exception {
        expectProblem(enroll(memberId, groupId, "2019-12-31", null), 409, "BEFORE_MEMBER_JOINED")
                .andExpect(jsonPath("$.details.joinedOn").value("2020-01-01"));
        assertNothingSaved();
        enroll(memberId, groupId, "2020-01-01", null).andExpect(status().isCreated());
    }

    // ---- Inscripciones previas ---------------------------------------------

    @Test
    void alreadyEnrolled_isRejected_andTellsSinceWhen() throws Exception {
        insertEnrollment(memberId, LocalDate.of(2026, 3, 14), null);

        expectProblem(enroll(memberId, groupId, TODAY, null), 409, "ALREADY_ENROLLED")
                .andExpect(jsonPath("$.details.length()").value(2))
                .andExpect(jsonPath("$.details.enrolledOn").value("2026-03-14"))
                .andExpect(jsonPath("$.details.endedOn").value(nullValue()));
    }

    @Test
    void withAScheduledEnd_isStillAlreadyEnrolled() throws Exception {
        insertEnrollment(memberId, LocalDate.of(2026, 3, 14), TODAY.plusDays(1));

        expectProblem(enroll(memberId, groupId, TODAY, null), 409, "ALREADY_ENROLLED")
                .andExpect(jsonPath("$.details.enrolledOn").value("2026-03-14"))
                .andExpect(jsonPath("$.details.endedOn").value("2026-10-10"));
    }

    @Test
    void comingBackAfterLeaving_createsANewOne_withoutTouchingTheOld() throws Exception {
        long old = insertEnrollment(memberId, LocalDate.of(2025, 3, 1), LocalDate.of(2025, 11, 30));
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM enrollments WHERE id = ?", old);

        enroll(memberId, groupId, "2025-12-01", null).andExpect(status().isCreated());

        assertThat(jdbc.queryForMap("SELECT * FROM enrollments WHERE id = ?", old)).isEqualTo(before);
        assertThat(countEnrollments()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2025-11-30", "2025-06-01", "2024-01-01"})
    void onOrBeforeTheEndOfAClosedOne_isRejected_andTellsThePeriod(String enrolledOn) throws Exception {
        insertEnrollment(memberId, LocalDate.of(2025, 3, 1), LocalDate.of(2025, 11, 30));

        expectProblem(enroll(memberId, groupId, enrolledOn, null), 409, "ENROLLMENT_OVERLAP")
                .andExpect(jsonPath("$.details.enrolledOn").value("2025-03-01"))
                .andExpect(jsonPath("$.details.endedOn").value("2025-11-30"));
    }

    /** La que termina hoy ya está cerrada: recién se puede volver desde mañana. */
    @Test
    void closedToday_overlapsToday() throws Exception {
        insertEnrollment(memberId, LocalDate.of(2026, 3, 1), TODAY);

        expectProblem(enroll(memberId, groupId, TODAY, null), 409, "ENROLLMENT_OVERLAP");
    }

    @Test
    void overlappingSeveral_tellsTheLastOne() throws Exception {
        insertEnrollment(memberId, LocalDate.of(2023, 3, 1), LocalDate.of(2023, 11, 30));
        insertEnrollment(memberId, LocalDate.of(2025, 3, 1), LocalDate.of(2025, 11, 30));

        expectProblem(enroll(memberId, groupId, "2023-06-01", null), 409, "ENROLLMENT_OVERLAP")
                .andExpect(jsonPath("$.details.endedOn").value("2025-11-30"));
    }

    // ---- Socio y grupo -----------------------------------------------------

    @Test
    void anInactiveMember_isRejected() throws Exception {
        deactivateMember();
        expectProblem(enroll(memberId, groupId, TODAY, null), 409, "MEMBER_INACTIVE");
        assertNothingSaved();
    }

    @Test
    void anInactiveGroupOrDiscipline_isRejected_withTheReason() throws Exception {
        setDisciplineActive(false);
        expectProblem(enroll(memberId, groupId, TODAY, null), 409, "GROUP_INACTIVE")
                .andExpect(jsonPath("$.details.reason").value("DISCIPLINE"));
        setGroupActive(false);
        expectProblem(enroll(memberId, groupId, TODAY, null), 409, "GROUP_INACTIVE")
                .andExpect(jsonPath("$.details.reason").value("GROUP"));
        assertNothingSaved();
    }

    @Test
    void unknownMemberOrGroup_isNotFound() throws Exception {
        expectProblem(enroll(Integer.MAX_VALUE, groupId, TODAY, null), 404, "MEMBER_NOT_FOUND");
        expectProblem(enroll(memberId, Integer.MAX_VALUE, TODAY, null), 404, "GROUP_NOT_FOUND");
    }

    // ---- Datos -------------------------------------------------------------

    @Test
    void missingData_isAValidationError() throws Exception {
        expectProblem(send("{}"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("memberId", "disciplineGroupId", "enrolledOn")));
    }

    @Test
    void aMalformedDate_isAValidationError() throws Exception {
        expectProblem(enroll(memberId, groupId, "2026-02-31", null), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("enrolledOn")));
    }

    /** Existencia, socio inactivo, grupo inactivo, concepto, fecha futura, ingreso y ya inscripto. */
    @Test
    void theFirstErrorInTheAgreedOrder_isTheOneReported() throws Exception {
        int rate = insertConcept(groupId, "Medio mes", null, false);
        deactivateConcept(rate);
        insertEnrollment(memberId, LocalDate.of(2022, 1, 1), LocalDate.of(2023, 1, 1));
        insertEnrollment(memberId, LocalDate.of(2026, 1, 1), null);
        setGroupActive(false);
        deactivateMember();
        LocalDate tomorrow = TODAY.plusDays(1);

        expectProblem(enroll(memberId, Integer.MAX_VALUE, tomorrow, rate), 404, "GROUP_NOT_FOUND");
        expectProblem(enroll(memberId, groupId, tomorrow, rate), 409, "MEMBER_INACTIVE");
        jdbc.update("UPDATE members SET status = 'ACTIVE', left_on = NULL WHERE id = ?", memberId);
        expectProblem(enroll(memberId, groupId, tomorrow, rate), 409, "GROUP_INACTIVE");
        setGroupActive(true);
        expectProblem(enroll(memberId, groupId, tomorrow, rate), 409, "CONCEPT_INACTIVE");
        expectProblem(enroll(memberId, groupId, tomorrow, null), 400, "FUTURE_ENROLLMENT_DATE");
        expectProblem(enroll(memberId, groupId, "2019-01-01", null), 409, "BEFORE_MEMBER_JOINED");
        expectProblem(enroll(memberId, groupId, "2022-06-01", null), 409, "ALREADY_ENROLLED");
    }

    // ---- Tarifa fija -------------------------------------------------------

    @Test
    void withAFixedRate_itIsSaved() throws Exception {
        int half = insertConcept(groupId, "Medio mes", null, false);
        insertPrice(half, 4250, LocalDate.of(2026, 1, 1));

        enroll(memberId, groupId, TODAY, half)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.concept.id").value(half))
                .andExpect(jsonPath("$.concept.name").value("Medio mes"))
                .andExpect(jsonPath("$.warnings", empty()));
        assertThat(jdbc.queryForObject("SELECT concept_id FROM enrollments WHERE id = ?", Integer.class,
                lastEnrollmentId())).isEqualTo(half);
    }

    @Test
    void aRateThatIsNotOfTheGroup_isAValidationError() throws Exception {
        int ofOtherGroup = insertConcept(insertGroup("Mayores"), null, null, true);
        int membership = jdbc.queryForObject("""
                INSERT INTO billable_concepts (charge_type, member_category_id, is_default)
                VALUES ('MEMBERSHIP', ?, true) RETURNING id
                """, Integer.class, categoryId);
        for (int conceptId : new int[] {ofOtherGroup, membership, Integer.MAX_VALUE}) {
            expectProblem(enroll(memberId, groupId, TODAY, conceptId), 400, "VALIDATION_ERROR")
                    .andExpect(jsonPath("$.details.fields", contains("conceptId")));
        }
        assertNothingSaved();
    }

    @Test
    void anInactiveRate_isRejected() throws Exception {
        int half = insertConcept(groupId, "Medio mes", null, false);
        deactivateConcept(half);
        expectProblem(enroll(memberId, groupId, TODAY, half), 409, "CONCEPT_INACTIVE");
        assertNothingSaved();
    }

    // ---- Avisos ------------------------------------------------------------

    @Test
    void overCapacity_isAccepted_withAWarning() throws Exception {
        jdbc.update("UPDATE discipline_groups SET capacity = 2 WHERE id = ?", groupId);
        // Una cerrada hoy no ocupa lugar; una con baja programada, sí.
        insertEnrollment(insertMember(990001, null), LocalDate.of(2026, 1, 1), TODAY);
        insertEnrollment(insertMember(990002, null), LocalDate.of(2026, 1, 1), TODAY.plusDays(1));

        enroll(memberId, groupId, TODAY, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.warnings", empty()));
        enroll(insertMember(990003, null), groupId, TODAY, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.warnings", hasSize(1)))
                .andExpect(jsonPath("$.warnings[0].code").value("CAPACITY_EXCEEDED"))
                .andExpect(jsonPath("$.warnings[0].details.capacity").value(2))
                .andExpect(jsonPath("$.warnings[0].details.activeEnrollments").value(3));
    }

    /** Nació el 10/05/2012: cumple 14 el 10/05/2026. Cuenta la edad a la fecha de inscripción. */
    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "12, 13, 2026-05-09, -",
            "12, 13, 2026-05-10, 14",
            "14,  -, 2026-05-09, 13",
            "14,  -, 2026-05-10, -",
            " -, 13, 2026-05-10, 14",
            " -,  -, 2026-05-10, -",
    })
    void outsideTheAgeRange_isAccepted_withAWarning(Integer min, Integer max, String enrolledOn, Integer age)
            throws Exception {
        jdbc.update("UPDATE discipline_groups SET min_age = ?, max_age = ? WHERE id = ?", min, max, groupId);

        ResultActions result = enroll(memberId, groupId, enrolledOn, null).andExpect(status().isCreated());
        if (age == null) {
            result.andExpect(jsonPath("$.warnings", empty()));
        } else {
            result.andExpect(jsonPath("$.warnings", hasSize(1)))
                    .andExpect(jsonPath("$.warnings[0].code").value("AGE_OUT_OF_RANGE"))
                    .andExpect(jsonPath("$.warnings[0].details.age").value(age))
                    .andExpect(jsonPath("$.warnings[0].details.minAge").value(is(min)))
                    .andExpect(jsonPath("$.warnings[0].details.maxAge").value(is(max)));
        }
    }

    @Test
    void withoutBirthDate_theAgeIsNotChecked() throws Exception {
        jdbc.update("UPDATE discipline_groups SET min_age = 12, max_age = 14 WHERE id = ?", groupId);
        enroll(insertMember(990001, null), groupId, TODAY, null).andExpect(jsonPath("$.warnings", empty()));
    }

    @Test
    void theChosenRateWithoutPrice_isAccepted_withAWarning() throws Exception {
        int half = insertConcept(groupId, "Medio mes", null, false);
        insertPrice(half, 4250, TODAY.plusDays(1));

        enroll(memberId, groupId, TODAY, half)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.warnings", hasSize(1)))
                .andExpect(jsonPath("$.warnings[0].code").value("NO_CURRENT_PRICE"))
                .andExpect(jsonPath("$.warnings[0].details.concept.id").value(half));
    }

    /** La de su categoría le gana al por defecto, aunque solo el por defecto tenga precio. */
    @Test
    void theApplicableRateWithoutPrice_isAccepted_withAWarning() throws Exception {
        int cadets = insertConcept(groupId, "Cadete", categoryId, false);

        enroll(memberId, groupId, TODAY, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.concept").value(nullValue()))
                .andExpect(jsonPath("$.warnings[0].code").value("NO_CURRENT_PRICE"))
                .andExpect(jsonPath("$.warnings[0].details.concept.id").value(cadets));
    }

    @Test
    void aGroupWithoutAnyRateForTheMember_isAccepted_withAWarning() throws Exception {
        int bare = insertGroup("Sin tarifas");
        insertConcept(bare, "Otra categoría", insertCategory("Pleno US-29"), false);

        enroll(memberId, bare, TODAY, null)
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                        {"warnings": [{"code": "NO_CURRENT_PRICE", "details": {"concept": null}}]}
                        """));
    }

    @Test
    void aFreeRate_hasAPrice() throws Exception {
        insertPrice(generalId, 0, TODAY);
        enroll(memberId, groupId, TODAY, null).andExpect(jsonPath("$.warnings", empty()));
    }

    // ---- La tarifa que corresponde -----------------------------------------

    @Test
    void theConceptOfTheMembersCategory_isTheApplicableOne() throws Exception {
        int cadets = insertConcept(groupId, "Cadete", categoryId, false);
        insertConcept(groupId, "Pleno", insertCategory("Pleno US-29"), false);

        concepts("&memberId=" + memberId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[?(@.isApplicable == true)].id", contains(cadets)))
                .andExpect(jsonPath("$[?(@.isApplicable == false)]", hasSize(2)));
    }

    @Test
    void withoutOneForTheCategory_theDefaultIsTheApplicableOne() throws Exception {
        deactivateConcept(insertConcept(groupId, "Cadete", categoryId, false));

        concepts("&memberId=" + memberId)
                .andExpect(jsonPath("$[?(@.isApplicable == true)].id", contains(generalId)));
    }

    @Test
    void withoutMember_isApplicableIsNotSent() throws Exception {
        concepts("").andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].isApplicable").doesNotHaveJsonPath());
    }

    @Test
    void withoutGroup_noConceptIsApplicable() throws Exception {
        mvc.perform(get("/api/billable-concepts?memberId=" + memberId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].isApplicable", everyItem(is(false))));
    }

    @Test
    void conceptsOfAnUnknownMember_isNotFound() throws Exception {
        expectProblem(concepts("&memberId=" + Integer.MAX_VALUE), 404, "MEMBER_NOT_FOUND");
    }

    // ---- Permisos ----------------------------------------------------------

    @Test
    void theAdministratorCanEnroll() throws Exception {
        session = login("ADMIN");
        enroll(memberId, groupId, TODAY, null).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void otherRoles_areForbidden(String role) throws Exception {
        session = login(role);
        expectProblem(enroll(memberId, groupId, TODAY, null), 403, "FORBIDDEN");
        assertNothingSaved();
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        session = new MockHttpSession();
        expectProblem(enroll(memberId, groupId, TODAY, null), 401, "UNAUTHENTICATED");
    }

    // ---- Ayudas ------------------------------------------------------------

    private ResultActions enroll(int member, int group, Object enrolledOn, Integer conceptId) throws Exception {
        return send("""
                {"memberId": %d, "disciplineGroupId": %d, "enrolledOn": "%s", "conceptId": %s}
                """.formatted(member, group, enrolledOn, conceptId));
    }

    private ResultActions send(String body) throws Exception {
        // Como en la aplicación, cada pedido lee de la base: no ve entidades que cargó el anterior.
        entityManager.clear();
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return mvc.perform(post(URL).session(session).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions concepts(String query) throws Exception {
        return mvc.perform(get("/api/billable-concepts?type=ACTIVITY&disciplineGroupId=" + groupId + query)
                .session(session));
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private void assertNothingSaved() {
        assertThat(countEnrollments()).isZero();
    }

    private int countEnrollments() {
        return jdbc.queryForObject("SELECT count(*) FROM enrollments WHERE member_id = ?", Integer.class, memberId);
    }

    private long lastEnrollmentId() {
        return jdbc.queryForObject("SELECT max(id) FROM enrollments WHERE member_id = ?", Long.class, memberId);
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us29." + role.toLowerCase() + "@test.com";
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?) RETURNING id", Integer.class, role);
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, personId, email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return (MockHttpSession) mvc.perform(post("/api/auth/login")
                        .cookie(xsrf)
                        .header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn().getRequest().getSession(false);
    }

    private int insertCategory(String name) {
        return jdbc.queryForObject("INSERT INTO member_categories (name) VALUES (?) RETURNING id", Integer.class,
                name);
    }

    private int insertMember(int number, LocalDate birthDate) {
        int personId = jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, birth_date) VALUES ('Juana', 'Peralta', ?) RETURNING id
                """, Integer.class, birthDate == null ? null : Date.valueOf(birthDate));
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, personId, number, categoryId);
    }

    private void deactivateMember() {
        jdbc.update("UPDATE members SET status = 'INACTIVE', left_on = DATE '2026-06-01' WHERE id = ?", memberId);
    }

    private void setGroupActive(boolean active) {
        jdbc.update("UPDATE discipline_groups SET is_active = ? WHERE id = ?", active, groupId);
    }

    private void setDisciplineActive(boolean active) {
        jdbc.update("UPDATE disciplines SET is_active = ? WHERE id = ?", active, disciplineId);
    }

    private void deactivateConcept(int conceptId) {
        jdbc.update("UPDATE billable_concepts SET is_active = false WHERE id = ?", conceptId);
    }

    private int insertGroup(String name) {
        return jdbc.queryForObject("""
                INSERT INTO discipline_groups (discipline_id, name) VALUES (?, ?) RETURNING id
                """, Integer.class, disciplineId, name);
    }

    private int insertConcept(int group, String name, Integer category, boolean isDefault) {
        return jdbc.queryForObject("""
                INSERT INTO billable_concepts (charge_type, discipline_group_id, name, member_category_id, is_default)
                VALUES ('ACTIVITY', ?, ?, ?, ?) RETURNING id
                """, Integer.class, group, name, category, isDefault);
    }

    private void insertPrice(int conceptId, int amount, LocalDate validFrom) {
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, ?, ?)", conceptId,
                amount, Date.valueOf(validFrom));
    }

    private long insertEnrollment(int member, LocalDate enrolledOn, LocalDate endedOn) {
        return jdbc.queryForObject("""
                INSERT INTO enrollments (member_id, discipline_group_id, enrolled_on, ended_on)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, member, groupId, Date.valueOf(enrolledOn),
                endedOn == null ? null : Date.valueOf(endedOn));
    }
}
