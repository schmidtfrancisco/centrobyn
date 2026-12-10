package ar.org.centroblancoynegro.gestion.people;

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
 * Buscador de personas (US-1): va contra {@code people}, no contra los roles.
 * Los apellidos de prueba empiezan con "Zz" para no cruzarse con otros datos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PersonSearchIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/people/search";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private MockHttpSession session;

    @BeforeEach
    void setUp() throws Exception {
        session = login("socio@test.com", "MEMBER");
    }

    @Test
    void search_byLastNameFirstNameOrDocument_orderedByLastNameAndFirstName() throws Exception {
        insertPerson("Rodrigo", "Zzsosa Bianchi", "48312905", "gabi@correo.com");
        insertPerson("Marcelo", "Zzsosa", "24905771", null);
        insertPerson("Ana", "Zzsosa", "11111111", null);
        insertPerson("Gabriela", "Zzbianchi", "31204660", null);

        search("q=zzsosa")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].firstName", contains("Ana", "Marcelo", "Rodrigo")));
        search("q=Zzsosa marce")
                .andExpect(jsonPath("$[*].firstName", contains("Marcelo")));
        search("q=31.204.660")
                .andExpect(jsonPath("$[*].lastName", contains("Zzbianchi")));
        search("q=3120466")
                .andExpect(jsonPath("$[*].lastName", contains("Zzbianchi")));
    }

    @Test
    void search_ignoresAccentsAndCase() throws Exception {
        insertPerson("María", "Zzfernández", null, null);
        search("q=ZZFERNANDEZ maria").andExpect(jsonPath("$[*].firstName", contains("María")));
    }

    @Test
    void search_returnsAtMost20() throws Exception {
        for (int i = 0; i < 25; i++) {
            insertPerson("Persona " + i, "Zzmuchos", null, null);
        }
        search("q=zzmuchos").andExpect(jsonPath("$", hasSize(20)));
    }

    @Test
    void search_tellsTheRolesOfEachPerson() throws Exception {
        int teacherId = insertPerson("Gabriela", "Zzbianchi", "31204660", null);
        jdbc.update("UPDATE people SET birth_date = DATE '1985-05-09', phone = '351 602-7734' WHERE id = ?",
                teacherId);
        jdbc.update("INSERT INTO teachers (person_id) VALUES (?)", teacherId);
        int memberPersonId = insertPerson("Héctor", "Zzgauna", "14552019", null);
        int categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría búsqueda') RETURNING id", Integer.class);
        int memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, 412, ?, 'INACTIVE', DATE '2020-01-01', DATE '2024-01-01') RETURNING id
                """, Integer.class, memberPersonId, categoryId);
        int guardianPersonId = insertPerson("Nora", "Zzpaz", null, null);
        int activeMemberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 99413, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, insertPerson("Tomás", "Zzpaz", null, null), categoryId);
        jdbc.update("INSERT INTO member_guardians (member_id, guardian_person_id, is_primary) VALUES (?, ?, true)",
                activeMemberId, guardianPersonId);
        // Responsable de un socio dado de baja: ya no es un rol vigente.
        jdbc.update("INSERT INTO member_guardians (member_id, guardian_person_id, is_primary) VALUES (?, ?, true)",
                memberId, teacherId);
        int thirdPersonId = insertPerson("Ramón", "Zzferreyra", null, null);
        int thirdPartyId = jdbc.queryForObject("""
                INSERT INTO third_parties (legal_name, person_id) VALUES ('Ferreyra Servicios', ?) RETURNING id
                """, Integer.class, thirdPersonId);

        search("q=zzbianchi")
                .andExpect(jsonPath("$[0].id").value(teacherId))
                .andExpect(jsonPath("$[0].documentType").value("DNI"))
                .andExpect(jsonPath("$[0].documentNumber").value("31204660"))
                .andExpect(jsonPath("$[0].birthDate").value("1985-05-09"))
                .andExpect(jsonPath("$[0].phone").value("351 602-7734"))
                .andExpect(jsonPath("$[0].isTeacher").value(true))
                .andExpect(jsonPath("$[0].isGuardian").value(false))
                .andExpect(jsonPath("$[0].member").value((Object) null))
                .andExpect(jsonPath("$[0].thirdParty").value((Object) null));
        search("q=zzgauna")
                .andExpect(jsonPath("$[0].isTeacher").value(false))
                .andExpect(jsonPath("$[0].member.id").value(memberId))
                .andExpect(jsonPath("$[0].member.memberNumber").value(412))
                .andExpect(jsonPath("$[0].member.status").value("INACTIVE"));
        search("q=zzpaz nora")
                .andExpect(jsonPath("$[0].id").value(guardianPersonId))
                .andExpect(jsonPath("$[0].isGuardian").value(true));
        search("q=zzferreyra")
                .andExpect(jsonPath("$[0].thirdParty.id").value(thirdPartyId))
                .andExpect(jsonPath("$[0].thirdParty.legalName").value("Ferreyra Servicios"));
    }

    @Test
    void searchByEmail_isAnExactMatchIgnoringCase() throws Exception {
        insertPerson("Laura", "Zzfernández", null, "laura.zz@correo.com");
        insertPerson("Laura", "Zzotra", null, "laura.zz@correo.com.ar");

        search("email=Laura.ZZ@Correo.com")
                .andExpect(jsonPath("$[*].lastName", contains("Zzfernández")));
    }

    @Test
    void search_withoutText_returnsNothing() throws Exception {
        search("q=%20").andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void search_withoutSession_isUnauthenticated() throws Exception {
        mvc.perform(get(URL + "?q=zz"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private ResultActions search(String query) throws Exception {
        return mvc.perform(get(URL + "?" + query).session(session));
    }

    private int insertPerson(String firstName, String lastName, String document, String email) {
        return jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_number, email) VALUES (?, ?, ?, ?) RETURNING id
                """, Integer.class, firstName, lastName, document, email);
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
