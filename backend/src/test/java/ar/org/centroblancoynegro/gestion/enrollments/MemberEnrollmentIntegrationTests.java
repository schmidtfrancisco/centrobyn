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

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-31: ver las actividades de un socio. Corre contra la base de tests con el
 * reloj fijo en el 09/10/2026 a las 23:30 de Argentina, cuando en UTC ya es
 * 10/10. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MemberEnrollmentIntegrationTests.FixedClock.class)
class MemberEnrollmentIntegrationTests {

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
    private int nextNumber = 990001;
    private MockHttpSession staff;
    private int memberId;
    private int volleyId;
    private int swimmingId;

    @BeforeEach
    void setUp() throws Exception {
        categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría US-31') RETURNING id", Integer.class);
        staff = login("STAFF");
        memberId = insertMember(null);
        volleyId = insertDiscipline("Vóley US-31", "tabler:ball-volleyball", "#E8145F");
        swimmingId = insertDiscipline("Natación US-31", "tabler:swimming", "#17B7D1");
    }

    // ---- Vigentes ----------------------------------------------------------

    @Test
    void withoutIncludeClosed_returnsOnlyTheActiveOnes_mostRecentFirst_withGroupAndDiscipline() throws Exception {
        int cadets = insertGroup(volleyId, "Cadetes B");
        int youth = insertGroup(swimmingId, "Escuela juvenil");
        long volley = enroll(cadets, LocalDate.of(2024, 3, 5), null);
        long swimming = enroll(youth, LocalDate.of(2025, 8, 12), null);
        enroll(insertGroup(volleyId, "Infantiles A"), LocalDate.of(2022, 3, 10), LocalDate.of(2024, 2, 28));

        enrollments(staff, "")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"id": %d, "enrolledOn": "2025-08-12", "endedOn": null, "isActive": true,
                          "group": {"id": %d, "name": "Escuela juvenil",
                                    "discipline": {"id": %d, "name": "Natación US-31",
                                                   "icon": "tabler:swimming", "colorHex": "#17B7D1"}}},
                         {"id": %d, "enrolledOn": "2024-03-05", "endedOn": null, "isActive": true,
                          "group": {"id": %d, "name": "Cadetes B",
                                    "discipline": {"id": %d, "name": "Vóley US-31",
                                                   "icon": "tabler:ball-volleyball", "colorHex": "#E8145F"}}}]
                        """.formatted(swimming, youth, swimmingId, volley, cadets, volleyId),
                        JsonCompareMode.STRICT));
    }

    @Test
    void aMemberWithoutEnrollments_getsAnEmptyList() throws Exception {
        enrollments(staff, "").andExpect(status().isOk()).andExpect(content().json("[]", JsonCompareMode.STRICT));
        enrollments(staff, "?includeClosed").andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    /** La regla de vigencia usa la fecha de Argentina: en UTC ya es mañana. */
    @Test
    void anEnrollmentEndingTomorrowIsStillActive_andOneEndingTodayIsClosed() throws Exception {
        long tomorrow = enroll(insertGroup(volleyId, "Cadetes B"), LocalDate.of(2026, 3, 1), TODAY.plusDays(1));
        long today = enroll(insertGroup(swimmingId, "Escuela juvenil"), LocalDate.of(2026, 4, 1), TODAY);

        enrollments(staff, "")
                .andExpect(jsonPath("$[*].id", contains((int) tomorrow)))
                .andExpect(jsonPath("$[0].isActive").value(true))
                .andExpect(jsonPath("$[0].endedOn").value("2026-10-10"));
        enrollments(staff, "?includeClosed")
                .andExpect(jsonPath("$[*].id", contains((int) tomorrow, (int) today)))
                .andExpect(jsonPath("$[1].isActive").value(false))
                .andExpect(jsonPath("$[1].endedOn").value("2026-10-09"));
    }

    // ---- Cerradas ----------------------------------------------------------

    @Test
    void withIncludeClosed_returnsActiveFirstThenClosed_eachMostRecentFirst() throws Exception {
        int cadets = insertGroup(volleyId, "Cadetes B");
        int youth = insertGroup(swimmingId, "Escuela juvenil");
        int infants = insertGroup(volleyId, "Infantiles A");
        long oldActive = enroll(cadets, LocalDate.of(2024, 3, 5), null);
        long newActive = enroll(youth, LocalDate.of(2025, 8, 12), null);
        long oldClosed = enroll(infants, LocalDate.of(2020, 3, 10), LocalDate.of(2021, 2, 28));
        long newClosed = enroll(insertGroup(swimmingId, "Pileta libre"), LocalDate.of(2022, 3, 10),
                LocalDate.of(2024, 2, 28));

        enrollments(staff, "?includeClosed")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains((int) newActive, (int) oldActive, (int) newClosed,
                        (int) oldClosed)))
                .andExpect(jsonPath("$[*].isActive", contains(true, true, false, false)))
                .andExpect(jsonPath("$[2].enrolledOn").value("2022-03-10"))
                .andExpect(jsonPath("$[2].endedOn").value("2024-02-28"))
                .andExpect(jsonPath("$[2].group.name").value("Pileta libre"));
        enrollments(staff, "?includeClosed=true").andExpect(jsonPath("$", hasSize(4)));
        enrollments(staff, "?includeClosed=false").andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void aGroupLeftAndRejoined_appearsOncePerEnrollment() throws Exception {
        int football = insertGroup(volleyId, "Primera local");
        long first = enroll(football, LocalDate.of(2023, 3, 1), LocalDate.of(2024, 11, 30));
        long second = enroll(football, LocalDate.of(2025, 3, 1), LocalDate.of(2026, 5, 31));
        long current = enroll(football, LocalDate.of(2026, 9, 1), null);

        enrollments(staff, "?includeClosed")
                .andExpect(jsonPath("$[*].id", contains((int) current, (int) second, (int) first)))
                .andExpect(jsonPath("$[*].group.id", contains(football, football, football)))
                .andExpect(jsonPath("$[*].enrolledOn", contains("2026-09-01", "2025-03-01", "2023-03-01")))
                .andExpect(jsonPath("$[*].endedOn", contains(null, "2026-05-31", "2024-11-30")));
    }

    @Test
    void onlyTheMembersOwnEnrollmentsAreListed() throws Exception {
        int cadets = insertGroup(volleyId, "Cadetes B");
        long own = enroll(cadets, LocalDate.of(2024, 3, 5), null);
        int otherMember = insertMember(null);
        jdbc.update("INSERT INTO enrollments (member_id, discipline_group_id, enrolled_on) VALUES (?, ?, ?)",
                otherMember, cadets, Date.valueOf(LocalDate.of(2024, 3, 5)));

        enrollments(staff, "?includeClosed").andExpect(jsonPath("$[*].id", contains((int) own)));
    }

    @Test
    void anInactiveMember_canStillBeConsulted() throws Exception {
        int inactive = insertMember(LocalDate.of(2026, 6, 30));
        long closed = enroll(inactive, insertGroup(volleyId, "Cadetes B"), LocalDate.of(2024, 3, 5),
                LocalDate.of(2026, 6, 30));

        send(get(url(inactive)), staff).andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
        send(get(url(inactive) + "?includeClosed"), staff)
                .andExpect(jsonPath("$[*].id", contains((int) closed)));
    }

    // ---- Errores -----------------------------------------------------------

    @Test
    void unknownMember_isNotFound() throws Exception {
        expectProblem(send(get(url(Integer.MAX_VALUE)), staff), 404, "MEMBER_NOT_FOUND");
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
        expectProblem(mvc.perform(get(url(memberId))), 401, "UNAUTHENTICATED");
    }

    // ---- Ayudas ------------------------------------------------------------

    private static String url(int memberId) {
        return "/api/members/" + memberId + "/enrollments";
    }

    private ResultActions enrollments(MockHttpSession session, String query) throws Exception {
        return send(get(url(memberId) + query), session);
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
        String email = "us31." + role.toLowerCase() + "@test.com";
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

    private int insertMember(LocalDate leftOn) {
        int personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Socio', ?) RETURNING id", Integer.class,
                "US-31 " + nextNumber);
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, ?, ?, ?::member_status, DATE '2020-01-01', ?) RETURNING id
                """, Integer.class, personId, nextNumber++, categoryId, leftOn == null ? "ACTIVE" : "INACTIVE",
                leftOn == null ? null : Date.valueOf(leftOn));
    }

    private int insertDiscipline(String name, String icon, String color) {
        return jdbc.queryForObject("""
                INSERT INTO disciplines (name, icon, color_hex) VALUES (?, ?, ?) RETURNING id
                """, Integer.class, name, icon, color);
    }

    private int insertGroup(int disciplineId, String name) {
        return jdbc.queryForObject("""
                INSERT INTO discipline_groups (discipline_id, name) VALUES (?, ?) RETURNING id
                """, Integer.class, disciplineId, name);
    }

    private long enroll(int groupId, LocalDate enrolledOn, LocalDate endedOn) {
        return enroll(memberId, groupId, enrolledOn, endedOn);
    }

    private long enroll(int member, int groupId, LocalDate enrolledOn, LocalDate endedOn) {
        return jdbc.queryForObject("""
                INSERT INTO enrollments (member_id, discipline_group_id, enrolled_on, ended_on)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, member, groupId, Date.valueOf(enrolledOn),
                endedOn == null ? null : Date.valueOf(endedOn));
    }
}
