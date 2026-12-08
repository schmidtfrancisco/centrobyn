package ar.org.centroblancoynegro.gestion.teachers;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** US-28: listar profesores con sus grupos. Corre contra la base de tests; cada test se deshace al terminar. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TeacherIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/teachers";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private MockHttpSession staff;
    private int swimmingId;
    private int volleyId;

    @BeforeEach
    void setUp() throws Exception {
        staff = login("STAFF");
        // Vóley primero, para que el orden no salga del id.
        volleyId = insertDiscipline("Vóley", true);
        swimmingId = insertDiscipline("Natación", true);
    }

    // ---- Listado ---------------------------------------------------------

    @Test
    void list_returnsTheDataOfEachTeacher() throws Exception {
        int id = insertTeacher("Vanina", "Ruiz", "351 15 144-8820", true);
        int groupId = insertGroup(swimmingId, "Escuelita inicial", true);
        assign(groupId, id, "HEAD");

        list("")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].firstName").value("Vanina"))
                .andExpect(jsonPath("$[0].lastName").value("Ruiz"))
                .andExpect(jsonPath("$[0].phone").value("351 15 144-8820"))
                .andExpect(jsonPath("$[0].isActive").value(true))
                .andExpect(jsonPath("$[0].groups.length()").value(1))
                .andExpect(jsonPath("$[0].groups[0].id").value(groupId))
                .andExpect(jsonPath("$[0].groups[0].name").value("Escuelita inicial"))
                .andExpect(jsonPath("$[0].groups[0].role").value("HEAD"))
                .andExpect(jsonPath("$[0].groups[0].discipline.id").value(swimmingId))
                .andExpect(jsonPath("$[0].groups[0].discipline.name").value("Natación"))
                .andExpect(jsonPath("$[0].groups[0].discipline.icon").value("tabler:swimming"))
                .andExpect(jsonPath("$[0].groups[0].discipline.colorHex").value("#17B7D1"));
    }

    @Test
    void list_withoutTeachers_isEmpty() throws Exception {
        list("?includeInactive=true").andExpect(jsonPath("$", empty()));
    }

    @Test
    void list_teacherWithoutPhoneOrGroups_appearsAnyway() throws Exception {
        insertTeacher("Sofía", "Mordini", null, true);

        list("")
                .andExpect(jsonPath("$[0].lastName").value("Mordini"))
                .andExpect(jsonPath("$[0].phone").value(nullValue()))
                .andExpect(jsonPath("$[0].groups", empty()));
    }

    @Test
    void list_byDefault_onlyActiveTeachers() throws Exception {
        insertTeacher("Sergio", "Nieto", null, false);
        insertTeacher("Vanina", "Ruiz", null, true);

        expectLastNames("", "Ruiz");
        expectLastNames("?includeInactive=false", "Ruiz");
        list("?includeInactive=true")
                .andExpect(jsonPath("$[*].lastName", contains("Nieto", "Ruiz")))
                .andExpect(jsonPath("$[*].isActive", contains(false, true)));
    }

    @Test
    void list_isSortedByLastAndFirstName_ignoringAccentsAndCase() throws Exception {
        insertTeacher("Vanina", "Ruiz", null, true);
        insertTeacher("Ángel", "Ruiz", null, true);
        insertTeacher("Bruno", "ruiz", null, true);
        insertTeacher("Hernán", "Costa", null, true);
        insertTeacher("Diego", "Ávalos", null, true);

        list("").andExpect(jsonPath("$[*].firstName", contains("Diego", "Hernán", "Ángel", "Bruno", "Vanina")));
    }

    @Test
    void groups_areSortedByRole_thenDiscipline_thenName() throws Exception {
        int id = insertTeacher("Diego", "Ávalos", null, true);
        assign(insertGroup(swimmingId, "Avanzado", true), id, "ASSISTANT");
        assign(insertGroup(volleyId, "Sub-16", true), id, "HEAD");
        assign(insertGroup(volleyId, "Élite", true), id, "HEAD");
        assign(insertGroup(volleyId, "Adultos", true), id, "ASSISTANT");
        assign(insertGroup(swimmingId, "Zonal", true), id, "HEAD");

        list("")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].groups[*].name",
                        contains("Zonal", "Élite", "Sub-16", "Avanzado", "Adultos")))
                .andExpect(jsonPath("$[0].groups[*].role",
                        contains("HEAD", "HEAD", "HEAD", "ASSISTANT", "ASSISTANT")));
    }

    @Test
    void groups_leaveOutInactiveGroupsAndThoseOfInactiveDisciplines() throws Exception {
        int hockeyId = insertDiscipline("Hockey", false);
        int some = insertTeacher("Diego", "Ávalos", null, true);
        assign(insertGroup(volleyId, "Sub-14", true), some, "HEAD");
        assign(insertGroup(volleyId, "Mayores", false), some, "HEAD");
        assign(insertGroup(hockeyId, "Damas", true), some, "HEAD");
        int none = insertTeacher("Hernán", "Costa", null, true);
        assign(insertGroup(hockeyId, "Caballeros", true), none, "HEAD");

        // Ver los profesores inactivos no suma los grupos que no están vigentes.
        for (String query : new String[] {"", "?includeInactive=true"}) {
            list(query)
                    .andExpect(jsonPath("$[*].lastName", contains("Ávalos", "Costa")))
                    .andExpect(jsonPath("$[0].groups[*].name", contains("Sub-14")))
                    .andExpect(jsonPath("$[1].groups", empty()));
        }
    }

    @Test
    void groups_reflectTheCurrentAssignments() throws Exception {
        int id = insertTeacher("Diego", "Ávalos", null, true);
        int groupId = insertGroup(volleyId, "Sub-14", true);
        assign(groupId, id, "ASSISTANT");
        list("").andExpect(jsonPath("$[0].groups[*].role", contains("ASSISTANT")));

        jdbc.update("UPDATE group_teachers SET role = 'HEAD' WHERE discipline_group_id = ?", groupId);
        list("").andExpect(jsonPath("$[0].groups[*].role", contains("HEAD")));

        jdbc.update("DELETE FROM group_teachers WHERE discipline_group_id = ?", groupId);
        list("").andExpect(jsonPath("$[0].groups", empty()));
    }

    // ---- Filtros ---------------------------------------------------------

    @Test
    void search_matchesPartOfFirstOrLastName_ignoringCaseAndAccents() throws Exception {
        insertTeacher("Diego", "Ávalos", null, true);
        insertTeacher("Hernán", "Costa", null, true);
        insertTeacher("Mariano Andrés", "Villalba", null, true);

        expectLastNames("?search=VAL", "Ávalos");
        expectLastNames("?search=avalos", "Ávalos");
        expectLastNames("?search=ÁVALOS", "Ávalos");
        expectLastNames("?search=an", "Costa", "Villalba");
        expectLastNames("?search= costa ", "Costa");
        expectLastNames("?search=", "Ávalos", "Costa", "Villalba");
        list("?search=gómez").andExpect(jsonPath("$", empty()));
    }

    @Test
    void search_fullName_inAnyOrder() throws Exception {
        insertTeacher("Diego", "Ávalos", null, true);
        insertTeacher("Diego", "Costa", null, true);

        expectLastNames("?search=diego avalos", "Ávalos");
        expectLastNames("?search=Ávalos, Diego", "Ávalos");
    }

    @Test
    void search_wildcardsAreLiteral() throws Exception {
        insertTeacher("Diego", "Ávalos", null, true);

        for (String wildcard : new String[] {"%", "_", "\\"}) {
            mvc.perform(get(URL).param("search", wildcard).session(staff))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", empty()));
        }
    }

    @Test
    void filterByDiscipline_keepsAllTheGroupsOfEachTeacher() throws Exception {
        int both = insertTeacher("Diego", "Ávalos", null, true);
        assign(insertGroup(volleyId, "Sub-14", true), both, "ASSISTANT");
        assign(insertGroup(swimmingId, "Escuelita", true), both, "HEAD");
        int other = insertTeacher("Hernán", "Costa", null, true);
        assign(insertGroup(swimmingId, "Avanzado", true), other, "HEAD");
        insertTeacher("Sofía", "Mordini", null, true);

        list("?disciplineId=" + volleyId)
                .andExpect(jsonPath("$[*].lastName", contains("Ávalos")))
                .andExpect(jsonPath("$[0].groups[*].name", contains("Escuelita", "Sub-14")));
    }

    @Test
    void filterByDiscipline_onlyCountsCurrentGroups() throws Exception {
        int hockeyId = insertDiscipline("Hockey", false);
        int id = insertTeacher("Diego", "Ávalos", null, true);
        assign(insertGroup(volleyId, "Mayores", false), id, "HEAD");
        assign(insertGroup(hockeyId, "Damas", true), id, "HEAD");

        for (int disciplineId : new int[] {volleyId, hockeyId, Integer.MAX_VALUE}) {
            list("?includeInactive=true&disciplineId=" + disciplineId).andExpect(jsonPath("$", empty()));
        }
    }

    @Test
    void filtersAreCombined() throws Exception {
        int groupId = insertGroup(volleyId, "Sub-14", true);
        assign(groupId, insertTeacher("Diego", "Ruiz", null, true), "ASSISTANT");
        assign(groupId, insertTeacher("Ana", "Ruiz", null, false), "ASSISTANT");
        assign(groupId, insertTeacher("Hernán", "Costa", null, true), "ASSISTANT");
        insertTeacher("Vanina", "Ruiz", null, true);

        list("?search=ruiz&disciplineId=" + volleyId)
                .andExpect(jsonPath("$[*].firstName", contains("Diego")));
        list("?search=ruiz&includeInactive=true&disciplineId=" + volleyId)
                .andExpect(jsonPath("$[*].firstName", contains("Ana", "Diego")));
    }

    @Test
    void invalidFilter_isAValidationError() throws Exception {
        String[][] cases = {{"disciplineId", "abc"}, {"includeInactive", "quizas"}};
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

    private void expectLastNames(String query, String... lastNames) throws Exception {
        list(query).andExpect(jsonPath("$[*].lastName", contains(lastNames)));
    }

    private MockHttpSession login(String role) throws Exception {
        String email = role.toLowerCase() + "@test.com";
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, insertPerson("Usuario", role, null), email, passwordEncoder.encode(PASSWORD));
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

    private int insertPerson(String firstName, String lastName, String phone) {
        return jdbc.queryForObject("INSERT INTO people (first_name, last_name, phone) VALUES (?, ?, ?) RETURNING id",
                Integer.class, firstName, lastName, phone);
    }

    private int insertTeacher(String firstName, String lastName, String phone, boolean active) {
        return jdbc.queryForObject("INSERT INTO teachers (person_id, is_active) VALUES (?, ?) RETURNING id",
                Integer.class, insertPerson(firstName, lastName, phone), active);
    }

    private int insertDiscipline(String name, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO disciplines (name, icon, color_hex, is_active)
                VALUES (?, 'tabler:swimming', '#17B7D1', ?) RETURNING id
                """, Integer.class, name, active);
    }

    private int insertGroup(int disciplineId, String name, boolean active) {
        return jdbc.queryForObject(
                "INSERT INTO discipline_groups (discipline_id, name, is_active) VALUES (?, ?, ?) RETURNING id",
                Integer.class, disciplineId, name, active);
    }

    private void assign(int groupId, int teacherId, String role) {
        jdbc.update("""
                INSERT INTO group_teachers (discipline_group_id, teacher_id, role) VALUES (?, ?, ?::teacher_role)
                """, groupId, teacherId, role);
    }
}
