package ar.org.centroblancoynegro.gestion.members;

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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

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
 * US-3: ver la ficha de un socio. Corre contra la base de tests con el reloj
 * fijo en el 10/09/2026 a las 23:30 de Argentina, cuando en UTC ya es 11/09.
 * Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MemberProfileIntegrationTests.FixedClock.class)
class MemberProfileIntegrationTests {

    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 9, 10, 23, 30, 0, 0, ClockConfig.CLUB_ZONE);

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW.toInstant(), ClockConfig.CLUB_ZONE);
        }
    }

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/members/";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private int categoryId;
    private int nextNumber = 900001;

    @BeforeEach
    void setUp() {
        categoryId = insertCategory("Categoría ficha", true);
    }

    @Test
    void profile_returnsPersonalAndMemberData() throws Exception {
        int personId = jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_type, document_number, birth_date, email, phone,
                                    address)
                VALUES ('Marcelo Fabián', 'Zzsosa', 'LE', '990249057', DATE '1975-08-12', 'marcelo@correo.com',
                        '351 415-2280', 'Belgrano 1447') RETURNING id
                """, Integer.class);
        int id = insertMember(personId, 901156, categoryId, null, null);

        profile(id, login("STAFF"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"id": %d, "memberNumber": 901156, "status": "ACTIVE", "joinedOn": "2016-04-03",
                         "leftOn": null, "isMinor": false,
                         "person": {"id": %d, "firstName": "Marcelo Fabián", "lastName": "Zzsosa",
                                    "documentType": "LE", "documentNumber": "990249057",
                                    "birthDate": "1975-08-12", "email": "marcelo@correo.com",
                                    "phone": "351 415-2280", "address": "Belgrano 1447"},
                         "category": {"id": %d, "name": "Categoría ficha", "isActive": true},
                         "familyGroup": null}
                        """.formatted(id, personId, categoryId),
                        JsonCompareMode.STRICT));
    }

    @Test
    void profile_missingOptionalData_isNull() throws Exception {
        int personId = jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_type) VALUES ('Ana', 'Zzsosa', NULL) RETURNING id
                """, Integer.class);

        profile(insertMember(personId, 901156, categoryId, null, null), login("ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isMinor").value(false))
                .andExpect(content().json("""
                        {"person": {"documentType": null, "documentNumber": null, "birthDate": null,
                                    "email": null, "phone": null, "address": null}}
                        """));
    }

    @Test
    void profile_inactiveMemberWithInactiveCategory_showsBoth() throws Exception {
        int retired = insertCategory("Categoría vieja", false);
        int id = insertMember(insertPerson("Marcelo", "Zzsosa", null), 901156, retired,
                LocalDate.of(2026, 6, 30), null);

        profile(id, login("STAFF"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"))
                .andExpect(jsonPath("$.leftOn").value("2026-06-30"))
                .andExpect(jsonPath("$.category.name").value("Categoría vieja"))
                .andExpect(jsonPath("$.category.isActive").value(false));
    }

    /** Cumple 18 el 11/09: en UTC ya es mayor, en Argentina todavía no. */
    @Test
    void profile_isMinor_usesTodayInArgentina() throws Exception {
        MockHttpSession session = login("STAFF");
        int tomorrow = insertMember(insertPerson("Menor", "Zzsosa", LocalDate.of(2008, 9, 11)));
        int today = insertMember(insertPerson("Mayor", "Zzsosa", LocalDate.of(2008, 9, 10)));

        profile(tomorrow, session).andExpect(jsonPath("$.isMinor").value(true));
        profile(today, session).andExpect(jsonPath("$.isMinor").value(false));
    }

    @Test
    void profile_familyGroup_listsTheOthers_activeAndInactive_byLastAndFirstName() throws Exception {
        int group = insertGroup("Familia Zzsosa");
        int otherGroup = insertGroup("Familia Zzsosa");
        int self = insertMember(insertPerson("Rodrigo", "Zzsosa", null), 901078, categoryId, null, group);
        int lucia = insertMember(insertPerson("Lucía", "Zzsosa", null), 901001, categoryId, null, group);
        insertMember(insertPerson("Ángel", "Zzsosa", null), 901079, categoryId, null, group);
        insertMember(insertPerson("Héctor", "Zzbianchi", null), 901612, categoryId, LocalDate.of(2024, 1, 1), group);
        insertMember(insertPerson("Ajeno", "Zzsosa", null), 901700, categoryId, null, otherGroup);
        jdbc.update("UPDATE people SET document_number = '990468701' WHERE id = (SELECT person_id FROM members WHERE id = ?)",
                lucia);

        profile(self, login("STAFF"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.familyGroup.id").value(group))
                .andExpect(jsonPath("$.familyGroup.name").value("Familia Zzsosa"))
                .andExpect(jsonPath("$.familyGroup.members[*].firstName", contains("Héctor", "Ángel", "Lucía")))
                .andExpect(jsonPath("$.familyGroup.members[0].status").value("INACTIVE"))
                .andExpect(jsonPath("$.familyGroup.members[0].documentNumber").value((Object) null))
                .andExpect(jsonPath("$.familyGroup.members[2].id").value(lucia))
                .andExpect(jsonPath("$.familyGroup.members[2].memberNumber").value(901001))
                .andExpect(jsonPath("$.familyGroup.members[2].lastName").value("Zzsosa"))
                .andExpect(jsonPath("$.familyGroup.members[2].documentNumber").value("990468701"))
                .andExpect(jsonPath("$.familyGroup.members[2].status").value("ACTIVE"));
    }

    @Test
    void profile_aloneInTheGroup_hasNoOtherMembers() throws Exception {
        int group = insertGroup("Familia Zzsola");
        int id = insertMember(insertPerson("Sola", "Zzsola", null), 901078, categoryId, null, group);

        profile(id, login("STAFF"))
                .andExpect(jsonPath("$.familyGroup.name").value("Familia Zzsola"))
                .andExpect(jsonPath("$.familyGroup.members", hasSize(0)));
    }

    @Test
    void profile_unknownMember_isNotFound() throws Exception {
        profile(Integer.MAX_VALUE, login("STAFF"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "ACCOUNTANT", "COLLECTOR"})
    void profile_otherRoles_areForbidden(String role) throws Exception {
        int id = insertMember(insertPerson("Marcelo", "Zzsosa", null));

        profile(id, login(role))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void profile_withoutSession_isUnauthenticated() throws Exception {
        mvc.perform(get(URL + 1))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ---- Datos de prueba -----------------------------------------------------

    private ResultActions profile(int id, MockHttpSession session) throws Exception {
        return mvc.perform(get(URL + id).session(session));
    }

    private int insertCategory(String name, boolean active) {
        return jdbc.queryForObject("INSERT INTO member_categories (name, is_active) VALUES (?, ?) RETURNING id",
                Integer.class, name, active);
    }

    private int insertGroup(String name) {
        return jdbc.queryForObject("INSERT INTO family_groups (name) VALUES (?) RETURNING id", Integer.class, name);
    }

    private int insertPerson(String firstName, String lastName, LocalDate birthDate) {
        return jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name, birth_date) VALUES (?, ?, ?) RETURNING id",
                Integer.class, firstName, lastName, birthDate);
    }

    private int insertMember(int personId) {
        return insertMember(personId, nextNumber++, categoryId, null, null);
    }

    private int insertMember(int personId, int memberNumber, int category, LocalDate leftOn, Integer groupId) {
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on,
                                     family_group_id)
                VALUES (?, ?, ?, ?::member_status, DATE '2016-04-03', ?, ?) RETURNING id
                """, Integer.class, personId, memberNumber, category, leftOn == null ? "ACTIVE" : "INACTIVE",
                leftOn, groupId);
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "ficha." + role.toLowerCase() + "@test.com";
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
