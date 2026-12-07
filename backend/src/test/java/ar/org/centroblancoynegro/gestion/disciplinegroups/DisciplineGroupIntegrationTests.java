package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-35: buscar y listar grupos. Corre contra la base de tests; cada test se
 * deshace al terminar. El reloj queda fijo a las 22:00 del club, cuando en UTC
 * ya es el día siguiente.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DisciplineGroupIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/discipline-groups";
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 24);

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-09-25T01:00:00Z"), ClockConfig.CLUB_ZONE);
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private MockHttpSession staff;
    private int swimmingId;
    private int volleyId;
    private int categoryId;
    private int sequence;

    @BeforeEach
    void setUp() throws Exception {
        staff = login("STAFF");
        // Vóley primero, para que el orden no salga del id.
        volleyId = insertDiscipline("Vóley", true);
        swimmingId = insertDiscipline("Natación", true);
        categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría US-35') RETURNING id", Integer.class);
    }

    // ---- Listado ---------------------------------------------------------

    @Test
    void list_returnsTheDataOfEachGroup() throws Exception {
        int id = insertGroup(swimmingId, "Escuelita inicial", 5, 8, "MIXED", 12, true);
        int assistant = insertTeacher("Hernán", "Costa");
        int head = insertTeacher("Vanina", "Ruiz");
        assign(id, assistant, "ASSISTANT");
        assign(id, head, "HEAD");
        enroll(id, null);

        list("")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].name").value("Escuelita inicial"))
                .andExpect(jsonPath("$[0].discipline.id").value(swimmingId))
                .andExpect(jsonPath("$[0].discipline.name").value("Natación"))
                .andExpect(jsonPath("$[0].discipline.icon").value("tabler:swimming"))
                .andExpect(jsonPath("$[0].discipline.colorHex").value("#17B7D1"))
                .andExpect(jsonPath("$[0].discipline.isActive").value(true))
                .andExpect(jsonPath("$[0].minAge").value(5))
                .andExpect(jsonPath("$[0].maxAge").value(8))
                .andExpect(jsonPath("$[0].gender").value("MIXED"))
                .andExpect(jsonPath("$[0].capacity").value(12))
                .andExpect(jsonPath("$[0].activeEnrollments").value(1))
                .andExpect(jsonPath("$[0].isActive").value(true))
                .andExpect(jsonPath("$[0].headTeacher.id").value(head))
                .andExpect(jsonPath("$[0].headTeacher.firstName").value("Vanina"))
                .andExpect(jsonPath("$[0].headTeacher.lastName").value("Ruiz"));
    }

    @Test
    void list_whatIsNotLoadedIsNull_andOnlyAssistantsIsNoHeadTeacher() throws Exception {
        int id = insertGroup(swimmingId, "Libre", null, null, null, null, true);
        assign(id, insertTeacher("Hernán", "Costa"), "ASSISTANT");

        list("")
                .andExpect(jsonPath("$[0].minAge").value(nullValue()))
                .andExpect(jsonPath("$[0].maxAge").value(nullValue()))
                .andExpect(jsonPath("$[0].gender").value(nullValue()))
                .andExpect(jsonPath("$[0].capacity").value(nullValue()))
                .andExpect(jsonPath("$[0].headTeacher").value(nullValue()))
                .andExpect(jsonPath("$[0].activeEnrollments").value(0));
    }

    @Test
    void list_byDefault_onlyActiveGroupsOfActiveDisciplines() throws Exception {
        int hockeyId = insertDiscipline("Hockey", false);
        insertGroup(hockeyId, "Damas", true);
        insertGroup(volleyId, "Mayores", false);
        insertGroup(volleyId, "Sub-14", true);

        expectNames("", "Sub-14");
        expectNames("?includeInactive=false", "Sub-14");
        list("?includeInactive=true")
                .andExpect(jsonPath("$[*].name", contains("Damas", "Mayores", "Sub-14")))
                .andExpect(jsonPath("$[*].isActive", contains(true, false, true)))
                .andExpect(jsonPath("$[*].discipline.isActive", contains(false, true, true)));
    }

    @Test
    void list_isSortedByDisciplineAndThenByName_ignoringAccentsAndCase() throws Exception {
        int athleticsId = insertDiscipline("Ática", true);
        insertGroup(volleyId, "Zonal", true);
        insertGroup(volleyId, "avanzado", true);
        insertGroup(volleyId, "Élite", true);
        insertGroup(volleyId, "Femenino", true);
        insertGroup(swimmingId, "Mayores", true);
        insertGroup(athleticsId, "Único", true);

        expectNames("", "Único", "Mayores", "avanzado", "Élite", "Femenino", "Zonal");
    }

    @Test
    void activeEnrollments_leavesOutTheOnesThatAlreadyEnded() throws Exception {
        int id = insertGroup(swimmingId, "Con bajas", null, null, null, 10, true);
        enroll(id, null);
        enroll(id, TODAY.plusDays(1));
        enroll(id, TODAY);
        enroll(id, TODAY.minusDays(1));

        list("").andExpect(jsonPath("$[0].activeEnrollments").value(2));
    }

    // ---- Filtros ---------------------------------------------------------

    @Test
    void search_matchesPartOfTheGroupName_ignoringCaseAndAccents() throws Exception {
        insertGroup(volleyId, "Sub-14 femenino", true);
        insertGroup(volleyId, "Sub-16 masculino", true);
        insertGroup(swimmingId, "Iniciación", true);

        expectNames("?search=SUB-1", "Sub-14 femenino", "Sub-16 masculino");
        expectNames("?search= FEMEN ", "Sub-14 femenino");
        expectNames("?search=iniciacion", "Iniciación");
        expectNames("?search=INICIACIÓN", "Iniciación");
        expectNames("?search=", "Iniciación", "Sub-14 femenino", "Sub-16 masculino");
        // Busca por el nombre del grupo, no por el de la disciplina.
        list("?search=vóley").andExpect(jsonPath("$", empty()));
    }

    @Test
    void search_wildcardsAreLiteral() throws Exception {
        insertGroup(volleyId, "Grupo 100% mixto", true);
        insertGroup(volleyId, "Grupo A_B", true);
        insertGroup(volleyId, "Otro", true);

        mvc.perform(get(URL).param("search", "%").session(staff))
                .andExpect(jsonPath("$[*].name", contains("Grupo 100% mixto")));
        mvc.perform(get(URL).param("search", "_").session(staff))
                .andExpect(jsonPath("$[*].name", contains("Grupo A_B")));
        mvc.perform(get(URL).param("search", "\\").session(staff))
                .andExpect(jsonPath("$", empty()));
    }

    @Test
    void filterByDiscipline() throws Exception {
        insertGroup(volleyId, "Sub-14", true);
        insertGroup(swimmingId, "Escuelita", true);

        expectNames("?disciplineId=" + volleyId, "Sub-14");
        list("?disciplineId=2147483647").andExpect(jsonPath("$", empty()));
    }

    @Test
    void filterByGender_leavesOutGroupsWithoutGender() throws Exception {
        insertGroup(volleyId, "Femenino", null, null, "FEMALE", null, true);
        insertGroup(volleyId, "Masculino", null, null, "MALE", null, true);
        insertGroup(volleyId, "Mixto", null, null, "MIXED", null, true);
        insertGroup(volleyId, "Sin definir", null, null, null, null, true);

        expectNames("?gender=FEMALE", "Femenino");
        expectNames("?gender=MALE", "Masculino");
        expectNames("?gender=MIXED", "Mixto");
    }

    @Test
    void filterWithCapacity_countsOnlyActiveEnrollments_andKeepsGroupsWithoutLimit() throws Exception {
        int full = insertGroup(volleyId, "Completo", null, null, null, 1, true);
        enroll(full, null);
        int exceeded = insertGroup(volleyId, "Excedido", null, null, null, 1, true);
        enroll(exceeded, null);
        enroll(exceeded, null);
        int freed = insertGroup(volleyId, "Liberado", null, null, null, 1, true);
        enroll(freed, TODAY);
        int unlimited = insertGroup(volleyId, "Sin cupo", null, null, null, null, true);
        enroll(unlimited, null);

        expectNames("?withCapacity=true", "Liberado", "Sin cupo");
        expectNames("?withCapacity=false", "Completo", "Excedido", "Liberado", "Sin cupo");
    }

    @Test
    void filtersAreCombined() throws Exception {
        insertGroup(volleyId, "Sub-14 A", null, null, "FEMALE", 5, true);
        insertGroup(volleyId, "Sub-14 B", null, null, "MALE", 5, true);
        insertGroup(volleyId, "Sub-14 C", null, null, "FEMALE", 5, false);
        insertGroup(volleyId, "Mayores", null, null, "FEMALE", 5, true);
        insertGroup(swimmingId, "Sub-14 D", null, null, "FEMALE", 5, true);

        expectNames("?gender=FEMALE&disciplineId=" + volleyId, "Mayores", "Sub-14 A");
        expectNames("?search=sub&gender=FEMALE&withCapacity=true&includeInactive=true&disciplineId=" + volleyId,
                "Sub-14 A", "Sub-14 C");
    }

    @Test
    void invalidFilter_isAValidationError() throws Exception {
        String[][] cases = {{"disciplineId", "abc"}, {"gender", "OTHER"}, {"withCapacity", "quizas"},
                {"includeInactive", "quizas"}};
        for (String[] invalid : cases) {
            mvc.perform(get(URL).param(invalid[0], invalid[1]).session(staff))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.details.fields", contains(invalid[0])));
        }
    }

    // ---- Permisos --------------------------------------------------------

    @Test
    void onlyStaffAndAdmin() throws Exception {
        mvc.perform(get(URL).session(login("ADMIN"))).andExpect(status().isOk());
        for (String role : new String[] {"ACCOUNTANT", "TEACHER", "MEMBER", "COLLECTOR", "GATEKEEPER"}) {
            mvc.perform(get(URL).session(login(role)))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        mvc.perform(get(URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ---- Ayudas ----------------------------------------------------------

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get(URL + query).session(staff)).andExpect(status().isOk());
    }

    private void expectNames(String query, String... names) throws Exception {
        list(query).andExpect(jsonPath("$[*].name", contains(names)));
    }

    private MockHttpSession login(String role) throws Exception {
        String email = role.toLowerCase() + "@test.com";
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, insertPerson("Usuario", role), email, passwordEncoder.encode(PASSWORD));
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

    private int insertPerson(String firstName, String lastName) {
        return jdbc.queryForObject("INSERT INTO people (first_name, last_name) VALUES (?, ?) RETURNING id",
                Integer.class, firstName, lastName);
    }

    private int insertDiscipline(String name, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO disciplines (name, icon, color_hex, is_active)
                VALUES (?, 'tabler:swimming', '#17B7D1', ?) RETURNING id
                """, Integer.class, name, active);
    }

    private int insertGroup(int disciplineId, String name, boolean active) {
        return insertGroup(disciplineId, name, null, null, null, null, active);
    }

    private int insertGroup(int disciplineId, String name, Integer minAge, Integer maxAge, String gender,
                            Integer capacity, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO discipline_groups (discipline_id, name, min_age, max_age, gender, capacity, is_active)
                VALUES (?, ?, ?, ?, ?::group_gender, ?, ?) RETURNING id
                """, Integer.class, disciplineId, name, minAge, maxAge, gender, capacity, active);
    }

    private int insertTeacher(String firstName, String lastName) {
        return jdbc.queryForObject("INSERT INTO teachers (person_id) VALUES (?) RETURNING id",
                Integer.class, insertPerson(firstName, lastName));
    }

    private void assign(int groupId, int teacherId, String role) {
        jdbc.update("""
                INSERT INTO group_teachers (discipline_group_id, teacher_id, role) VALUES (?, ?, ?::teacher_role)
                """, groupId, teacherId, role);
    }

    /** Inscribe a un socio nuevo; {@code endedOn} nulo: sigue inscripto. */
    private void enroll(int groupId, LocalDate endedOn) {
        sequence++;
        Integer memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE'::member_status, DATE '2026-01-10') RETURNING id
                """, Integer.class, insertPerson("Socio", "US-35 " + sequence), 900_000 + sequence, categoryId);
        jdbc.update("""
                INSERT INTO enrollments (member_id, discipline_group_id, enrolled_on, ended_on)
                VALUES (?, ?, DATE '2026-03-01', ?)
                """, memberId, groupId, endedOn);
    }
}
