package ar.org.centroblancoynegro.gestion.familygroups;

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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Búsqueda de grupos familiares para el alta de socio (US-1). Los nombres de
 * prueba empiezan con "Zz" para no cruzarse con otros datos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FamilyGroupSearchIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/family-groups";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private MockHttpSession session;
    private int categoryId;

    @BeforeEach
    void setUp() throws Exception {
        session = login("secretaria@test.com", "STAFF");
        categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría grupos') RETURNING id", Integer.class);
    }

    @Test
    void search_byGroupNameOrMemberName_onlyActiveGroups_withTheirMembers() throws Exception {
        int sosaBianchi = insertGroup("Zzsosa Bianchi", true);
        int sosa = insertGroup("Zzsosa", true);
        int bianchi = insertGroup("Zzferreyra", true);
        insertGroup("Zzsosa vieja", false);
        int lucia = insertMember(sosaBianchi, "Lucía Belén", "Zzsosa Bianchi", 1078, true);
        insertMember(sosaBianchi, "Gustavo Daniel", "Zzsosa Bianchi", 894, false);
        insertMember(sosa, "Julieta", "Zzsosa", 1290, true);
        insertMember(bianchi, "Tomás", "Zzsosa Ferreyra", 1411, true);

        search("search=zzsosa")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", contains("Zzferreyra", "Zzsosa", "Zzsosa Bianchi")))
                .andExpect(jsonPath("$[2].id").value(sosaBianchi))
                .andExpect(jsonPath("$[2].members[*].memberNumber", contains(894, 1078)))
                .andExpect(jsonPath("$[2].members[1].id").value(lucia))
                .andExpect(jsonPath("$[2].members[1].firstName").value("Lucía Belén"))
                .andExpect(jsonPath("$[2].members[1].lastName").value("Zzsosa Bianchi"))
                .andExpect(jsonPath("$[2].members[1].status").value("ACTIVE"))
                .andExpect(jsonPath("$[2].members[0].status").value("INACTIVE"));
        search("search=tomas").andExpect(jsonPath("$[*].name", contains("Zzferreyra")));
    }

    @Test
    void byGuardian_returnsTheGroupsOfTheMembersThePersonIsGuardianOf() throws Exception {
        int guardianId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Gabriela', 'Zzbianchi') RETURNING id",
                Integer.class);
        int first = insertGroup("Zzsosa Bianchi", true);
        int second = insertGroup("Zzbianchi Ferreyra", true);
        insertGroup("Zzotro", true);
        int inGroupOne = insertMember(first, "Lucía", "Zzsosa Bianchi", 1078, true);
        int otherInGroupOne = insertMember(first, "Gustavo", "Zzsosa Bianchi", 894, true);
        int inGroupTwo = insertMember(second, "Tomás", "Zzbianchi Ferreyra", 1411, true);
        insertMember(null, "Suelto", "Zzbianchi", 1500, true);
        for (int memberId : new int[] {inGroupOne, otherInGroupOne, inGroupTwo}) {
            jdbc.update("""
                    INSERT INTO member_guardians (member_id, guardian_person_id, is_primary) VALUES (?, ?, true)
                    """, memberId, guardianId);
        }

        search("guardianPersonId=" + guardianId)
                .andExpect(jsonPath("$[*].id", contains(second, first)));
    }

    @Test
    void search_withoutText_returnsNothing() throws Exception {
        search("search=").andExpect(jsonPath("$", hasSize(0)));
    }

    private ResultActions search(String query) throws Exception {
        return mvc.perform(get(URL + "?" + query).session(session));
    }

    private int insertGroup(String name, boolean active) {
        return jdbc.queryForObject("INSERT INTO family_groups (name, is_active) VALUES (?, ?) RETURNING id",
                Integer.class, name, active);
    }

    private int insertMember(Integer groupId, String firstName, String lastName, int memberNumber, boolean active) {
        int personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES (?, ?) RETURNING id", Integer.class,
                firstName, lastName);
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on,
                                     family_group_id)
                VALUES (?, ?, ?, ?::member_status, DATE '2020-01-01', ?, ?) RETURNING id
                """, Integer.class, personId, memberNumber, categoryId,
                active ? "ACTIVE" : "INACTIVE", active ? null : java.sql.Date.valueOf("2024-01-01"), groupId);
    }

    private MockHttpSession login(String email, String role) throws Exception {
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?) RETURNING id", Integer.class, role);
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, personId, email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .cookie(xsrf)
                        .header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
