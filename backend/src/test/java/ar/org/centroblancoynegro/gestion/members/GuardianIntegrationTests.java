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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-9: administrar los responsables de un socio menor. Corre contra la base
 * de tests con el reloj fijo en el 09/10/2026 a las 23:30 de Argentina, cuando
 * en UTC ya es 10/10. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(GuardianIntegrationTests.FixedClock.class)
class GuardianIntegrationTests {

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
    private static final LocalDate CHILD = LocalDate.of(2015, 5, 5);
    private static final LocalDate ADULT = LocalDate.of(1980, 3, 3);

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private int categoryId;
    private int nextNumber = 990001;
    private MockHttpSession staff;

    /** Rodrigo, menor, con su madre Gabriela como primaria. */
    private int memberId;
    private int memberPersonId;
    private int motherId;
    private int motherLinkId;

    @BeforeEach
    void setUp() throws Exception {
        categoryId = jdbc.queryForObject("INSERT INTO member_categories (name) VALUES ('Categoría US-9') RETURNING id",
                Integer.class);
        staff = login("STAFF");
        memberPersonId = insertPerson("Rodrigo Emanuel", "Zzsosa Bianchi", "90048312", CHILD, null, null);
        memberId = insertMember(memberPersonId, null);
        motherId = insertPerson("Gabriela Noemí", "Zzbianchi", "90027631", ADULT,
                "gabriela@correo.com", "351 602-7734");
        motherLinkId = insertLink(memberId, motherId, "Madre", true);
    }

    // ---- Listado -----------------------------------------------------------

