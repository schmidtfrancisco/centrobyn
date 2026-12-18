package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-30: dar de baja una inscripción. Corre contra la base de tests con el
 * reloj fijo en el 09/10/2026 a las 23:30 de Argentina, cuando en UTC ya es
 * 10/10. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(EnrollmentEndIntegrationTests.FixedClock.class)
class EnrollmentEndIntegrationTests {

    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 10, 9, 23, 30, 0, 0, ClockConfig.CLUB_ZONE);
    static final LocalDate TODAY = NOW.toLocalDate();
    static final LocalDate ENROLLED_ON = LocalDate.of(2026, 3, 14);

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW.toInstant(), ClockConfig.CLUB_ZONE);
        }
    }

    private static final String PASSWORD = "Prueba2026";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private int disciplineId;
    private int groupId;
    private int personId;
    private int memberId;
    private long enrollmentId;
    private MockHttpSession session;

    @BeforeEach
    void setUp() throws Exception {
        int categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Cadete US-30') RETURNING id", Integer.class);
        disciplineId = jdbc.queryForObject(
                "INSERT INTO disciplines (name, icon) VALUES ('Vóley US-30', 'tabler:swimming') RETURNING id",
                Integer.class);
        groupId = insertGroup("Sub-14");
        personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Juana', 'Peralta') RETURNING id", Integer.class);
        memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 990130, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, personId, categoryId);
        enrollmentId = insertEnrollment(groupId, ENROLLED_ON, null);
        session = login("STAFF");
    }

    // ---- Baja --------------------------------------------------------------

    /** Solo cambia la fecha de cierre: la fila y su inicio se conservan. */
    @Test
    void endingToday_closesIt_andKeepsTheRow() throws Exception {
        Map<String, Object> expected = row(enrollmentId);
        expected.put("ended_on", Date.valueOf(TODAY));

        end(enrollmentId, TODAY)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"id": %d, "enrolledOn": "2026-03-14", "endedOn": "2026-10-09", "isActive": false,
                         "member": {"id": %d, "memberNumber": 990130, "firstName": "Juana", "lastName": "Peralta"},
                         "group": {"id": %d, "name": "Sub-14", "discipline": {"id": %d, "name": "Vóley US-30"}}}
                        """.formatted(enrollmentId, memberId, groupId, disciplineId), JsonCompareMode.STRICT));

        assertThat(row(enrollmentId)).isEqualTo(expected);
        mvc.perform(get("/api/discipline-groups/" + groupId + "/enrollments").session(session))
                .andExpect(jsonPath("$", empty()));
        mvc.perform(get("/api/discipline-groups/" + groupId).session(session))
                .andExpect(jsonPath("$.activeEnrollments").value(0));
    }

    /** En UTC ya es 10/10, pero en el club la baja de mañana todavía está programada. */
    @Test
    void aFutureDate_leavesItActiveUntilThen() throws Exception {
        end(enrollmentId, TODAY.plusDays(1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endedOn").value("2026-10-10"))
                .andExpect(jsonPath("$.isActive").value(true));

        mvc.perform(get("/api/members/" + memberId + "/enrollments").session(session))
                .andExpect(jsonPath("$[0].endedOn").value("2026-10-10"))
                .andExpect(jsonPath("$[0].isActive").value(true));
    }

    @Test
    void enrolledToday_canEndToday() throws Exception {
        long today = insertEnrollment(insertGroup("Mayores"), TODAY, null);
        end(today, TODAY).andExpect(status().isOk()).andExpect(jsonPath("$.isActive").value(false));
    }

    @Test
    void aPastDate_fromTheEnrollmentOn_isAccepted() throws Exception {
        end(enrollmentId, ENROLLED_ON).andExpect(status().isOk()).andExpect(jsonPath("$.isActive").value(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-31", "2026-10-10", "2026-10-09", "2026-05-01"})
    void aScheduledEnd_isReplaced(String endedOn) throws Exception {
        long scheduled = insertEnrollment(insertGroup("Mayores"), ENROLLED_ON, TODAY.plusDays(20));
        end(scheduled, endedOn).andExpect(status().isOk()).andExpect(jsonPath("$.endedOn").value(endedOn));
        assertThat(row(scheduled)).containsEntry("ended_on", Date.valueOf(endedOn));
    }

    // ---- Lo que no cambia --------------------------------------------------

    @Test
    void chargesOtherEnrollmentsAndTheMember_stayTheSame() throws Exception {
        long other = insertEnrollment(insertGroup("Mayores"), ENROLLED_ON, null);
        long chargeId = insertPendingCharge();
        Map<String, Object> otherBefore = row(other);
        Map<String, Object> chargeBefore = jdbc.queryForMap("SELECT * FROM charges WHERE id = ?", chargeId);
        Map<String, Object> memberBefore = jdbc.queryForMap("SELECT * FROM members WHERE id = ?", memberId);

        end(enrollmentId, TODAY).andExpect(status().isOk());

        assertThat(row(other)).isEqualTo(otherBefore);
        assertThat(jdbc.queryForMap("SELECT * FROM charges WHERE id = ?", chargeId)).isEqualTo(chargeBefore);
        assertThat(jdbc.queryForMap("SELECT * FROM members WHERE id = ?", memberId)).isEqualTo(memberBefore);
        mvc.perform(get("/api/members/" + memberId + "/charges/pending").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$..id").value(hasItem((int) chargeId)));
    }

    // ---- Rechazos ----------------------------------------------------------

    @Test
    void beforeTheEnrollment_isRejected_andTellsSinceWhen() throws Exception {
        expectProblem(end(enrollmentId, ENROLLED_ON.minusDays(1)), 400, "END_BEFORE_ENROLLMENT")
                .andExpect(jsonPath("$.details.enrolledOn").value("2026-03-14"));
        assertThat(row(enrollmentId)).containsEntry("ended_on", null);
    }

    /** La que termina hoy ya está cerrada. */
    @ParameterizedTest
    @ValueSource(strings = {"2026-10-09", "2026-05-01"})
    void alreadyEnded_isRejected_andTellsWhen(String endedOn) throws Exception {
        long closed = insertEnrollment(insertGroup("Mayores"), ENROLLED_ON, LocalDate.parse(endedOn));
        expectProblem(end(closed, TODAY.plusDays(5)), 409, "ENROLLMENT_ALREADY_ENDED")
                .andExpect(jsonPath("$.details.endedOn").value(endedOn));
        assertThat(row(closed)).containsEntry("ended_on", Date.valueOf(endedOn));
    }

    @Test
    void unknownEnrollment_isNotFound() throws Exception {
        expectProblem(end(Long.MAX_VALUE, TODAY), 404, "ENROLLMENT_NOT_FOUND")
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"endedOn\": null}", "{\"endedOn\": \"\"}", "{\"endedOn\": \"2026-02-31\"}",
            "{\"endedOn\": \"09/10/2026\"}"})
    void aMissingOrMalformedDate_isAValidationError(String body) throws Exception {
        expectProblem(send(enrollmentId, body), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("endedOn")));
    }

    @Test
    void theFirstErrorInTheAgreedOrder_isTheOneReported() throws Exception {
        long closed = insertEnrollment(insertGroup("Mayores"), ENROLLED_ON, TODAY);
        expectProblem(send(Long.MAX_VALUE, "{}"), 400, "VALIDATION_ERROR");
        expectProblem(end(closed, ENROLLED_ON.minusDays(1)), 400, "END_BEFORE_ENROLLMENT");
    }

    // ---- Permisos ----------------------------------------------------------

    @Test
    void theAdministratorCanEnd() throws Exception {
        session = login("ADMIN");
        end(enrollmentId, TODAY).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void otherRoles_areForbidden(String role) throws Exception {
        session = login(role);
        expectProblem(end(enrollmentId, TODAY), 403, "FORBIDDEN");
        assertThat(row(enrollmentId)).containsEntry("ended_on", null);
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        session = new MockHttpSession();
        expectProblem(end(enrollmentId, TODAY), 401, "UNAUTHENTICATED");
    }

    // ---- Ayudas ------------------------------------------------------------

    private ResultActions end(long id, Object endedOn) throws Exception {
        return send(id, "{\"endedOn\": \"%s\"}".formatted(endedOn));
    }

    private ResultActions send(long id, String body) throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return mvc.perform(post("/api/enrollments/" + id + "/end").session(session).cookie(xsrf)
                .header("X-XSRF-TOKEN", xsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us30." + role.toLowerCase() + "@test.com";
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

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM enrollments WHERE id = ?", id);
    }

    private int insertGroup(String name) {
        return jdbc.queryForObject("""
                INSERT INTO discipline_groups (discipline_id, name) VALUES (?, ?) RETURNING id
                """, Integer.class, disciplineId, name);
    }

    private long insertEnrollment(int group, LocalDate enrolledOn, LocalDate endedOn) {
        return jdbc.queryForObject("""
                INSERT INTO enrollments (member_id, discipline_group_id, enrolled_on, ended_on)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, memberId, group, Date.valueOf(enrolledOn),
                endedOn == null ? null : Date.valueOf(endedOn));
    }

    /** El cargo de la actividad, emitido por la inscripción que se da de baja. */
    private long insertPendingCharge() {
        int conceptId = jdbc.queryForObject("""
                INSERT INTO billable_concepts (charge_type, discipline_group_id, is_default)
                VALUES ('ACTIVITY', ?, true) RETURNING id
                """, Integer.class, groupId);
        int periodId = jdbc.queryForObject("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (2090, 10, DATE '2090-10-15') RETURNING id
                """, Integer.class);
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     enrollment_id, description, amount, income_account_id, due_date)
                VALUES (?, ?, ?, 'ACTIVITY', ?, ?, 'Vóley Sub-14', 8500,
                        (SELECT id FROM accounts WHERE account_type = 'INCOME' AND is_postable ORDER BY id LIMIT 1),
                        DATE '2090-10-15') RETURNING id
                """, Long.class, periodId, memberId, personId, conceptId, enrollmentId);
    }
}
