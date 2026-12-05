package ar.org.centroblancoynegro.gestion.users;

import jakarta.persistence.EntityManager;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-96: administrar usuarios y roles. Corre contra la base de tests; cada test
 * se deshace al terminar. Los correos de prueba terminan en {@code @us96.test}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserIntegrationTests {

    private static final Instant NOW = Instant.parse("2026-03-10T15:30:00Z");
    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/users";

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JsonMapper jsonMapper;

    /** El pedido corre dentro de la transacción del test: hay que bajar los cambios antes de leer con SQL. */
    @Autowired
    EntityManager entityManager;

    private record Login(MockHttpSession session, Cookie xsrf) {
    }

    private int adminId;
    private Login admin;

    @BeforeEach
    void setUp() throws Exception {
        adminId = insertUser("María", "Gauna", "maria.gauna@us96.test", PASSWORD, true, "ADMIN");
        admin = login("maria.gauna@us96.test");
    }

    // ---- Ver -------------------------------------------------------------

    @Test
    void list_showsEveryUser_withRolesStatusAndLastLogin() throws Exception {
        int personId = insertPerson("Carlos", "Ibáñez", "25873106");
        int memberId = insertMember(personId, 91173);
        int carlos = insertUserFor(personId, "carlos.ibanez@us96.test", PASSWORD, true, "COLLECTOR", "STAFF");
        insertCollector(personId);
        jdbc.update("UPDATE users SET last_login_at = ? WHERE id = ?",
                Timestamp.from(Instant.parse("2026-03-09T21:05:00Z")), carlos);
        int jorge = insertUser("Jorge", "Almada", "jorge.almada@us96.test", PASSWORD, false, "STAFF");

        JsonNode list = json(mvc.perform(get(URL).session(admin.session()))
                .andExpect(status().isOk())
                .andReturn());

        JsonNode c = byId(list, carlos);
        assertThat(c.get("email").asString()).isEqualTo("carlos.ibanez@us96.test");
        assertThat(texts(c.get("roles"))).containsExactly("STAFF", "COLLECTOR");
        assertThat(c.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(c.get("lockedUntil").isNull()).isTrue();
        assertThat(Instant.parse(c.get("lastLoginAt").asString())).isEqualTo(Instant.parse("2026-03-09T21:05:00Z"));
        assertThat(c.get("person").get("id").asInt()).isEqualTo(personId);
        assertThat(c.get("person").get("firstName").asString()).isEqualTo("Carlos");
        assertThat(c.get("person").get("lastName").asString()).isEqualTo("Ibáñez");
        assertThat(c.get("person").get("documentType").asString()).isEqualTo("DNI");
        assertThat(c.get("person").get("documentNumber").asString()).isEqualTo("25873106");
        assertThat(c.get("person").get("member").get("id").asInt()).isEqualTo(memberId);
        assertThat(c.get("person").get("member").get("memberNumber").asInt()).isEqualTo(91173);
        assertThat(c.get("person").get("member").get("status").asString()).isEqualTo("ACTIVE");
        assertThat(c.get("person").get("isCollector").asBoolean()).isTrue();

        JsonNode j = byId(list, jorge);
        assertThat(j.get("status").asString()).isEqualTo("INACTIVE");
        assertThat(j.get("lastLoginAt").isNull()).isTrue();
        assertThat(j.get("person").get("member").isNull()).isTrue();
        assertThat(j.get("person").get("isCollector").asBoolean()).isFalse();
    }

    @Test
    void status_followsTheOrderInactiveLockedPendingActive() throws Exception {
        Instant later = NOW.plus(Duration.ofMinutes(15));
        int locked = insertUser("A", "Bloqueado", "bloqueado@us96.test", PASSWORD, true, "STAFF");
        lock(locked, later);
        int lockedAndInactive = insertUser("B", "Ambos", "ambos@us96.test", PASSWORD, false, "STAFF");
        lock(lockedAndInactive, later);
        int lockedWithoutPassword = insertUser("C", "Nuevo", "nuevo@us96.test", null, true, "STAFF");
        lock(lockedWithoutPassword, later);
        int pending = insertUser("D", "Pendiente", "pendiente@us96.test", null, true, "STAFF");
        int lockExpired = insertUser("E", "Vencido", "vencido@us96.test", PASSWORD, true, "STAFF");
        lock(lockExpired, NOW.minusSeconds(1));

        JsonNode list = json(mvc.perform(get(URL).session(admin.session())).andReturn());

        assertThat(byId(list, locked).get("status").asString()).isEqualTo("LOCKED");
        assertThat(Instant.parse(byId(list, locked).get("lockedUntil").asString())).isEqualTo(later);
        assertThat(byId(list, lockedAndInactive).get("status").asString()).isEqualTo("INACTIVE");
        assertThat(byId(list, lockedWithoutPassword).get("status").asString()).isEqualTo("LOCKED");
        assertThat(byId(list, pending).get("status").asString()).isEqualTo("PENDING");
        assertThat(byId(list, lockExpired).get("status").asString()).isEqualTo("ACTIVE");
    }

    // ---- Alta ------------------------------------------------------------

    @Test
    void create_forARegisteredPerson_createsTheUserWithoutPassword_andQueuesTheInvitation() throws Exception {
        int personId = insertPerson("Lucía", "Ferreyra", "38402915");

        MvcResult result = create(createBody(personId, null, "Lucia.Ferreyra@us96.test", "STAFF", "COLLECTOR"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("Lucia.Ferreyra@us96.test"))
                .andExpect(jsonPath("$.roles[0]").value("STAFF"))
                .andExpect(jsonPath("$.roles[1]").value("COLLECTOR"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.lastLoginAt").value((Object) null))
                .andExpect(jsonPath("$.person.id").value(personId))
                .andExpect(jsonPath("$.person.isCollector").value(false))
                .andReturn();
        int id = json(result).get("id").asInt();
        assertThat(result.getResponse().getHeader("Location")).isEqualTo(URL + "/" + id);

        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", id);
        assertThat(row.get("password_hash")).isNull();
        assertThat(row.get("is_active")).isEqualTo(true);
        assertThat(((Timestamp) row.get("password_token_expires")).toInstant()).isEqualTo(NOW.plus(Duration.ofHours(12)));

        Map<String, Object> email = lastEmail("Lucia.Ferreyra@us96.test");
        assertThat(email.get("template")).isEqualTo("INVITATION");
        assertThat(email.get("status")).isEqualTo("PENDING");
        // En la base queda el hash del token; el token viaja en el enlace del correo.
        String token = tokenOf(email);
        assertThat(row.get("password_token")).isEqualTo(PasswordLinks.hash(token));
        assertThat(token).isNotEqualTo(row.get("password_token"));
    }

    @Test
    void create_withANewPerson_createsPersonAndUserTogether() throws Exception {
        String body = """
                {"personId": null,
                 "person": {"firstName": " Rocío ", "lastName": "Benítez", "documentType": null,
                            "documentNumber": "40.118.552"},
                 "email": "rocio.benitez@us96.test", "roles": ["GATEKEEPER"]}
                """;

        MvcResult result = create(body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.person.firstName").value("Rocío"))
                .andExpect(jsonPath("$.person.lastName").value("Benítez"))
                .andExpect(jsonPath("$.person.documentType").value("DNI"))
                .andExpect(jsonPath("$.person.documentNumber").value("40118552"))
                .andExpect(jsonPath("$.person.member").value((Object) null))
                .andExpect(jsonPath("$.roles[0]").value("GATEKEEPER"))
                .andReturn();

        entityManager.flush();
        int personId = json(result).get("person").get("id").asInt();
        assertThat(jdbc.queryForObject("SELECT first_name FROM people WHERE id = ?", String.class, personId))
                .isEqualTo("Rocío");
    }

    @Test
    void create_forAPersonWithUser_isRejected_evenIfTheUserIsInactive() throws Exception {
        int personId = insertPerson("Jorge", "Almada", null);
        int other = insertUserFor(personId, "jorge.almada@us96.test", PASSWORD, false, "STAFF");

        create(createBody(personId, null, "otro@us96.test", "STAFF"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("PERSON_ALREADY_HAS_USER"))
                .andExpect(jsonPath("$.details.user.id").value(other))
                .andExpect(jsonPath("$.details.user.isActive").value(false));
    }

    @Test
    void create_withAnEmailUsedByOtherUser_ignoringCase_isRejected_andTellsWhoUsesIt() throws Exception {
        int julieta = insertUser("Julieta", "Ríos", "julieta.rios@us96.test", PASSWORD, true, "ACCOUNTANT");
        int personId = insertPerson("Lucía", "Ferreyra", null);

        expectDuplicateEmail(create(createBody(personId, null, " JULIETA.Rios@us96.test ", "STAFF")), julieta);
    }

    @Test
    void create_withAnEmailUsedByOtherUser_doesNotCreateTheNewPerson() throws Exception {
        int julieta = insertUser("Julieta", "Ríos", "julieta.rios@us96.test", PASSWORD, true, "ACCOUNTANT");
        String body = """
                {"person": {"firstName": "Zqpersona", "lastName": "Nueva"},
                 "email": "julieta.rios@us96.test", "roles": ["STAFF"]}
                """;

        expectDuplicateEmail(create(body), julieta);

        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM people WHERE first_name = 'Zqpersona'", Integer.class))
                .isZero();
    }

    @Test
    void create_withMissingData_isAValidationError() throws Exception {
        expectValidation(create("""
                {"personId": null, "person": null, "email": " ", "roles": []}
                """), "personId", "email", "roles");
        expectValidation(create("""
                {"person": {"firstName": "", "lastName": " ", "documentType": "OTRO"},
                 "email": "no-es-un-correo", "roles": ["STAFF"]}
                """), "person.firstName", "person.lastName", "person.documentType", "email");
        expectValidation(create(createBody(999_999_999, null, "a@us96.test", "STAFF")), "personId");
    }

    @Test
    void create_onlyOffersTheAssignableRoles() throws Exception {
        int personId = insertPerson("Lucía", "Ferreyra", null);
        for (String role : List.of("MEMBER", "TEACHER", "SUPERUSER")) {
            expectValidation(create(createBody(personId, null, "lucia@us96.test", "STAFF", role)), "roles");
        }
        create(createBody(personId, null, "lucia@us96.test", "ADMIN", "STAFF", "GATEKEEPER", "ACCOUNTANT",
                "COLLECTOR"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles.length()").value(5));
    }

    @Test
    void create_withANewPersonWhoseDocumentExists_isRejected() throws Exception {
        int existing = insertPerson("Rocío", "Benítez", "40118552");

        create("""
                {"person": {"firstName": "Rocío", "lastName": "Benítez", "documentType": "DNI",
                            "documentNumber": "40118552"},
                 "email": "rocio@us96.test", "roles": ["STAFF"]}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"))
                .andExpect(jsonPath("$.details.fields[0]").value("person.documentNumber"))
                .andExpect(jsonPath("$.details.person.id").value(existing));
    }

    // ---- Editar ----------------------------------------------------------

    @Test
    void update_changesTheRoles() throws Exception {
        int carlos = insertUser("Carlos", "Ibáñez", "carlos@us96.test", PASSWORD, true, "COLLECTOR");

        update(carlos, updateBody("carlos@us96.test", "STAFF", "COLLECTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(carlos))
                .andExpect(jsonPath("$.roles[0]").value("STAFF"))
                .andExpect(jsonPath("$.roles[1]").value("COLLECTOR"))
                .andExpect(jsonPath("$.roles.length()").value(2));

        entityManager.flush();
        assertThat(jdbc.queryForList("SELECT r.role::text FROM user_roles r WHERE r.user_id = ? ORDER BY r.role",
                String.class, carlos)).containsExactly("STAFF", "COLLECTOR");
    }

    @Test
    void update_withoutRoles_isAValidationError() throws Exception {
        int carlos = insertUser("Carlos", "Ibáñez", "carlos@us96.test", PASSWORD, true, "COLLECTOR");

        expectValidation(update(carlos, updateBody("carlos@us96.test")), "roles");
        expectValidation(update(carlos, "{\"email\": \"carlos@us96.test\", \"roles\": null}"), "roles");
    }

    @Test
    void changingTheRoles_closesTheUserSessions_andTheNextLoginHasTheNewRoles() throws Exception {
        int carlos = insertUser("Carlos", "Ibáñez", "carlos@us96.test", PASSWORD, true, "COLLECTOR");
        Login phone = login("carlos@us96.test");
        Login computer = login("carlos@us96.test");

        update(carlos, updateBody("carlos@us96.test", "STAFF")).andExpect(status().isOk());

        expectSessionClosed(phone);
        expectSessionClosed(computer);
        Login again = login("carlos@us96.test");
        mvc.perform(get("/api/auth/me").session(again.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("STAFF"))
                .andExpect(jsonPath("$.roles.length()").value(1));
    }

    @Test
    void changingOnlyTheEmail_keepsTheSessionsOpen() throws Exception {
        int carlos = insertUser("Carlos", "Ibáñez", "carlos@us96.test", PASSWORD, true, "COLLECTOR");
        Login phone = login("carlos@us96.test");

        update(carlos, updateBody("carlos.nuevo@us96.test", "COLLECTOR")).andExpect(status().isOk());

        mvc.perform(get("/api/auth/me").session(phone.session())).andExpect(status().isOk());
    }

    @Test
    void changingTheEmail_logsInWithTheNewOne_andNotWithTheOldOne() throws Exception {
        int carlos = insertUser("Carlos", "Ibáñez", "carlos@us96.test", PASSWORD, true, "COLLECTOR");

        update(carlos, updateBody("carlos.ibanez@us96.test", "COLLECTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("carlos.ibanez@us96.test"));
        entityManager.flush();

        loginRequest("carlos.ibanez@us96.test").andExpect(status().isNoContent());
        loginRequest("carlos@us96.test")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
    }

    @Test
    void changingTheEmail_voidsThePendingLink() throws Exception {
        int lucia = insertUser("Lucía", "Ferreyra", "lucia@us96.test", null, true, "STAFF");
        jdbc.update("UPDATE users SET password_token = 'abc', password_token_expires = ? WHERE id = ?",
                Timestamp.from(NOW.plus(Duration.ofHours(5))), lucia);

        update(lucia, updateBody("luferreyra@us96.test", "STAFF")).andExpect(status().isOk());

        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT password_token, password_token_expires FROM users WHERE id = ?", lucia);
        assertThat(row.get("password_token")).isNull();
        assertThat(row.get("password_token_expires")).isNull();
    }

    @Test
    void keepingTheSameEmail_keepsThePendingLink() throws Exception {
        int lucia = insertUser("Lucía", "Ferreyra", "lucia@us96.test", null, true, "STAFF");
        jdbc.update("UPDATE users SET password_token = 'abc', password_token_expires = ? WHERE id = ?",
                Timestamp.from(NOW.plus(Duration.ofHours(5))), lucia);
        entityManager.clear();

        update(lucia, updateBody("lucia@us96.test", "STAFF", "GATEKEEPER")).andExpect(status().isOk());

        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT password_token FROM users WHERE id = ?", String.class, lucia))
                .isEqualTo("abc");
    }

    @Test
    void update_withAnEmailUsedByOtherUser_isRejected() throws Exception {
        int julieta = insertUser("Julieta", "Ríos", "julieta.rios@us96.test", PASSWORD, true, "ACCOUNTANT");
        int carlos = insertUser("Carlos", "Ibáñez", "carlos@us96.test", PASSWORD, true, "COLLECTOR");

        expectDuplicateEmail(update(carlos, updateBody("Julieta.Rios@us96.test", "COLLECTOR")), julieta);
    }

    @Test
    void update_ownUserWithTheEmailInOtherCase_isNotADuplicate() throws Exception {
        int carlos = insertUser("Carlos", "Ibáñez", "carlos@us96.test", PASSWORD, true, "COLLECTOR");

        update(carlos, updateBody("Carlos@us96.test", "COLLECTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("Carlos@us96.test"));
    }

    @Test
    void anAdminCannotRemoveTheirOwnAdminRole() throws Exception {
        update(adminId, updateBody("maria.gauna@us96.test", "STAFF"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANNOT_REMOVE_OWN_ADMIN"))
                .andExpect(jsonPath("$.details").doesNotExist());

        update(adminId, updateBody("maria.gauna@us96.test", "ADMIN", "ACCOUNTANT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[1]").value("ACCOUNTANT"));
    }

    @Test
    void anAdminCanRemoveTheAdminRoleOfOtherUser() throws Exception {
        int other = insertUser("Otro", "Admin", "otro.admin@us96.test", PASSWORD, true, "ADMIN");

        update(other, updateBody("otro.admin@us96.test", "STAFF"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("STAFF"));
    }

    @Test
    void update_ofAnUnknownUser_isNotFound() throws Exception {
        update(999_999_999, updateBody("x@us96.test", "STAFF"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    // ---- Desactivar y reactivar --------------------------------------------

    @Test
    void deactivate_preventsLogin_andClosesTheOpenSessions() throws Exception {
        int jorge = insertUser("Jorge", "Medina", "jorge@us96.test", PASSWORD, true, "GATEKEEPER");
        Login open = login("jorge@us96.test");

        action(jorge, "deactivate")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        expectSessionClosed(open);
        entityManager.flush();
        loginRequest("jorge@us96.test")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("USER_DISABLED"));
    }

    @Test
    void deactivate_keepsTheUserAndThePersonInPlace() throws Exception {
        int personId = insertPerson("Jorge", "Medina", "29187402");
        int jorge = insertUserFor(personId, "jorge@us96.test", PASSWORD, true, "STAFF");

        action(jorge, "deactivate").andExpect(status().isOk());

        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap("SELECT person_id, email FROM users WHERE id = ?", jorge);
        assertThat(row.get("person_id")).isEqualTo(personId);
        assertThat(row.get("email")).isEqualTo("jorge@us96.test");
        assertThat(jdbc.queryForList("SELECT role::text FROM user_roles WHERE user_id = ?", String.class, jorge))
                .containsExactly("STAFF");
    }

    @Test
    void anAdminCannotDeactivateThemselves() throws Exception {
        action(adminId, "deactivate")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANNOT_DEACTIVATE_SELF"));

        mvc.perform(get(URL).session(admin.session())).andExpect(status().isOk());
    }

    @Test
    void reactivate_logsInAgainWithTheSamePassword() throws Exception {
        int jorge = insertUser("Jorge", "Almada", "jorge@us96.test", PASSWORD, false, "STAFF");

        action(jorge, "reactivate")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        entityManager.flush();
        loginRequest("jorge@us96.test").andExpect(status().isNoContent());
    }

    @Test
    void reactivate_aUserWhoNeverSetAPassword_leavesItPending() throws Exception {
        int natalia = insertUser("Natalia", "Correa", "natalia@us96.test", null, false, "STAFF");

        action(natalia, "reactivate")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    // ---- Ayudar a entrar ---------------------------------------------------

    @Test
    void unlock_clearsTheLockAndTheFailedAttempts() throws Exception {
        int jorge = insertUser("Jorge", "Medina", "jorge@us96.test", PASSWORD, true, "GATEKEEPER");
        lock(jorge, NOW.plus(Duration.ofMinutes(15)));
        jdbc.update("UPDATE users SET failed_login_attempts = 5 WHERE id = ?", jorge);

        action(jorge, "unlock")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.lockedUntil").value((Object) null));

        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT failed_login_attempts, locked_until FROM users WHERE id = ?", jorge);
        assertThat(((Number) row.get("failed_login_attempts")).intValue()).isZero();
        assertThat(row.get("locked_until")).isNull();
        loginRequest("jorge@us96.test").andExpect(status().isNoContent());
    }

    @Test
    void sendLink_toAUserWithoutPassword_queuesANewInvitation_andVoidsThePreviousLink() throws Exception {
        int lucia = insertUser("Lucía", "Ferreyra", "lucia@us96.test", null, true, "STAFF");
        jdbc.update("UPDATE users SET password_token = 'anterior', password_token_expires = ? WHERE id = ?",
                Timestamp.from(NOW.plus(Duration.ofHours(1))), lucia);
        entityManager.clear();

        action(lucia, "send-link")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        entityManager.flush();
        Map<String, Object> email = lastEmail("lucia@us96.test");
        assertThat(email.get("template")).isEqualTo("INVITATION");
        assertThat(email.get("status")).isEqualTo("PENDING");
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT password_token, password_token_expires FROM users WHERE id = ?", lucia);
        assertThat(row.get("password_token")).isEqualTo(PasswordLinks.hash(tokenOf(email)));
        assertThat(row.get("password_token")).isNotEqualTo("anterior");
        assertThat(((Timestamp) row.get("password_token_expires")).toInstant()).isEqualTo(NOW.plus(Duration.ofHours(12)));
    }

    @Test
    void sendLink_toAUserWithPassword_queuesAPasswordReset_andThePasswordKeepsWorking() throws Exception {
        int carlos = insertUser("Carlos", "Ibáñez", "carlos@us96.test", PASSWORD, true, "COLLECTOR");
        String hashBefore = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, carlos);

        action(carlos, "send-link")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        entityManager.flush();
        assertThat(lastEmail("carlos@us96.test").get("template")).isEqualTo("PASSWORD_RESET");
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, carlos))
                .isEqualTo(hashBefore);
        loginRequest("carlos@us96.test").andExpect(status().isNoContent());
    }

    @Test
    void sendLink_twice_leavesOnlyTheLastLinkValid() throws Exception {
        int lucia = insertUser("Lucía", "Ferreyra", "lucia@us96.test", null, true, "STAFF");

        action(lucia, "send-link").andExpect(status().isOk());
        entityManager.flush();
        String first = tokenOf(lastEmail("lucia@us96.test"));
        action(lucia, "send-link").andExpect(status().isOk());
        entityManager.flush();
        String second = tokenOf(lastEmail("lucia@us96.test"));

        assertThat(second).isNotEqualTo(first);
        assertThat(jdbc.queryForObject("SELECT password_token FROM users WHERE id = ?", String.class, lucia))
                .isEqualTo(PasswordLinks.hash(second));
    }

    @Test
    void sendLink_toADeactivatedUser_isRejected() throws Exception {
        int jorge = insertUser("Jorge", "Almada", "jorge@us96.test", PASSWORD, false, "STAFF");

        action(jorge, "send-link")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_INACTIVE"));
    }

    // ---- Lo que no toca ----------------------------------------------------

    @Test
    void thereIsNoDelete() throws Exception {
        int jorge = insertUser("Jorge", "Almada", "jorge@us96.test", PASSWORD, true, "STAFF");

        int status = mvc.perform(mutation(delete(URL + "/" + jorge), admin)).andReturn().getResponse().getStatus();
        assertThat(status).isIn(404, 405);
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, jorge)).isEqualTo(1);
    }

    // ---- Buscador de personas ----------------------------------------------

    @Test
    void personSearch_saysIfThePersonIsACollectorAndHasAUser() throws Exception {
        int withUser = insertPerson("Zqjorge", "Almada", null);
        int user = insertUserFor(withUser, "jorge@us96.test", PASSWORD, false, "STAFF");
        int collector = insertPerson("Zqjorge", "Paz", null);
        insertCollector(collector);

        JsonNode results = json(mvc.perform(get("/api/people/search").param("q", "zqjorge")
                        .session(admin.session()))
                .andExpect(status().isOk())
                .andReturn());

        JsonNode almada = byId(results, withUser);
        assertThat(almada.get("user").get("id").asInt()).isEqualTo(user);
        assertThat(almada.get("user").get("isActive").asBoolean()).isFalse();
        assertThat(almada.get("isCollector").asBoolean()).isFalse();
        JsonNode paz = byId(results, collector);
        assertThat(paz.get("user").isNull()).isTrue();
        assertThat(paz.get("isCollector").asBoolean()).isTrue();
    }

    // ---- Permisos ----------------------------------------------------------

    @Test
    void onlyTheAdministratorCanSeeCreateOrEditUsers() throws Exception {
        insertUser("Ana", "Pérez", "ana@us96.test", PASSWORD, true, "STAFF", "ACCOUNTANT", "GATEKEEPER", "COLLECTOR");
        Login staff = login("ana@us96.test");
        int jorge = insertUser("Jorge", "Medina", "jorge@us96.test", PASSWORD, true, "GATEKEEPER");
        int personId = insertPerson("Lucía", "Ferreyra", null);

        expectForbidden(mvc.perform(get(URL).session(staff.session())));
        expectForbidden(mvc.perform(mutation(post(URL), staff)
                .content(createBody(personId, null, "lucia@us96.test", "STAFF"))));
        expectForbidden(mvc.perform(mutation(put(URL + "/" + jorge), staff)
                .content(updateBody("jorge@us96.test", "ADMIN"))));
        for (String action : List.of("deactivate", "reactivate", "unlock", "send-link")) {
            expectForbidden(mvc.perform(mutation(post(URL + "/" + jorge + "/" + action), staff)));
        }
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        mvc.perform(get(URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ---- Ayudas ------------------------------------------------------------

    private ResultActions create(String json) throws Exception {
        return mvc.perform(mutation(post(URL), admin).content(json));
    }

    private ResultActions update(int id, String json) throws Exception {
        return mvc.perform(mutation(put(URL + "/" + id), admin).content(json));
    }

    private ResultActions action(int id, String action) throws Exception {
        return mvc.perform(mutation(post(URL + "/" + id + "/" + action), admin));
    }

    private String createBody(Integer personId, Map<String, Object> person, String email, String... roles) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("personId", personId);
        body.put("person", person);
        body.put("email", email);
        body.put("roles", List.of(roles));
        return jsonMapper.writeValueAsString(body);
    }

    private String updateBody(String email, String... roles) {
        return jsonMapper.writeValueAsString(Map.of("email", email, "roles", List.of(roles)));
    }

    private void expectValidation(ResultActions result, String... fields) throws Exception {
        JsonNode body = json(result.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn());
        assertThat(texts(body.get("details").get("fields"))).containsExactlyInAnyOrder(fields);
    }

    private void expectDuplicateEmail(ResultActions result, int otherUserId) throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"))
                .andExpect(jsonPath("$.details.user.id").value(otherUserId))
                .andExpect(jsonPath("$.details.user.firstName").value("Julieta"))
                .andExpect(jsonPath("$.details.user.lastName").value("Ríos"));
    }

    private void expectForbidden(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private void expectSessionClosed(Login login) throws Exception {
        mvc.perform(get("/api/auth/me").session(login.session()))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private Map<String, Object> lastEmail(String to) {
        return jdbc.queryForMap("SELECT * FROM email_deliveries WHERE to_address = ? ORDER BY id DESC LIMIT 1", to);
    }

    /** El token que viaja en el enlace del correo. */
    private String tokenOf(Map<String, Object> email) {
        String link = jsonMapper.readTree((String) email.get("payload")).get("link").asString();
        assertThat(link).contains("token=");
        return link.substring(link.indexOf("token=") + "token=".length());
    }

    private JsonNode json(MvcResult result) throws Exception {
        return jsonMapper.readTree(result.getResponse().getContentAsString());
    }

    private static JsonNode byId(JsonNode list, int id) {
        for (JsonNode node : list) {
            if (node.get("id").asInt() == id) {
                return node;
            }
        }
        throw new AssertionError("No está el id " + id);
    }

    private static List<String> texts(JsonNode array) {
        return array.valueStream().map(JsonNode::asString).toList();
    }

    private int insertPerson(String firstName, String lastName, String documentNumber) {
        return jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name, document_number) VALUES (?, ?, ?) RETURNING id",
                Integer.class, firstName, lastName, documentNumber);
    }

    private int insertUser(String firstName, String lastName, String email, String password, boolean active,
                           String... roles) {
        return insertUserFor(insertPerson(firstName, lastName, null), email, password, active, roles);
    }

    private int insertUserFor(int personId, String email, String password, boolean active, String... roles) {
        int id = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash, is_active) VALUES (?, ?, ?, ?) RETURNING id",
                Integer.class, personId, email, password == null ? null : passwordEncoder.encode(password), active);
        for (String role : roles) {
            jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", id, role);
        }
        return id;
    }

    private int insertMember(int personId, int memberNumber) {
        Integer categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría US-96') RETURNING id", Integer.class);
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, personId, memberNumber, categoryId);
    }

    private void insertCollector(int personId) {
        Integer accountId = jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES ('Cobranza a rendir US-96 ' || ?, 'TO_SETTLE', (SELECT min(id) FROM accounts)) RETURNING id
                """, Integer.class, personId);
        jdbc.update("INSERT INTO collectors (person_id, financial_account_id) VALUES (?, ?)", personId, accountId);
    }

    private void lock(int userId, Instant until) {
        jdbc.update("UPDATE users SET locked_until = ? WHERE id = ?", Timestamp.from(until), userId);
    }

    private ResultActions loginRequest(String email) throws Exception {
        Cookie anonymousXsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return mvc.perform(post("/api/auth/login")
                .cookie(anonymousXsrf)
                .header("X-XSRF-TOKEN", anonymousXsrf.getValue())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("email", email)
                .param("password", PASSWORD));
    }

    private Login login(String email) throws Exception {
        MvcResult result = loginRequest(email).andExpect(status().isNoContent()).andReturn();
        // Al entrar, Spring borra el token anterior (cookie vacía) y manda uno nuevo: se usa el último.
        Cookie xsrf = Arrays.stream(result.getResponse().getCookies())
                .filter(c -> c.getName().equals("XSRF-TOKEN") && !c.getValue().isEmpty())
                .reduce((first, second) -> second)
                .orElseThrow();
        return new Login((MockHttpSession) result.getRequest().getSession(false), xsrf);
    }

    private MockHttpServletRequestBuilder mutation(MockHttpServletRequestBuilder request, Login login) {
        return request.cookie(login.xsrf()).header("X-XSRF-TOKEN", login.xsrf().getValue())
                .contentType(MediaType.APPLICATION_JSON).session(login.session());
    }
}
