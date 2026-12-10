package ar.org.centroblancoynegro.gestion.teachers;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** US-26: ver la ficha de un profesor. Corre contra la base de tests; cada test se deshace al terminar. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TeacherProfileIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/teachers/";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @ParameterizedTest
    @ValueSource(strings = {"STAFF", "ADMIN"})
    void profile_returnsPersonalAndTeacherData(String role) throws Exception {
        int personId = insertFullPerson();
        int id = jdbc.queryForObject("""
                INSERT INTO teachers (person_id, hired_on, notes)
                VALUES (?, '2021-03-01', 'Guardavidas hasta 12/2027.') RETURNING id
                """, Integer.class, personId);
        int thirdPartyId = insertThirdParty(personId, true);

        profile(id, login(role))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "id": %d, "isActive": true, "hiredOn": "2021-03-01",
                          "notes": "Guardavidas hasta 12/2027.",
                          "person": {
                            "id": %d, "firstName": "Mariano Andrés", "lastName": "Villalba",
                            "documentType": "DNI", "documentNumber": "99442087", "birthDate": "1985-05-22",
                            "email": "mariano@correo.com.ar", "phone": "351 15 618-4402",
                            "address": "Av. Colón 2310"
                          },
                          "thirdParty": { "id": %d, "legalName": "Villalba Mariano", "isActive": true },
                          "otherRoles": ["THIRD_PARTY"]
                        }
                        """.formatted(id, personId, thirdPartyId), JsonCompareMode.STRICT));
    }

    @Test
    void profile_missingOptionalData_isNull() throws Exception {
        int personId = insertPerson("Sofía", "Mordini");
        int id = insertTeacher(personId, true);
        // El tercero de otra persona no es el suyo.
        insertThirdParty(insertPerson("Vanina", "Ruiz"), true);

        profile(id, login("STAFF"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "id": %d, "isActive": true, "hiredOn": null, "notes": null,
                          "person": {
                            "id": %d, "firstName": "Sofía", "lastName": "Mordini",
                            "documentType": null, "documentNumber": null, "birthDate": null,
                            "email": null, "phone": null, "address": null
                          },
                          "thirdParty": null,
                          "otherRoles": []
                        }
                        """.formatted(id, personId), JsonCompareMode.STRICT));
    }

    @Test
    void profile_inactiveTeacherAndThirdParty_areShown() throws Exception {
        int personId = insertPerson("Sergio", "Nieto");
        int id = insertTeacher(personId, false);
        insertThirdParty(personId, false);

        profile(id, login("STAFF"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false))
                .andExpect(jsonPath("$.thirdParty.isActive").value(false))
                // Un tercero inactivo no es un rol vigente.
                .andExpect(jsonPath("$.otherRoles").isEmpty());
    }

    @Test
    void profile_unknownTeacher_isNotFound() throws Exception {
        profile(Integer.MAX_VALUE, login("STAFF"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.code").value("TEACHER_NOT_FOUND"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "ACCOUNTANT", "COLLECTOR"})
    void profile_otherRoles_areForbidden(String role) throws Exception {
        int id = insertTeacher(insertPerson("Vanina", "Ruiz"), true);

        profile(id, login(role))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void profile_withoutSession_isUnauthenticated() throws Exception {
        mvc.perform(get(URL + 1))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ---- Ayudas ----------------------------------------------------------

    private ResultActions profile(int id, MockHttpSession session) throws Exception {
        return mvc.perform(get(URL + id).session(session));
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

    private int insertFullPerson() {
        return jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_type, document_number, birth_date,
                                    email, phone, address)
                VALUES ('Mariano Andrés', 'Villalba', 'DNI', '99442087', '1985-05-22',
                        'mariano@correo.com.ar', '351 15 618-4402', 'Av. Colón 2310')
                RETURNING id
                """, Integer.class);
    }

    private int insertPerson(String firstName, String lastName) {
        return jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name, document_type) VALUES (?, ?, NULL) RETURNING id",
                Integer.class, firstName, lastName);
    }

    private int insertTeacher(int personId, boolean active) {
        return jdbc.queryForObject("INSERT INTO teachers (person_id, is_active) VALUES (?, ?) RETURNING id",
                Integer.class, personId, active);
    }

    private int insertThirdParty(int personId, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO third_parties (legal_name, person_id, is_active)
                VALUES ('Villalba Mariano', ?, ?) RETURNING id
                """, Integer.class, personId, active);
    }
}
