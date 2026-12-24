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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-32: ver los inscriptos de un grupo. Corre contra la base de tests con el
 * reloj fijo en el 09/10/2026 a las 23:30 de Argentina, cuando en UTC ya es
 * 10/10. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(GroupEnrollmentIntegrationTests.FixedClock.class)
class GroupEnrollmentIntegrationTests {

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

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private int categoryId;
    private int disciplineId;
    private int groupId;
    private MockHttpSession staff;

    @BeforeEach
    void setUp() throws Exception {
        categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría US-32') RETURNING id", Integer.class);
        disciplineId = jdbc.queryForObject(
                "INSERT INTO disciplines (name, icon) VALUES ('Natación US-32', 'tabler:swimming') RETURNING id",
                Integer.class);
        groupId = insertGroup("Pre-competitivo");
        staff = login("STAFF");
    }

    // ---- Vigentes ----------------------------------------------------------

    @Test
    void withoutIncludeClosed_returnsOnlyTheActiveOnes_withTheirMember() throws Exception {
        int juana = insertMember(990987, "Juana", "Peralta");
        long active = enroll(juana, LocalDate.of(2026, 3, 14), null);
        enroll(insertMember(990455, "Diego", "Ávalos"), LocalDate.of(2025, 3, 4), LocalDate.of(2025, 9, 12));

        enrollments(staff, "")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"id": %d, "enrolledOn": "2026-03-14", "endedOn": null, "isActive": true,
                          "member": {"id": %d, "memberNumber": 990987,
                                     "firstName": "Juana", "lastName": "Peralta"}}]
                        """.formatted(active, juana), JsonCompareMode.STRICT));
    }

    @Test
    void aGroupWithoutEnrollments_getsAnEmptyList() throws Exception {
        enrollments(staff, "").andExpect(status().isOk()).andExpect(content().json("[]", JsonCompareMode.STRICT));
        enrollments(staff, "?includeClosed").andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    /** Por apellido y después por nombre, sin que las tildes ni las mayúsculas cambien el orden. */
    @Test
    void theyAreSortedByLastAndFirstName() throws Exception {
        LocalDate day = LocalDate.of(2026, 3, 1);
        enroll(insertMember(990001, "Juan", "Perez"), day, null);
        enroll(insertMember(990002, "Zoe", "Bustos"), day, null);
        enroll(insertMember(990003, "Ana", "Pérez"), day, null);
        enroll(insertMember(990004, "Diego", "Ávalos"), day, null);
        enroll(insertMember(990005, "Carla", "bustos"), day, null);

        enrollments(staff, "").andExpect(jsonPath("$[*].member.memberNumber",
                contains(990004, 990005, 990002, 990003, 990001)));
    }

    /** La regla de vigencia usa la fecha de Argentina: en UTC ya es mañana. */
    @Test
    void aScheduledEndIsStillActive_andOneEndingTodayIsClosed() throws Exception {
        long scheduled = enroll(insertMember(990001, "Juana", "Peralta"), LocalDate.of(2026, 3, 1),
                TODAY.plusDays(1));
        long today = enroll(insertMember(990002, "Diego", "Ávalos"), LocalDate.of(2026, 4, 1), TODAY);

        enrollments(staff, "")
                .andExpect(jsonPath("$[*].id", contains((int) scheduled)))
                .andExpect(jsonPath("$[0].isActive").value(true))
                .andExpect(jsonPath("$[0].endedOn").value("2026-10-10"));
        enrollments(staff, "?includeClosed")
                .andExpect(jsonPath("$[*].id", contains((int) scheduled, (int) today)))
                .andExpect(jsonPath("$[*].isActive", contains(true, false)));
    }

    @Test
    void theActiveOnesMatchTheOccupancyOfTheGroup() throws Exception {
        LocalDate day = LocalDate.of(2026, 3, 1);
        enroll(insertMember(990001, "Juana", "Peralta"), day, null);
        enroll(insertMember(990002, "Malena", "Villalba"), day, TODAY.plusDays(1));
        enroll(insertMember(990003, "Diego", "Ávalos"), day, TODAY);

        enrollments(staff, "").andExpect(jsonPath("$", hasSize(2)));
        send(get("/api/discipline-groups/" + groupId), staff)
                .andExpect(jsonPath("$.activeEnrollments").value(2));
    }

    // ---- Cerradas ----------------------------------------------------------

    @Test
    void withIncludeClosed_theClosedOnesGoAfter_alsoByName() throws Exception {
        LocalDate from = LocalDate.of(2025, 3, 1);
        LocalDate to = LocalDate.of(2025, 11, 30);
        enroll(insertMember(990001, "Paula", "Ledesma"), from, to);
        enroll(insertMember(990002, "Malena", "Villalba"), from, null);
        enroll(insertMember(990003, "Diego", "Ávalos"), from, to);
        enroll(insertMember(990004, "Tomás", "Domínguez"), from, null);

        enrollments(staff, "?includeClosed")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].member.memberNumber", contains(990004, 990002, 990003, 990001)))
                .andExpect(jsonPath("$[*].isActive", contains(true, true, false, false)))
                .andExpect(jsonPath("$[2].endedOn").value("2025-11-30"));
        enrollments(staff, "?includeClosed=true").andExpect(jsonPath("$", hasSize(4)));
        enrollments(staff, "?includeClosed=false").andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void aMemberWhoLeftAndCameBack_appearsOncePerEnrollment_closedOnesMostRecentFirst() throws Exception {
        int juana = insertMember(990987, "Juana", "Peralta");
        long first = enroll(juana, LocalDate.of(2023, 3, 1), LocalDate.of(2024, 11, 30));
        long second = enroll(juana, LocalDate.of(2025, 2, 5), LocalDate.of(2025, 11, 30));
        long current = enroll(juana, LocalDate.of(2026, 3, 14), null);

        enrollments(staff, "?includeClosed")
                .andExpect(jsonPath("$[*].id", contains((int) current, (int) second, (int) first)))
                .andExpect(jsonPath("$[*].member.id", contains(juana, juana, juana)))
                .andExpect(jsonPath("$[*].enrolledOn", contains("2026-03-14", "2025-02-05", "2023-03-01")))
                .andExpect(jsonPath("$[*].endedOn", contains(null, "2025-11-30", "2024-11-30")));
    }

    @Test
    void onlyTheEnrollmentsOfThatGroupAreListed() throws Exception {
        int juana = insertMember(990987, "Juana", "Peralta");
        long own = enroll(juana, LocalDate.of(2026, 3, 14), null);
        enroll(juana, insertGroup("Escuela juvenil"), LocalDate.of(2026, 3, 14), null);

        enrollments(staff, "?includeClosed").andExpect(jsonPath("$[*].id", contains((int) own)));
    }

    @Test
    void anInactiveGroup_canStillBeConsulted() throws Exception {
        long own = enroll(insertMember(990987, "Juana", "Peralta"), LocalDate.of(2026, 3, 14), null);
        jdbc.update("UPDATE discipline_groups SET is_active = false WHERE id = ?", groupId);

        enrollments(staff, "").andExpect(status().isOk()).andExpect(jsonPath("$[*].id", contains((int) own)));
    }

    @Test
    void bulkEndClosesAllSelectedAndPreservesRowsMembersAndCharges() throws Exception {
        LocalDate start = TODAY.minusMonths(2);
        int juana = insertMember(990001, "Juana", "Peralta");
        long first = enroll(juana, start, null);
        long second = enroll(insertMember(990002, "Malena", "Villalba"), start, TODAY.plusDays(3));
        long charge = insertPendingCharge(juana, first);
        var chargeBefore = jdbc.queryForMap("SELECT * FROM charges WHERE id = ?", charge);
        var memberBefore = jdbc.queryForMap("SELECT * FROM members WHERE id = ?", juana);

        bulkEnd(staff, groupId, TODAY, first, second)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endedOn").value(TODAY.toString()))
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.enrollments[*].enrolledOn", contains(start.toString(), start.toString())))
                .andExpect(jsonPath("$.enrollments[*].isActive", contains(false, false)))
                .andExpect(jsonPath("$.enrollments[0].member.id").value(juana));
        enrollments(staff, "").andExpect(jsonPath("$", hasSize(0)));
        enrollments(staff, "?includeClosed")
                .andExpect(jsonPath("$[*].id", contains((int) first, (int) second)))
                .andExpect(jsonPath("$[*].endedOn", contains(TODAY.toString(), TODAY.toString())));
        assertThat(jdbc.queryForMap("SELECT * FROM charges WHERE id = ?", charge)).isEqualTo(chargeBefore);
        assertThat(jdbc.queryForMap("SELECT * FROM members WHERE id = ?", juana)).isEqualTo(memberBefore);
    }

    @Test
    void bulkEndSchedulesOnlyTheSelectedEnrollmentAndKeepsItInCapacity() throws Exception {
        LocalDate start = TODAY.minusDays(1);
        long selected = enroll(insertMember(990001, "Juana", "Peralta"), start, TODAY.plusDays(3));
        long unselected = enroll(insertMember(990002, "Malena", "Villalba"), start, null);
        enrollments(staff, "").andExpect(jsonPath("$", hasSize(2)));
        long newcomer = enroll(insertMember(990003, "Diego", "Ávalos"), TODAY, null);

        bulkEnd(login("ADMIN"), groupId, TODAY.plusDays(1), selected)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.enrollments[0].id").value(selected))
                .andExpect(jsonPath("$.enrollments[0].isActive").value(true));
        assertThat(endedOn(selected)).isEqualTo(TODAY.plusDays(1));
        assertThat(endedOn(unselected)).isNull();
        assertThat(endedOn(newcomer)).isNull();
        send(get("/api/discipline-groups/" + groupId), staff)
                .andExpect(jsonPath("$.activeEnrollments").value(3));
    }

    @Test
    void bulkEndRejectsAllWhenSomeAlreadyEnded() throws Exception {
        LocalDate start = TODAY.minusDays(4);
        long active = enroll(insertMember(990001, "Juana", "Peralta"), start, null);
        long first = enroll(insertMember(990002, "Malena", "Villalba"), start, TODAY);
        long second = enroll(insertMember(990003, "Diego", "Ávalos"), start, TODAY.minusDays(1));

        expectProblem(bulkEnd(staff, groupId, TODAY, active, first, second), 409, "ENROLLMENT_ALREADY_ENDED")
                .andExpect(jsonPath("$.details.enrollments[*].id", contains((int) first, (int) second)))
                .andExpect(jsonPath("$.details.enrollments[*].endedOn",
                        contains(TODAY.toString(), TODAY.minusDays(1).toString())))
                .andExpect(jsonPath("$.details.enrollments[*].member.memberNumber", contains(990002, 990003)));
        assertThat(endedOn(active)).isNull();
    }

    @Test
    void bulkEndRejectsAllWhenTheDatePrecedesSomeEnrollments() throws Exception {
        long older = enroll(insertMember(990001, "Juana", "Peralta"), TODAY.minusDays(3), null);
        long first = enroll(insertMember(990002, "Malena", "Villalba"), TODAY.minusDays(1), null);
        long second = enroll(insertMember(990003, "Diego", "Ávalos"), TODAY, null);

        expectProblem(bulkEnd(staff, groupId, TODAY.minusDays(2), older, first, second),
                400, "END_BEFORE_ENROLLMENT")
                .andExpect(jsonPath("$.details.enrollments[*].id", contains((int) first, (int) second)))
                .andExpect(jsonPath("$.details.enrollments[*].enrolledOn",
                        contains(TODAY.minusDays(1).toString(), TODAY.toString())))
                .andExpect(jsonPath("$.details.enrollments[*].member.memberNumber", contains(990002, 990003)));
        assertThat(endedOn(older)).isNull();
        assertThat(endedOn(first)).isNull();
        assertThat(endedOn(second)).isNull();
    }

    @Test
    void bulkEndValidatesTheDateAndTheIds() throws Exception {
        int juana = insertMember(990001, "Juana", "Peralta");
        long own = enroll(juana, TODAY, null);
        long other = enroll(juana, insertGroup("Escuela juvenil"), TODAY, null);

        expectProblem(bulkEnd(staff, groupId, "{\"endedOn\":\"2026-02-30\",\"enrollmentIds\":[1]}"),
                400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains("endedOn")));
        expectProblem(bulkEnd(staff, groupId, "{}"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("endedOn", "enrollmentIds")));
        expectProblem(bulkEnd(staff, groupId, TODAY), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("enrollmentIds")));
        expectProblem(bulkEnd(staff, groupId, TODAY, own, own), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("enrollmentIds")));
        expectProblem(bulkEnd(staff, groupId, TODAY, own, other), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("enrollmentIds")));
        expectProblem(bulkEnd(staff, Integer.MAX_VALUE, TODAY, own), 404, "GROUP_NOT_FOUND");
        assertThat(endedOn(own)).isNull();
        assertThat(endedOn(other)).isNull();
    }

    @Test
    void bulkEndRequiresSessionAndAWriteRole() throws Exception {
        long id = enroll(insertMember(990001, "Juana", "Peralta"), TODAY, null);

        expectProblem(bulkEnd(null, groupId, TODAY, id), 401, "UNAUTHENTICATED");
        expectProblem(bulkEnd(login("ACCOUNTANT"), groupId, TODAY, id), 403, "FORBIDDEN");
        assertThat(endedOn(id)).isNull();
    }

    // ---- Errores -----------------------------------------------------------

    @Test
    void unknownGroup_isNotFound() throws Exception {
        expectProblem(send(get(url(Integer.MAX_VALUE)), staff), 404, "GROUP_NOT_FOUND");
    }

    @Test
    void anInvalidIncludeClosed_isAValidationError() throws Exception {
        expectProblem(enrollments(staff, "?includeClosed=quizas"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("includeClosed")));
    }

    // ---- Permisos ----------------------------------------------------------

    @Test
    void theAdministratorCanSeeThem() throws Exception {
        enrollments(login("ADMIN"), "").andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void otherRoles_areForbidden(String role) throws Exception {
        expectProblem(enrollments(login(role), ""), 403, "FORBIDDEN");
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        expectProblem(mvc.perform(get(url(groupId))), 401, "UNAUTHENTICATED");
    }

    // ---- Ayudas ------------------------------------------------------------

    private static String url(int groupId) {
        return "/api/discipline-groups/" + groupId + "/enrollments";
    }

    private ResultActions enrollments(MockHttpSession session, String query) throws Exception {
        return send(get(url(groupId) + query), session);
    }

    private ResultActions bulkEnd(MockHttpSession session, int groupId, LocalDate date, Long... ids) throws Exception {
        return bulkEnd(session, groupId,
                "{\"endedOn\":\"%s\",\"enrollmentIds\":%s}".formatted(date, java.util.Arrays.toString(ids)));
    }

    private ResultActions bulkEnd(MockHttpSession session, int groupId, String body) throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        var request = post(url(groupId) + "/end").cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(session == null ? request : request.session(session));
    }

    private LocalDate endedOn(long id) {
        return jdbc.queryForObject("SELECT ended_on FROM enrollments WHERE id = ?",
                (rs, row) -> rs.getObject(1, LocalDate.class), id);
    }

    private long insertPendingCharge(int memberId, long enrollmentId) {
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
                VALUES (?, ?, (SELECT person_id FROM members WHERE id = ?), 'ACTIVITY', ?, ?, 'Natación', 8500,
                        (SELECT id FROM accounts WHERE account_type = 'INCOME' AND is_postable ORDER BY id LIMIT 1),
                        DATE '2090-10-15') RETURNING id
                """, Long.class, periodId, memberId, memberId, conceptId, enrollmentId);
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                               MockHttpSession session) throws Exception {
        return mvc.perform(request.session(session));
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us32." + role.toLowerCase() + "@test.com";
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

    private int insertMember(int number, String firstName, String lastName) {
        int personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES (?, ?) RETURNING id", Integer.class,
                firstName, lastName);
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, personId, number, categoryId);
    }

    private int insertGroup(String name) {
        return jdbc.queryForObject("""
                INSERT INTO discipline_groups (discipline_id, name) VALUES (?, ?) RETURNING id
                """, Integer.class, disciplineId, name);
    }

    private long enroll(int memberId, LocalDate enrolledOn, LocalDate endedOn) {
        return enroll(memberId, groupId, enrolledOn, endedOn);
    }

    private long enroll(int memberId, int group, LocalDate enrolledOn, LocalDate endedOn) {
        return jdbc.queryForObject("""
                INSERT INTO enrollments (member_id, discipline_group_id, enrolled_on, ended_on)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, memberId, group, Date.valueOf(enrolledOn),
                endedOn == null ? null : Date.valueOf(endedOn));
    }
}