    @Test
    void list_returnsGuardiansPrimaryFirst_withRolesAndTheMembersTheyAreGuardianOf() throws Exception {
        int fatherId = insertPerson("Marcelo Fabián", "Zzsosa", "90026334", ADULT, "marcelo@correo.com", "351 415");
        int fatherLinkId = insertLink(memberId, fatherId, null, false);
        int sisterPersonId = insertPerson("Lucía Belén", "Zzsosa Bianchi", "90048313", CHILD, null, null);
        int sisterId = insertMember(sisterPersonId, null);
        insertLink(sisterId, motherId, "Madre", true);
        insertMember(motherId, null);
        jdbc.update("INSERT INTO teachers (person_id) VALUES (?)", motherId);

        guardians(staff)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"id": %d, "relationship": "Madre", "isPrimary": true,
                          "person": {"id": %d, "firstName": "Gabriela Noemí", "lastName": "Zzbianchi",
                                     "documentType": "DNI", "documentNumber": "90027631",
                                     "birthDate": "1980-03-03", "email": "gabriela@correo.com",
                                     "phone": "351 602-7734", "address": null},
                          "otherRoles": ["MEMBER", "TEACHER"],
                          "guardianOf": [{"memberId": %d, "firstName": "Lucía Belén", "lastName": "Zzsosa Bianchi"},
                                         {"memberId": %d, "firstName": "Rodrigo Emanuel",
                                          "lastName": "Zzsosa Bianchi"}]},
                         {"id": %d, "relationship": null, "isPrimary": false,
                          "person": {"id": %d, "firstName": "Marcelo Fabián", "lastName": "Zzsosa",
                                     "documentType": "DNI", "documentNumber": "90026334",
                                     "birthDate": "1980-03-03", "email": "marcelo@correo.com",
                                     "phone": "351 415", "address": null},
                          "otherRoles": [],
                          "guardianOf": [{"memberId": %d, "firstName": "Rodrigo Emanuel",
                                          "lastName": "Zzsosa Bianchi"}]}]
                        """.formatted(motherLinkId, motherId, sisterId, memberId, fatherLinkId, fatherId, memberId),
                        JsonCompareMode.STRICT));
    }

    @Test
    void list_unknownMember_isNotFound() throws Exception {
        expectProblem(send(get(url(Integer.MAX_VALUE)), staff, null), 404, "MEMBER_NOT_FOUND");
    }

    // ---- Vincular a alguien que ya existe ----------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"STAFF", "ADMIN"})
    void link_existingPerson_linksWithoutCreatingAPerson(String role) throws Exception {
        int teacherPersonId = insertPerson("Ricardo Alfredo", "Zzsosa", "90023880", ADULT, "ricardo@correo.com",
                "351 111");
        jdbc.update("INSERT INTO teachers (person_id) VALUES (?)", teacherPersonId);
        MockHttpSession session = "STAFF".equals(role) ? staff : login(role);
        int people = count("SELECT count(*) FROM people");

        ResultActions result = link(session, """
                {"personId": %d, "relationship": "  Tío  "}
                """.formatted(teacherPersonId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.relationship").value("Tío"))
                .andExpect(jsonPath("$.isPrimary").value(false))
                .andExpect(jsonPath("$.person.id").value(teacherPersonId))
                .andExpect(jsonPath("$.otherRoles", contains("TEACHER")))
                .andExpect(jsonPath("$.guardianOf[0].memberId").value(memberId));

        int linkId = linkOf(memberId, teacherPersonId);
        result.andExpect(jsonPath("$.id").value(linkId))
                .andExpect(header().string("Location", url(memberId) + "/" + linkId));
        assertThat(count("SELECT count(*) FROM people")).isEqualTo(people);
    }

    @Test
    void link_toAMemberWithoutGuardians_becomesPrimary() throws Exception {
        int orphanId = insertMember(insertPerson("Julián", "Zzperez", "90050001", CHILD, null, null), null);

        send(post(url(orphanId)), staff, "{\"personId\": %d}".formatted(motherId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isPrimary").value(true))
                .andExpect(jsonPath("$.guardianOf", hasSize(2)));
    }

    @Test
    void link_existingPersonWithMissingData_completesItForEveryRole() throws Exception {
        int grandmaId = insertPerson("Norma Beatriz", "Zzsosa", "90014551", null, "norma@correo.com", null);
        insertMember(grandmaId, null);

        link(staff, """
                {"personId": %d, "relationship": "Abuela",
                 "complete": {"birthDate": "1955-02-02", "email": "otro@correo.com", "phone": " 351 999 "}}
                """.formatted(grandmaId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.person.birthDate").value("1955-02-02"))
                .andExpect(jsonPath("$.person.phone").value("351 999"))
                // El mail ya lo tenía: no se cambia.
                .andExpect(jsonPath("$.person.email").value("norma@correo.com"))
                .andExpect(jsonPath("$.otherRoles", contains("MEMBER")));

        assertThat(jdbc.queryForMap("SELECT birth_date, phone, email FROM people WHERE id = ?", grandmaId))
                .containsEntry("birth_date", Date.valueOf("1955-02-02"))
                .containsEntry("phone", "351 999")
                .containsEntry("email", "norma@correo.com");
    }

    @Test
    void link_existingPersonStillMissingData_isRejectedAndNothingChanges() throws Exception {
        int personId = insertPerson("Norma", "Zzsosa", null, null, null, null);

        expectFields(link(staff, "{\"personId\": %d, \"complete\": {\"phone\": \"351\"}}".formatted(personId)),
                400, "VALIDATION_ERROR", "complete.birthDate", "complete.email");
        assertThat(jdbc.queryForObject("SELECT phone FROM people WHERE id = ?", String.class, personId)).isNull();
        assertThat(count("SELECT count(*) FROM member_guardians WHERE guardian_person_id = ?", personId)).isZero();
    }

    @Test
    void link_withNeitherOrBothPersonAndPersonId_isRejected() throws Exception {
        expectFields(link(staff, "{\"relationship\": \"Tía\"}"), 400, "VALIDATION_ERROR", "personId", "person");
        expectFields(link(staff, """
                {"personId": %d, "person": %s}
                """.formatted(motherId, newPerson("90070001", "1980-01-01", "nueva@correo.com"))),
                400, "VALIDATION_ERROR", "personId", "person");
        expectFields(link(staff, "{\"personId\": %d}".formatted(Integer.MAX_VALUE)),
                400, "VALIDATION_ERROR", "personId");
    }

    // ---- Crear una persona nueva -------------------------------------------

    @Test
    void link_newPerson_createsAndLinksInOneOperation() throws Exception {
        link(staff, """
                {"person": {"firstName": " Claudia ", "lastName": "Zzpereyra", "documentType": "DNI",
                            "documentNumber": "90.070.001", "birthDate": "1979-06-14",
                            "email": "claudia@correo.com", "phone": "351 222", "address": "Belgrano 12"},
                 "relationship": "Tía"}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.person.firstName").value("Claudia"))
                .andExpect(jsonPath("$.person.documentNumber").value("90070001"))
                .andExpect(jsonPath("$.person.address").value("Belgrano 12"))
                .andExpect(jsonPath("$.relationship").value("Tía"))
                .andExpect(jsonPath("$.isPrimary").value(false))
                .andExpect(jsonPath("$.otherRoles").isEmpty());

        assertThat(count("""
                SELECT count(*) FROM member_guardians mg JOIN people p ON p.id = mg.guardian_person_id
                WHERE mg.member_id = ? AND p.document_number = '90070001'
                """, memberId)).isEqualTo(1);
    }

    @Test
    void link_newPersonWithoutContactOrBirthDate_isRejected() throws Exception {
        expectFields(link(staff, """
                {"person": {"firstName": "Claudia", "lastName": "Zzpereyra", "documentNumber": "90070001"}}
                """), 400, "VALIDATION_ERROR", "person.birthDate", "person.email", "person.phone");
        assertThat(count("SELECT count(*) FROM people WHERE document_number = '90070001'")).isZero();
    }

    @Test
    void link_newPersonWithARepeatedDocument_offersTheRegisteredPerson() throws Exception {
        link(staff, "{\"person\": %s}".formatted(newPerson("90027631", "1979-06-14", "claudia@correo.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"))
                .andExpect(jsonPath("$.details.fields", contains("person.documentNumber")))
                .andExpect(jsonPath("$.details.person.id").value(motherId))
                .andExpect(jsonPath("$.details.person.firstName").value("Gabriela Noemí"))
                .andExpect(jsonPath("$.details.person.lastName").value("Zzbianchi"));
        assertThat(count("SELECT count(*) FROM people WHERE email = 'claudia@correo.com'")).isZero();
    }

    @Test
    void link_newPersonWithARepeatedEmail_warnsAndCreatesOnlyWhenConfirmed() throws Exception {
        String body = newPerson("90070001", "1979-06-14", "GABRIELA@correo.com");

        link(staff, "{\"person\": %s}".formatted(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POSSIBLE_DUPLICATE_EMAIL"))
                .andExpect(content().json("""
                        {"details": {"person": {"id": %d, "firstName": "Gabriela Noemí", "lastName": "Zzbianchi",
                                                "documentType": "DNI", "documentNumber": "90027631"}}}
                        """.formatted(motherId)));
        assertThat(count("SELECT count(*) FROM people WHERE document_number = '90070001'")).isZero();

        link(staff, "{\"person\": %s, \"allowDuplicateEmail\": true}".formatted(body))
                .andExpect(status().isCreated());
        assertThat(count("SELECT count(*) FROM people WHERE document_number = '90070001'")).isEqualTo(1);
    }

    // ---- Responsable menor de edad, el propio socio, ya vinculado ----------

    @Test
    void link_minorPerson_isRejected() throws Exception {
        int sisterId = insertPerson("Julieta", "Zzsosa", "90050214", CHILD, "julieta@correo.com", "351");
        expectFields(link(staff, "{\"personId\": %d}".formatted(sisterId)),
                400, "GUARDIAN_UNDERAGE", "complete.birthDate");

        int undated = insertPerson("Ezequiel", "Zzsosa", "90049870", null, "eze@correo.com", "351");
        expectFields(link(staff, """
                {"personId": %d, "complete": {"birthDate": "2010-05-12"}}
                """.formatted(undated)), 400, "GUARDIAN_UNDERAGE", "complete.birthDate");
        assertThat(jdbc.queryForObject("SELECT birth_date FROM people WHERE id = ?", Date.class, undated)).isNull();

        expectFields(link(staff, "{\"person\": %s}".formatted(newPerson("90070001", "2010-05-12", "x@correo.com"))),
                400, "GUARDIAN_UNDERAGE", "person.birthDate");
        assertThat(count("SELECT count(*) FROM people WHERE document_number = '90070001'")).isZero();
    }

    /** Cumple 18 el 10/10: en UTC ya es mayor, en Argentina todavía no. */
    @Test
    void link_ageIsCountedWithTodayInArgentina() throws Exception {
        int tomorrow = insertPerson("Mañana", "Zzsosa", "90080001", LocalDate.of(2008, 10, 10), "a@correo.com", "1");
        int today = insertPerson("Hoy", "Zzsosa", "90080002", LocalDate.of(2008, 10, 9), "b@correo.com", "1");

        expectProblem(link(staff, "{\"personId\": %d}".formatted(tomorrow)), 400, "GUARDIAN_UNDERAGE");
        link(staff, "{\"personId\": %d}".formatted(today)).andExpect(status().isCreated());
    }

    @Test
    void link_theMemberHimself_isRejected() throws Exception {
        expectProblem(link(staff, """
                {"personId": %d, "complete": {"email": "r@correo.com", "phone": "351"}}
                """.formatted(memberPersonId)), 409, "GUARDIAN_IS_MEMBER");
    }

    @Test
    void link_someoneAlreadyGuardian_isRejected() throws Exception {
        expectProblem(link(staff, "{\"personId\": %d}".formatted(motherId)), 409, "ALREADY_GUARDIAN");
        assertThat(count("SELECT count(*) FROM member_guardians WHERE member_id = ?", memberId)).isEqualTo(1);
    }

    // ---- Solo para menores, socio dado de baja -----------------------------

    @Test
    void anyChange_onAnAdultMember_isRejected() throws Exception {
        int adultId = insertMember(insertPerson("Adulto", "Zzsosa", "90060001", ADULT, null, null), null);
        int linkId = insertLink(adultId, motherId, "Madre", true);
        int otherId = insertPerson("Otro", "Zzsosa", "90060002", ADULT, "otro@correo.com", "351");
        int otherLinkId = insertLink(adultId, otherId, null, false);

        expectProblem(send(post(url(adultId)), staff, "{\"personId\": %d}".formatted(otherId)),
                409, "MEMBER_NOT_MINOR");
        expectProblem(send(put(url(adultId) + "/" + linkId), staff, updateBody("Gabriela", "90027631", "1980-03-03")),
                409, "MEMBER_NOT_MINOR");
        expectProblem(send(post(url(adultId) + "/" + otherLinkId + "/make-primary"), staff, null),
                409, "MEMBER_NOT_MINOR");
        expectProblem(send(delete(url(adultId) + "/" + otherLinkId), staff, null), 409, "MEMBER_NOT_MINOR");
        // Verlos sí se puede: el vínculo se conserva al cumplir 18.
        send(get(url(adultId)), staff, null).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void inactiveMinorMember_isManagedAnyway() throws Exception {
        int inactiveId = insertMember(insertPerson("Baja", "Zzsosa", "90060003", CHILD, null, null),
                LocalDate.of(2026, 6, 30));
        send(post(url(inactiveId)), staff, "{\"personId\": %d}".formatted(motherId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isPrimary").value(true));
    }

    @Test
    void unknownMemberOrGuardian_isNotFound() throws Exception {
        expectProblem(send(post(url(Integer.MAX_VALUE)), staff, "{\"personId\": %d}".formatted(motherId)),
                404, "MEMBER_NOT_FOUND");
        int otherMemberId = insertMember(insertPerson("Otro", "Zzsosa", "90060004", CHILD, null, null), null);
        int foreignLinkId = insertLink(otherMemberId, motherId, null, true);

        expectProblem(send(put(url(memberId) + "/" + foreignLinkId), staff,
                updateBody("Gabriela", "90027631", "1980-03-03")), 404, "GUARDIAN_NOT_FOUND");
        expectProblem(send(post(url(memberId) + "/" + foreignLinkId + "/make-primary"), staff, null),
                404, "GUARDIAN_NOT_FOUND");
        expectProblem(send(delete(url(memberId) + "/" + Integer.MAX_VALUE), staff, null),
                404, "GUARDIAN_NOT_FOUND");
    }

    // ---- Editar ------------------------------------------------------------

    @Test
    void update_correctsPersonalDataForEveryRole_andTheRelationshipOnlyHere() throws Exception {
        int sisterId = insertMember(insertPerson("Lucía", "Zzsosa Bianchi", "90048313", CHILD, null, null), null);
        int sisterLinkId = insertLink(sisterId, motherId, "Madre", true);

        update(motherLinkId, """
                {"person": {"firstName": "Gabriela", "lastName": "Zzbianchi Ruiz", "documentType": "LC",
                            "documentNumber": "5.555.555", "birthDate": "1981-04-04",
                            "email": "gaby@correo.com", "phone": "351 000", "address": null},
                 "relationship": "Mamá"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(motherLinkId))
                .andExpect(jsonPath("$.relationship").value("Mamá"))
                .andExpect(jsonPath("$.isPrimary").value(true))
                .andExpect(jsonPath("$.person.lastName").value("Zzbianchi Ruiz"))
                .andExpect(jsonPath("$.person.documentType").value("LC"))
                .andExpect(jsonPath("$.person.documentNumber").value("5555555"))
                .andExpect(jsonPath("$.guardianOf", hasSize(2)));

        send(get(url(sisterId)), staff, null)
                .andExpect(jsonPath("$[0].id").value(sisterLinkId))
                .andExpect(jsonPath("$[0].relationship").value("Madre"))
                .andExpect(jsonPath("$[0].person.firstName").value("Gabriela"))
                .andExpect(jsonPath("$[0].person.email").value("gaby@correo.com"));
    }

    @Test
    void update_toADocumentOfAnotherPerson_isRejectedNamingTheHolder() throws Exception {
        int holderId = insertPerson("Claudia Beatriz", "Zzpereyra", "90027632", ADULT, null, null);

        update(motherLinkId, updateBody("Gabriela", "90027632", "1980-03-03"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"))
                .andExpect(jsonPath("$.details.fields", contains("person.documentNumber")))
                .andExpect(jsonPath("$.details.person.id").value(holderId))
                .andExpect(jsonPath("$.details.person.lastName").value("Zzpereyra"));
        assertThat(jdbc.queryForObject("SELECT document_number FROM people WHERE id = ?", String.class, motherId))
                .isEqualTo("90027631");

        // Su propio documento no cuenta como repetido.
        update(motherLinkId, updateBody("Gaby", "90027631", "1980-03-03")).andExpect(status().isOk());
    }

    @Test
    void update_toABirthDateThatMakesHimAMinor_isRejected() throws Exception {
        expectFields(update(motherLinkId, updateBody("Gabriela", "90027631", "2012-01-01")),
                400, "GUARDIAN_UNDERAGE", "person.birthDate");
        expectFields(update(motherLinkId, """
                {"person": {"firstName": "", "lastName": "Zzbianchi", "documentNumber": "90027631",
                            "birthDate": "1980-03-03"}}
                """), 400, "VALIDATION_ERROR", "person.firstName", "person.email", "person.phone");
    }

    // ---- Pasar a primario --------------------------------------------------

    @Test
    void makePrimary_replacesThePreviousOne_andIssuedChargesStayWithHim() throws Exception {
        int fatherId = insertPerson("Marcelo", "Zzsosa", "90026334", ADULT, "marcelo@correo.com", "351");
        int fatherLinkId = insertLink(memberId, fatherId, "Padre", false);
        long chargeId = insertPendingCharge(memberId, motherId);

        send(post(url(memberId) + "/" + fatherLinkId + "/make-primary"), staff, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(fatherLinkId))
                .andExpect(jsonPath("$[0].isPrimary").value(true))
                .andExpect(jsonPath("$[1].id").value(motherLinkId))
                .andExpect(jsonPath("$[1].isPrimary").value(false));

        assertThat(jdbc.queryForObject("SELECT billed_to_person_id FROM charges WHERE id = ?", Integer.class,
                chargeId)).isEqualTo(motherId);
        // Pasar a primario al que ya lo es no cambia nada.
        send(post(url(memberId) + "/" + fatherLinkId + "/make-primary"), staff, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(fatherLinkId));
    }

    // ---- Desvincular -------------------------------------------------------

    @Test
    void unlink_theOnlyGuardian_isRejected() throws Exception {
        expectProblem(send(delete(url(memberId) + "/" + motherLinkId), staff, null), 409, "LAST_GUARDIAN");
        assertThat(count("SELECT count(*) FROM member_guardians WHERE id = ?", motherLinkId)).isEqualTo(1);
    }

    @Test
    void unlink_aSecondaryGuardian_deletesTheLinkButKeepsThePerson() throws Exception {
        int fatherId = insertPerson("Marcelo", "Zzsosa", "90026334", ADULT, "marcelo@correo.com", "351");
        int fatherLinkId = insertLink(memberId, fatherId, "Padre", false);

        send(delete(url(memberId) + "/" + fatherLinkId), staff, null).andExpect(status().isNoContent());

        assertThat(count("SELECT count(*) FROM member_guardians WHERE id = ?", fatherLinkId)).isZero();
        assertThat(count("SELECT count(*) FROM people WHERE id = ?", fatherId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT is_primary FROM member_guardians WHERE id = ?", Boolean.class,
                motherLinkId)).isTrue();
    }

    @Test
    void unlink_thePrimary_requiresChoosingAnotherGuardianOfTheSameMember() throws Exception {
        int fatherId = insertPerson("Marcelo", "Zzsosa", "90026334", ADULT, "marcelo@correo.com", "351");
        int fatherLinkId = insertLink(memberId, fatherId, "Padre", false);
        int otherMemberId = insertMember(insertPerson("Otro", "Zzsosa", "90060004", CHILD, null, null), null);
        int foreignLinkId = insertLink(otherMemberId, fatherId, null, true);

        for (String newPrimary : new String[]{"", "?newPrimaryId=" + motherLinkId, "?newPrimaryId=" + foreignLinkId}) {
            expectFields(send(delete(url(memberId) + "/" + motherLinkId + newPrimary), staff, null),
                    400, "VALIDATION_ERROR", "newPrimaryId");
        }
        assertThat(count("SELECT count(*) FROM member_guardians WHERE member_id = ?", memberId)).isEqualTo(2);

        send(delete(url(memberId) + "/" + motherLinkId + "?newPrimaryId=" + fatherLinkId), staff, null)
                .andExpect(status().isNoContent());
        send(get(url(memberId)), staff, null)
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(fatherLinkId))
                .andExpect(jsonPath("$[0].isPrimary").value(true));
        assertThat(count("SELECT count(*) FROM people WHERE id = ?", motherId)).isEqualTo(1);
    }

    // ---- Permisos ----------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "GATEKEEPER"})
    void otherRoles_areForbidden(String role) throws Exception {
        MockHttpSession session = login(role);
        int fatherId = insertPerson("Marcelo", "Zzsosa", "90026334", ADULT, "marcelo@correo.com", "351");
        int fatherLinkId = insertLink(memberId, fatherId, "Padre", false);

        expectProblem(send(post(url(memberId)), session, "{\"personId\": %d}".formatted(fatherId)),
                403, "FORBIDDEN");
        expectProblem(send(put(url(memberId) + "/" + motherLinkId), session,
                updateBody("Gabriela", "90027631", "1980-03-03")), 403, "FORBIDDEN");
        expectProblem(send(post(url(memberId) + "/" + fatherLinkId + "/make-primary"), session, null),
                403, "FORBIDDEN");
        expectProblem(send(delete(url(memberId) + "/" + fatherLinkId), session, null), 403, "FORBIDDEN");
        assertThat(count("SELECT count(*) FROM member_guardians WHERE member_id = ?", memberId)).isEqualTo(2);
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        expectProblem(mvc.perform(get(url(memberId))), 401, "UNAUTHENTICATED");
    }

    // ---- Auxiliares --------------------------------------------------------

    private static String url(int memberId) {
        return "/api/members/" + memberId + "/guardians";
    }

    private ResultActions guardians(MockHttpSession session) throws Exception {
        return send(get(url(memberId)), session, null);
    }

    private ResultActions link(MockHttpSession session, String body) throws Exception {
        return send(post(url(memberId)), session, body);
    }

    private ResultActions update(int linkId, String body) throws Exception {
        return send(put(url(memberId) + "/" + linkId), staff, body);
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

    private static void expectProblem(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private static void expectFields(ResultActions result, int status, String code, String... fields)
            throws Exception {
        expectProblem(result, status, code);
        result.andExpect(jsonPath("$.details.fields", contains(fields)));
    }

    private static String newPerson(String documentNumber, String birthDate, String email) {
        return """
                {"firstName": "Claudia", "lastName": "Zzpereyra", "documentType": "DNI",
                 "documentNumber": "%s", "birthDate": "%s", "email": "%s", "phone": "351 222"}
                """.formatted(documentNumber, birthDate, email);
    }

    private static String updateBody(String firstName, String documentNumber, String birthDate) {
        return """
                {"person": {"firstName": "%s", "lastName": "Zzbianchi", "documentType": "DNI",
                            "documentNumber": "%s", "birthDate": "%s", "email": "gabriela@correo.com",
                            "phone": "351 602-7734"},
                 "relationship": "Madre"}
                """.formatted(firstName, documentNumber, birthDate);
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us9." + role.toLowerCase() + "@test.com";
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, insertPerson("Usuario", role, null, null, null, null), email,
                passwordEncoder.encode(PASSWORD));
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

    private int insertPerson(String firstName, String lastName, String documentNumber, LocalDate birthDate,
                             String email, String phone) {
        return jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_type, document_number, birth_date, email, phone)
                VALUES (?, ?, CASE WHEN ?::text IS NULL THEN NULL ELSE 'DNI'::document_type END, ?, ?, ?, ?)
                RETURNING id
                """, Integer.class, firstName, lastName, documentNumber, documentNumber,
                birthDate == null ? null : Date.valueOf(birthDate), email, phone);
    }

    private int insertMember(int personId, LocalDate leftOn) {
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, ?, ?, ?::member_status, DATE '2020-01-01', ?) RETURNING id
                """, Integer.class, personId, nextNumber++, categoryId, leftOn == null ? "ACTIVE" : "INACTIVE",
                leftOn == null ? null : Date.valueOf(leftOn));
    }

    private int insertLink(int member, int person, String relationship, boolean primary) {
        return jdbc.queryForObject("""
                INSERT INTO member_guardians (member_id, guardian_person_id, relationship, is_primary)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Integer.class, member, person, relationship, primary);
    }

    private int linkOf(int member, int person) {
        return jdbc.queryForObject("SELECT id FROM member_guardians WHERE member_id = ? AND guardian_person_id = ?",
                Integer.class, member, person);
    }

    /** Un cargo pendiente emitido a nombre de la persona. */
    private long insertPendingCharge(int member, int billedTo) {
        Integer accountId = jdbc.queryForObject("""
                INSERT INTO accounts (number_code, name, account_type, is_postable)
                VALUES ('9.9.9', 'Ingresos US-9', 'INCOME', true) RETURNING id
                """, Integer.class);
        Integer conceptId = jdbc.queryForObject("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES ('US9', 'Cuota US-9', 'OTHER', ?) RETURNING id
                """, Integer.class, accountId);
        Integer periodId = jdbc.queryForObject("""
                INSERT INTO billing_periods (year, month, due_date, status)
                VALUES (2099, 1, DATE '2099-01-10', 'OPEN') RETURNING id
                """, Integer.class);
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id)
                VALUES (?, ?, ?, 'OTHER', ?, 'Cuota US-9', 4500.00, ?) RETURNING id
                """, Long.class, periodId, member, billedTo, conceptId, accountId);
    }

    private int count(String sql, Object... args) {
        Integer count = jdbc.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }
}
