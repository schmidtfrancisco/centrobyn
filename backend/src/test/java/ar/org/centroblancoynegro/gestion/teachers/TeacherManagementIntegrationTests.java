package ar.org.centroblancoynegro.gestion.teachers;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.servlet.http.Cookie;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** US-25: administrar profesores. Corre contra la base de tests; cada test se deshace al terminar. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(TeacherManagementIntegrationTests.FixedClock.class)
class TeacherManagementIntegrationTests {

    /** 23:30 del 09/10 en Argentina: en UTC ya es 10/10. La fecha de negocio es la de Argentina. */
    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 10, 9, 23, 30, 0, 0, ClockConfig.CLUB_ZONE);

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW.toInstant(), ClockConfig.CLUB_ZONE);
        }
    }

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/teachers";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    // ---- Alta --------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"STAFF", "ADMIN"})
    void create_withExistingPerson_registersAnActiveTeacher(String role) throws Exception {
        int personId = insertPerson("Silvina Andrea", "Garay", "29105882");
        insertMember(personId, 99201);

        ResultActions result = create(login(role), """
                { "personId": %d, "person": null, "hiredOn": "2019-03-03",
                  "notes": "  Guardavidas con certificación vigente.  " }
                """.formatted(personId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.hiredOn").value("2019-03-03"))
                .andExpect(jsonPath("$.notes").value("Guardavidas con certificación vigente."))
                .andExpect(jsonPath("$.person.id").value(personId))
                .andExpect(jsonPath("$.person.firstName").value("Silvina Andrea"))
                .andExpect(jsonPath("$.thirdParty").value((Object) null))
                .andExpect(jsonPath("$.otherRoles", contains("MEMBER")));

        int id = teacherOf(personId);
        result.andExpect(jsonPath("$.id").value(id))
                .andExpect(header().string("Location", URL + "/" + id));
        assertThat(jdbc.queryForObject("SELECT is_active FROM teachers WHERE id = ?", Boolean.class, id)).isTrue();
    }

    @Test
    void create_withNewPerson_createsPersonAndTeacherTogether() throws Exception {
        create(login("STAFF"), """
                { "personId": null,
                  "person": { "firstName": " Claudia Beatriz ", "lastName": "Pereyra", "documentType": "DNI",
                              "documentNumber": "27.631.044", "birthDate": "1979-06-14",
                              "email": "claudia@correo.com", "phone": null, "address": "" },
                  "hiredOn": null, "notes": "" }
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.hiredOn").value((Object) null))
                .andExpect(jsonPath("$.notes").value((Object) null))
                .andExpect(jsonPath("$.person.firstName").value("Claudia Beatriz"))
                .andExpect(jsonPath("$.person.documentNumber").value("27631044"))
                .andExpect(jsonPath("$.person.birthDate").value("1979-06-14"))
                .andExpect(jsonPath("$.person.address").value((Object) null))
                .andExpect(jsonPath("$.otherRoles").isEmpty());

        Integer personId = jdbc.queryForObject(
                "SELECT id FROM people WHERE document_type = 'DNI' AND document_number = '27631044'", Integer.class);
        assertThat(teacherOf(personId)).isNotNull();
    }

    @Test
    void create_withGuardianOfAMember_isFoundAndRegistered() throws Exception {
        MockHttpSession session = login("STAFF");
        int guardianId = insertPerson("Nora", "Zzlucero", null);
        int memberPersonId = insertPerson("Tomás", "Zzlucero", null);
        int memberId = insertMember(memberPersonId, 99202);
        jdbc.update("INSERT INTO member_guardians (member_id, guardian_person_id, is_primary) VALUES (?, ?, true)",
                memberId, guardianId);

        mvc.perform(get("/api/people/search").param("q", "zzlucero nora").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(guardianId))
                .andExpect(jsonPath("$[0].isGuardian").value(true))
                .andExpect(jsonPath("$[0].isTeacher").value(false));

        create(session, "{\"personId\": %d}".formatted(guardianId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.otherRoles", contains("GUARDIAN")));
    }

    @Test
    void create_personAlreadyTeacher_isRejected() throws Exception {
        int personId = insertPerson("Pablo Daniel", "Gargiulo", "25770413");
        int teacherId = insertTeacher(personId, false);

        create(login("STAFF"), "{\"personId\": %d}".formatted(personId))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.code").value("PERSON_ALREADY_TEACHER"))
                .andExpect(jsonPath("$.details.teacher.id").value(teacherId))
                .andExpect(jsonPath("$.details.teacher.isActive").value(false));
    }

    @Test
    void create_futureHireDate_isRejected_butTodayInArgentinaIsAccepted() throws Exception {
        MockHttpSession session = login("STAFF");
        int personId = insertPerson("Silvina", "Garay", null);

        // En UTC ya es 10/10, pero en el club todavía es 09/10.
        create(session, "{\"personId\": %d, \"hiredOn\": \"2026-10-10\"}".formatted(personId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FUTURE_HIRE_DATE"))
                .andExpect(jsonPath("$.details").doesNotExist());
        assertThat(count("SELECT count(*) FROM teachers WHERE person_id = ?", personId)).isZero();

        create(session, "{\"personId\": %d, \"hiredOn\": \"2026-10-09\"}".formatted(personId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.hiredOn").value("2026-10-09"));
    }

    @Test
    void create_newPersonWithDocumentOfAnother_isRejectedNamingTheHolder() throws Exception {
        int holderId = insertPerson("Claudia Beatriz", "Pereyra", "27631044");

        create(login("STAFF"), """
                { "person": { "firstName": "Claudia", "lastName": "Pereyra", "documentType": "DNI",
                              "documentNumber": "27.631.044", "birthDate": "1979-06-14" } }
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"))
                .andExpect(jsonPath("$.details.fields", contains("person.documentNumber")))
                .andExpect(jsonPath("$.details.person.id").value(holderId))
                .andExpect(jsonPath("$.details.person.firstName").value("Claudia Beatriz"))
                .andExpect(jsonPath("$.details.person.lastName").value("Pereyra"));
        assertThat(count("SELECT count(*) FROM people WHERE last_name = 'Pereyra'")).isEqualTo(1);
    }

    @Test
    void create_newPersonWithMissingOrInvalidData_isAValidationError() throws Exception {
        create(login("STAFF"), """
                { "person": { "firstName": " ", "lastName": "Pereyra", "documentType": "XX",
                              "documentNumber": "", "birthDate": "2026-10-10", "email": "sin-arroba" } }
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder("person.firstName",
                        "person.documentType", "person.documentNumber", "person.birthDate", "person.email")));
    }

    @Test
    void create_withBothOrNeitherPersonOrUnknownPerson_isAValidationError() throws Exception {
        MockHttpSession session = login("STAFF");
        int personId = insertPerson("Silvina", "Garay", null);
        String person = """
                { "firstName": "Ana", "lastName": "Paz", "documentNumber": "40111222", "birthDate": "2000-01-01" }
                """;

        create(session, "{\"personId\": %d, \"person\": %s}".formatted(personId, person))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder("personId", "person")));
        create(session, "{\"hiredOn\": \"2020-01-01\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder("personId", "person")));
        create(session, "{\"personId\": %d}".formatted(Integer.MAX_VALUE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.fields", contains("personId")));
        assertThat(count("SELECT count(*) FROM teachers WHERE person_id = ?", personId)).isZero();
    }

    // ---- Edición -----------------------------------------------------------

    @Test
    void update_changesTeacherAndPersonalData_forEveryRoleOfThePerson() throws Exception {
        int personId = insertPerson("Mariano", "Vilalba", "31442087");
        int memberId = insertMember(personId, 99203);
        int id = insertTeacher(personId, true);

        update(login("STAFF"), id, """
                { "person": { "firstName": "Mariano Andrés", "lastName": "Villalba", "documentType": "PASSPORT",
                              "documentNumber": "aab123456", "birthDate": "1985-05-22",
                              "email": "mariano@correo.com.ar", "phone": "351 15 618-4402",
                              "address": "Av. Colón 2310" },
                  "hiredOn": "2021-03-01", "notes": "Disponible martes y jueves." }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.hiredOn").value("2021-03-01"))
                .andExpect(jsonPath("$.notes").value("Disponible martes y jueves."))
                .andExpect(jsonPath("$.person.lastName").value("Villalba"))
                .andExpect(jsonPath("$.person.documentType").value("PASSPORT"))
                .andExpect(jsonPath("$.person.documentNumber").value("AAB123456"))
                .andExpect(jsonPath("$.otherRoles", contains("MEMBER")));

        // El socio es la misma persona: ve el cambio sin duplicar nada.
        Map<String, Object> member = jdbc.queryForMap("""
                SELECT p.id, p.first_name, p.last_name FROM members m JOIN people p ON p.id = m.person_id
                WHERE m.id = ?
                """, memberId);
        assertThat(member).containsEntry("id", personId)
                .containsEntry("first_name", "Mariano Andrés")
                .containsEntry("last_name", "Villalba");
    }

    @Test
    void update_canClearOptionalData() throws Exception {
        int personId = insertPerson("Sergio", "Nieto", "20111222");
        int id = jdbc.queryForObject(
                "INSERT INTO teachers (person_id, hired_on, notes) VALUES (?, '2020-01-01', 'Algo') RETURNING id",
                Integer.class, personId);

        update(login("ADMIN"), id, """
                { "person": { "firstName": "Sergio", "lastName": "Nieto", "documentType": "DNI",
                              "documentNumber": "20111222", "birthDate": "1980-01-01" },
                  "hiredOn": null, "notes": "  " }
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hiredOn").value((Object) null))
                .andExpect(jsonPath("$.notes").value((Object) null))
                .andExpect(jsonPath("$.person.email").value((Object) null));
    }

    @Test
    void update_keepingItsOwnDocument_isNotADuplicate() throws Exception {
        int id = insertTeacher(insertPerson("Sergio", "Nieto", "20111222"), false);

        update(login("STAFF"), id, personBody("20.111.222", "2020-01-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));
    }

    @Test
    void update_documentOfAnotherPerson_isRejectedNamingTheHolder() throws Exception {
        int holderId = insertPerson("Claudia Beatriz", "Pereyra", "27631044");
        int id = insertTeacher(insertPerson("Sergio", "Nieto", "20111222"), true);

        update(login("STAFF"), id, personBody("27631044", null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"))
                .andExpect(jsonPath("$.details.fields", contains("person.documentNumber")))
                .andExpect(jsonPath("$.details.person.id").value(holderId))
                .andExpect(jsonPath("$.details.person.lastName").value("Pereyra"));
        assertThat(jdbc.queryForObject("SELECT document_number FROM people p JOIN teachers t ON t.person_id = p.id "
                + "WHERE t.id = ?", String.class, id)).isEqualTo("20111222");
    }

    @Test
    void update_futureHireDate_isRejected() throws Exception {
        int id = insertTeacher(insertPerson("Sergio", "Nieto", "20111222"), true);

        update(login("STAFF"), id, personBody("20111222", "2026-11-15"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FUTURE_HIRE_DATE"));
    }

    @Test
    void update_missingPersonalData_isAValidationError() throws Exception {
        int id = insertTeacher(insertPerson("Sergio", "Nieto", null), true);

        update(login("STAFF"), id, "{\"person\": {\"firstName\": \"Sergio\", \"lastName\": \"Nieto\"}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields",
                        containsInAnyOrder("person.documentNumber", "person.birthDate")));
        update(login("ADMIN"), id, "{\"hiredOn\": \"2020-01-01\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder("person.firstName",
                        "person.lastName", "person.documentNumber", "person.birthDate")));
    }

    @Test
    void update_unknownTeacher_isNotFound() throws Exception {
        update(login("STAFF"), Integer.MAX_VALUE, personBody("20111222", null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEACHER_NOT_FOUND"));
    }

    // ---- Desactivar y reactivar --------------------------------------------

    @Test
    void deactivate_withoutActiveGroups_keepsRowDataAndInactiveAssignments() throws Exception {
        int personId = insertPerson("Sergio", "Nieto", "20111222");
        insertMember(personId, 99204);
        int id = jdbc.queryForObject(
                "INSERT INTO teachers (person_id, hired_on, notes) VALUES (?, '2020-01-01', 'Nota') RETURNING id",
                Integer.class, personId);
        int activeDiscipline = insertDiscipline("Vóley", true);
        int inactiveDiscipline = insertDiscipline("Hockey", false);
        // Grupo inactivo, y grupo activo de una disciplina inactiva: ninguno es vigente.
        assign(insertGroup(activeDiscipline, "Sub-12 cerrado", false), id, "HEAD");
        assign(insertGroup(inactiveDiscipline, "Mayores", true), id, "ASSISTANT");

        deactivate(login("STAFF"), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.isActive").value(false))
                .andExpect(jsonPath("$.hiredOn").value("2020-01-01"))
                .andExpect(jsonPath("$.notes").value("Nota"))
                .andExpect(jsonPath("$.otherRoles", contains("MEMBER")));

        assertThat(count("SELECT count(*) FROM group_teachers WHERE teacher_id = ?", id)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT status::text FROM members WHERE person_id = ?", String.class,
                personId)).isEqualTo("ACTIVE");
    }

    @Test
    void deactivate_withActiveGroups_isRejectedListingThem() throws Exception {
        int id = insertTeacher(insertPerson("Mariano", "Villalba", null), true);
        int volley = insertDiscipline("Vóley", true);
        int swimming = insertDiscipline("Natación", true);
        int sub14 = insertGroup(volley, "Sub-14 masculino", true);
        int pre = insertGroup(swimming, "Pre-competitivo", true);
        assign(pre, id, "ASSISTANT");
        assign(sub14, id, "HEAD");
        assign(insertGroup(volley, "Viejo", false), id, "HEAD");

        deactivate(login("ADMIN"), id)
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("TEACHER_HAS_ACTIVE_GROUPS"))
                .andExpect(jsonPath("$.details.groups.length()").value(2))
                .andExpect(jsonPath("$.details.groups[0].id").value(sub14))
                .andExpect(jsonPath("$.details.groups[0].name").value("Sub-14 masculino"))
                .andExpect(jsonPath("$.details.groups[0].role").value("HEAD"))
                .andExpect(jsonPath("$.details.groups[0].discipline.id").value(volley))
                .andExpect(jsonPath("$.details.groups[0].discipline.name").value("Vóley"))
                .andExpect(jsonPath("$.details.groups[0].discipline.icon").value("tabler:swimming"))
                .andExpect(jsonPath("$.details.groups[0].discipline.colorHex").value("#17B7D1"))
                .andExpect(jsonPath("$.details.groups[1].id").value(pre))
                .andExpect(jsonPath("$.details.groups[1].role").value("ASSISTANT"))
                .andExpect(jsonPath("$.details.groups[1].discipline.name").value("Natación"));
        assertThat(jdbc.queryForObject("SELECT is_active FROM teachers WHERE id = ?", Boolean.class, id)).isTrue();
    }

    @Test
    void deactivateAndReactivate_inTheSameState_answerOkWithoutChanges() throws Exception {
        MockHttpSession session = login("STAFF");
        int inactive = insertTeacher(insertPerson("Sergio", "Nieto", null), false);
        int active = insertTeacher(insertPerson("Vanina", "Ruiz", null), true);

        deactivate(session, inactive).andExpect(status().isOk()).andExpect(jsonPath("$.isActive").value(false));
        reactivate(session, active).andExpect(status().isOk()).andExpect(jsonPath("$.isActive").value(true));
    }

    @Test
    void reactivate_keepsPreviousAssignments() throws Exception {
        int id = insertTeacher(insertPerson("Sergio", "Nieto", null), false);
        int group = insertGroup(insertDiscipline("Natación", true), "Libre", false);
        assign(group, id, "HEAD");

        reactivate(login("STAFF"), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true));
        assertThat(jdbc.queryForObject("SELECT role::text FROM group_teachers WHERE teacher_id = ?", String.class,
                id)).isEqualTo("HEAD");
    }

    @Test
    void deactivateAndReactivate_unknownTeacher_isNotFound() throws Exception {
        MockHttpSession session = login("STAFF");
        deactivate(session, Integer.MAX_VALUE).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEACHER_NOT_FOUND"));
        reactivate(session, Integer.MAX_VALUE).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEACHER_NOT_FOUND"));
    }

    // ---- Otros roles en la ficha -------------------------------------------

    @Test
    void profile_listsOnlyTheCurrentOtherRoles_inOrder() throws Exception {
        int personId = insertPerson("Mariano", "Villalba", null);
        int id = insertTeacher(personId, true);
        insertCollector(personId);
        jdbc.update("INSERT INTO third_parties (legal_name, person_id) VALUES ('Villalba', ?)", personId);
        int memberId = insertMember(insertPerson("Lucía", "Villalba", null), 99205);
        jdbc.update("INSERT INTO member_guardians (member_id, guardian_person_id, is_primary) VALUES (?, ?, true)",
                memberId, personId);
        insertMember(personId, 99206);

        mvc.perform(get(URL + "/" + id).session(login("STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otherRoles", contains("MEMBER", "GUARDIAN", "THIRD_PARTY", "COLLECTOR")));
    }

    // ---- Permisos ----------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "ACCOUNTANT", "COLLECTOR"})
    void writes_otherRoles_areForbidden(String role) throws Exception {
        MockHttpSession session = login(role);
        int personId = insertPerson("Vanina", "Ruiz", null);
        int id = insertTeacher(insertPerson("Sergio", "Nieto", null), true);

        expectForbidden(create(session, "{\"personId\": %d}".formatted(personId)));
        expectForbidden(update(session, id, personBody("20111222", null)));
        expectForbidden(deactivate(session, id));
        expectForbidden(reactivate(session, id));
        assertThat(count("SELECT count(*) FROM teachers WHERE person_id = ?", personId)).isZero();
    }

    @Test
    void writes_withoutSession_areUnauthenticated() throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        mvc.perform(post(URL).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(post(URL + "/1/deactivate").cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ---- Ayudas ----------------------------------------------------------

    private ResultActions create(MockHttpSession session, String body) throws Exception {
        return send(post(URL), session, body);
    }

    private ResultActions update(MockHttpSession session, int id, String body) throws Exception {
        return send(put(URL + "/" + id), session, body);
    }

    private ResultActions deactivate(MockHttpSession session, int id) throws Exception {
        return send(post(URL + "/" + id + "/deactivate"), session, null);
    }

    private ResultActions reactivate(MockHttpSession session, int id) throws Exception {
        return send(post(URL + "/" + id + "/reactivate"), session, null);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, MockHttpSession session, String body)
            throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/me").session(session)).andReturn().getResponse()
                .getCookie("XSRF-TOKEN");
        request.session(session);
        if (xsrf != null) {
            request.cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue());
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private static void expectForbidden(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private static String personBody(String documentNumber, String hiredOn) {
        return """
                { "person": { "firstName": "Sergio", "lastName": "Nieto", "documentType": "DNI",
                              "documentNumber": "%s", "birthDate": "1980-01-01" },
                  "hiredOn": %s }
                """.formatted(documentNumber, hiredOn == null ? "null" : "\"" + hiredOn + "\"");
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

    private int insertPerson(String firstName, String lastName, String documentNumber) {
        return jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_type, document_number)
                VALUES (?, ?, CASE WHEN ?::text IS NULL THEN NULL ELSE 'DNI'::document_type END, ?) RETURNING id
                """, Integer.class, firstName, lastName, documentNumber, documentNumber);
    }

    private int insertTeacher(int personId, boolean active) {
        return jdbc.queryForObject("INSERT INTO teachers (person_id, is_active) VALUES (?, ?) RETURNING id",
                Integer.class, personId, active);
    }

    private Integer teacherOf(int personId) {
        return jdbc.queryForObject("SELECT id FROM teachers WHERE person_id = ?", Integer.class, personId);
    }

    private int insertMember(int personId, int memberNumber) {
        Integer categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría US-25 ' || ?) RETURNING id", Integer.class,
                memberNumber);
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, personId, memberNumber, categoryId);
    }

    private void insertCollector(int personId) {
        Integer accountId = jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES ('Cobranza a rendir US-25 ' || ?, 'TO_SETTLE', (SELECT min(id) FROM accounts)) RETURNING id
                """, Integer.class, personId);
        jdbc.update("INSERT INTO collectors (person_id, financial_account_id) VALUES (?, ?)", personId, accountId);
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

    private int count(String sql, Object... args) {
        Integer count = jdbc.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }
}
