package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-19 y US-21: administrar grupos. Corre contra la base de tests; cada test se
 * deshace al terminar. El reloj queda fijo a las 22:00 del club, cuando en UTC
 * ya es el día siguiente.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DisciplineGroupManagementIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/discipline-groups";
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 24);
    private static final List<Integer> ALL_MONTHS = List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);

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

    @Autowired
    ObjectMapper json;

    private MockHttpSession session;
    private int volleyId;
    private int hockeyId;
    private int fullCategoryId;
    private int accountId;
    private int sequence;

    @BeforeEach
    void setUp() throws Exception {
        session = login("STAFF");
        volleyId = insertDiscipline("Vóley", true);
        hockeyId = insertDiscipline("Hockey", true);
        fullCategoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Pleno US-19') RETURNING id", Integer.class);
        jdbc.update("UPDATE club_settings SET special_price_default_category = ?", fullCategoryId);
        accountId = insertAccount("9.1.1", "INCOME", true, true);
    }

    // ---- Alta ------------------------------------------------------------

    @Test
    void create_returnsTheGroup_andGetReturnsTheSame() throws Exception {
        Map<String, Object> body = body();
        body.putAll(Map.of("name", "  Sub-14  ", "minAge", 12, "maxAge", 14, "gender", "FEMALE", "capacity", 16,
                "incomeAccountId", accountId, "billingMonths", List.of(12, 3, 4)));

        ResultActions created = create(body).andExpect(status().isCreated());
        int id = idOf(created);
        created.andExpect(header().string("Location", URL + "/" + id));
        Map<String, Object> discipline = jdbc.queryForMap(
                "SELECT icon, color_hex FROM disciplines WHERE id = ?", volleyId);

        for (ResultActions response : List.of(created, send(get(URL + "/" + id), null))) {
            response
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.discipline.id").value(volleyId))
                    .andExpect(jsonPath("$.discipline.name").value("Vóley"))
                    .andExpect(jsonPath("$.discipline.icon").value(discipline.get("icon")))
                    .andExpect(jsonPath("$.discipline.colorHex").value(discipline.get("color_hex")))
                    .andExpect(jsonPath("$.discipline.isActive").value(true))
                    .andExpect(jsonPath("$.name").value("Sub-14"))
                    .andExpect(jsonPath("$.minAge").value(12))
                    .andExpect(jsonPath("$.maxAge").value(14))
                    .andExpect(jsonPath("$.gender").value("FEMALE"))
                    .andExpect(jsonPath("$.capacity").value(16))
                    .andExpect(jsonPath("$.isActive").value(true))
                    .andExpect(jsonPath("$.incomeAccount.id").value(accountId))
                    .andExpect(jsonPath("$.incomeAccount.numberCode").value("9.1.1"))
                    .andExpect(jsonPath("$.incomeAccount.name").value("Cuenta 9.1.1"))
                    .andExpect(jsonPath("$.billingMonths", contains(3, 4, 12)))
                    .andExpect(jsonPath("$.activeEnrollments").value(0));
        }
    }

    @Test
    void create_withoutTheOptionalData() throws Exception {
        create(body())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.minAge").value(nullValue()))
                .andExpect(jsonPath("$.maxAge").value(nullValue()))
                .andExpect(jsonPath("$.gender").value(nullValue()))
                .andExpect(jsonPath("$.capacity").value(nullValue()))
                .andExpect(jsonPath("$.incomeAccount").value(nullValue()));
    }

    @Test
    void create_addsTheThreeConcepts_andThePriceOnlyToTheGeneral() throws Exception {
        Map<String, Object> body = body();
        body.put("price", 9000.5);
        int id = idOf(create(body).andExpect(status().isCreated()));

        List<Map<String, Object>> concepts = concepts(id);
        assertThat(concepts).hasSize(3).allSatisfy(concept -> assertThat(concept)
                .containsEntry("charge_type", "ACTIVITY").containsEntry("is_active", true));
        assertThat(concepts.get(0)).containsEntry("name", null).containsEntry("is_default", true)
                .containsEntry("member_category_id", null);
        assertThat(concepts.get(1)).containsEntry("name", "Socio pleno").containsEntry("is_default", false)
                .containsEntry("member_category_id", fullCategoryId);
        assertThat(concepts.get(2)).containsEntry("name", "Medio mes").containsEntry("is_default", false)
                .containsEntry("member_category_id", null);

        List<Map<String, Object>> prices = prices(id);
        assertThat(prices).hasSize(1);
        assertThat(prices.getFirst())
                .containsEntry("concept_id", concepts.getFirst().get("id"))
                .containsEntry("amount", new BigDecimal("9000.50"))
                .containsEntry("valid_from", Date.valueOf(TODAY));
    }

    @Test
    void create_withoutPriceIsNotTheSameAsFree() throws Exception {
        int withoutPrice = idOf(create(body()).andExpect(status().isCreated()));
        assertThat(prices(withoutPrice)).isEmpty();

        Map<String, Object> free = body();
        free.putAll(Map.of("name", "Gratis", "price", 0));
        assertThat(prices(idOf(create(free).andExpect(status().isCreated())))).hasSize(1);
    }

    @Test
    void create_invalidData() throws Exception {
        expectInvalid("disciplineId", null);
        expectInvalid("disciplineId", Integer.MAX_VALUE);
        expectInvalid("name", null);
        expectInvalid("name", "   ");
        expectInvalid("name", "x".repeat(61));
        expectInvalid("minAge", -1);
        expectInvalid("maxAge", 121);
        expectInvalid("gender", "OTHER");
        expectInvalid("capacity", 0);
        expectInvalid("capacity", -3);
        expectInvalid("capacity", 32768);
        expectInvalid("incomeAccountId", Integer.MAX_VALUE);
        expectInvalid("price", -0.01);
        expectInvalid("price", 1.234);
        expectInvalid("price", 10_000_000_000L);
        expectInvalid("billingMonths", null);
        expectInvalid("billingMonths", List.of());
        expectInvalid("billingMonths", List.of(0));
        expectInvalid("billingMonths", List.of(13));
        expectInvalid("billingMonths", List.of(3, 3));
        assertThat(groupsCount()).isZero();
    }

    @Test
    void create_invertedAgeRange() throws Exception {
        Map<String, Object> body = body();
        body.putAll(Map.of("minAge", 14, "maxAge", 12));
        expectProblem(create(body), 400, "INVALID_AGE_RANGE").andExpect(jsonPath("$.details").doesNotExist());

        body.put("maxAge", 14);
        create(body).andExpect(status().isCreated());
    }

    @Test
    void create_repeatedName_onlyInTheSameDiscipline() throws Exception {
        create(body()).andExpect(status().isCreated());
        jdbc.update("UPDATE discipline_groups SET is_active = false");

        Map<String, Object> repeated = body();
        repeated.put("name", "SUB-14");
        expectProblem(create(repeated), 409, "DUPLICATE_VALUE")
                .andExpect(jsonPath("$.details.fields", contains("name")));

        repeated.put("disciplineId", hockeyId);
        create(repeated).andExpect(status().isCreated());
    }

    @Test
    void create_inactiveDiscipline() throws Exception {
        Map<String, Object> body = body();
        body.put("disciplineId", insertDiscipline("Bochas", false));
        expectProblem(create(body), 409, "DISCIPLINE_INACTIVE").andExpect(jsonPath("$.details").doesNotExist());
    }

    @ParameterizedTest
    @CsvSource({"INCOME, true, false, INACTIVE", "INCOME, false, true, NOT_POSTABLE",
            "EXPENSE, true, true, NOT_INCOME"})
    void createAndUpdate_accountThatCannotBeUsed(String type, boolean postable, boolean active, String reason)
            throws Exception {
        int id = idOf(create(body()).andExpect(status().isCreated()));
        Map<String, Object> body = body();
        body.putAll(Map.of("name", "Otro", "incomeAccountId", insertAccount("9.2", type, postable, active)));

        expectProblem(create(body), 409, "INVALID_ACCOUNT").andExpect(jsonPath("$.details.reason").value(reason));
        expectProblem(update(id, body), 409, "INVALID_ACCOUNT")
                .andExpect(jsonPath("$.details.reason").value(reason));
    }

    @Test
    void create_withoutAFullMemberCategory() throws Exception {
        jdbc.update("UPDATE club_settings SET special_price_default_category = NULL");
        expectProblem(create(body()), 409, "FULL_MEMBER_CATEGORY_NOT_CONFIGURED")
                .andExpect(jsonPath("$.details.reason").value("NOT_SET"));
        assertThat(groupsCount()).isZero();
    }

    @Test
    void create_withAnInactiveFullMemberCategory() throws Exception {
        jdbc.update("UPDATE member_categories SET is_active = false WHERE id = ?", fullCategoryId);
        expectProblem(create(body()), 409, "FULL_MEMBER_CATEGORY_NOT_CONFIGURED")
                .andExpect(jsonPath("$.details.reason").value("INACTIVE"));
        assertThat(groupsCount()).isZero();
    }

    // ---- Edición ---------------------------------------------------------

    @Test
    void update_changesOnlyTheDataOfTheGroup() throws Exception {
        Map<String, Object> original = body();
        original.putAll(Map.of("price", 9000, "billingMonths", List.of(3, 4)));
        int id = idOf(create(original).andExpect(status().isCreated()));
        List<Map<String, Object>> concepts = concepts(id);
        List<Map<String, Object>> prices = prices(id);

        // Lo que no se edita se ignora aunque venga en el pedido.
        Map<String, Object> changes = body();
        changes.putAll(Map.of("disciplineId", hockeyId, "name", "Sub-16", "minAge", 14, "maxAge", 16,
                "gender", "MALE", "capacity", 20, "incomeAccountId", accountId, "price", 1));
        update(id, changes)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value("Sub-16"))
                .andExpect(jsonPath("$.minAge").value(14))
                .andExpect(jsonPath("$.maxAge").value(16))
                .andExpect(jsonPath("$.gender").value("MALE"))
                .andExpect(jsonPath("$.capacity").value(20))
                .andExpect(jsonPath("$.incomeAccount.id").value(accountId))
                .andExpect(jsonPath("$.discipline.id").value(volleyId))
                .andExpect(jsonPath("$.billingMonths", contains(3, 4)));
        assertThat(concepts(id)).isEqualTo(concepts);
        assertThat(prices(id)).isEqualTo(prices);

        // Los opcionales se pueden volver a vaciar.
        update(id, Map.of("name", "Sub-16"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minAge").value(nullValue()))
                .andExpect(jsonPath("$.gender").value(nullValue()))
                .andExpect(jsonPath("$.capacity").value(nullValue()))
                .andExpect(jsonPath("$.incomeAccount").value(nullValue()));
    }

    @Test
    void update_hasTheSameValidationsAsCreate() throws Exception {
        int id = idOf(create(body()).andExpect(status().isCreated()));
        insertGroup(volleyId, "Mayores");

        expectProblem(update(id, Map.of("name", " ", "capacity", 0)), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("name", "capacity")));
        expectProblem(update(id, Map.of("name", "Sub-14", "minAge", 9, "maxAge", 8)), 400, "INVALID_AGE_RANGE");
        expectProblem(update(id, Map.of("name", "mayores")), 409, "DUPLICATE_VALUE")
                .andExpect(jsonPath("$.details.fields", contains("name")));
        // Su propio nombre no está repetido.
        update(id, Map.of("name", "SUB-14"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("SUB-14"));
    }

    @Test
    void update_doesNotCheckTheDisciplineNorTheFullMemberCategory() throws Exception {
        int id = insertGroup(insertDiscipline("Bochas", false), "Veteranos");
        jdbc.update("UPDATE club_settings SET special_price_default_category = NULL");
        update(id, Map.of("name", "Seniors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discipline.isActive").value(false));
    }

    @Test
    void update_capacityBelowTheEnrollments_isAccepted() throws Exception {
        int id = insertGroup(volleyId, "Sub-14");
        enroll(id, null);
        enroll(id, TODAY.plusDays(1));
        enroll(id, TODAY);
        update(id, Map.of("name", "Sub-14", "capacity", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(1))
                .andExpect(jsonPath("$.activeEnrollments").value(2));
    }

    @Test
    void update_doesNotChangeTheIssuedCharges() throws Exception {
        Map<String, Object> body = body();
        body.put("incomeAccountId", accountId);
        int id = idOf(create(body).andExpect(status().isCreated()));
        long enrollmentId = enroll(id, null);
        issueCharge(id, enrollmentId);

        update(id, Map.of("name", "Sub-15", "incomeAccountId", insertAccount("9.1.2", "INCOME", true, true)))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForMap("SELECT description, income_account_id FROM charges WHERE enrollment_id = ?",
                enrollmentId))
                .containsEntry("description", "Vóley Sub-14 - Septiembre")
                .containsEntry("income_account_id", accountId);
    }

    /** US-22: la ficha de un grupo que ya no está vigente trae lo mismo, y cuenta solo las inscripciones vigentes. */
    @Test
    void get_inactiveGroupOfAnInactiveDiscipline_countsOnlyTheCurrentEnrollments() throws Exception {
        int id = insertGroup(insertDiscipline("Tenis", false), "Mayores");
        jdbc.update("UPDATE discipline_groups SET is_active = false WHERE id = ?", id);
        enroll(id, null);
        enroll(id, TODAY.plusDays(1));
        enroll(id, TODAY);
        enroll(id, TODAY.minusDays(1));

        send(get(URL + "/" + id), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false))
                .andExpect(jsonPath("$.discipline.name").value("Tenis"))
                .andExpect(jsonPath("$.discipline.icon").value("lucide:trophy"))
                .andExpect(jsonPath("$.discipline.isActive").value(false))
                .andExpect(jsonPath("$.billingMonths").isEmpty())
                .andExpect(jsonPath("$.activeEnrollments").value(2));
    }

    @Test
    void groupThatDoesNotExist() throws Exception {
        expectProblem(update(Integer.MAX_VALUE, Map.of("name", "Sub-14")), 404, "GROUP_NOT_FOUND");
        expectProblem(send(get(URL + "/" + Integer.MAX_VALUE), null), 404, "GROUP_NOT_FOUND");
    }

    // ---- Desactivación y reactivación -------------------------------------

    @Test
    void deactivate_emptyGroup() throws Exception {
        int id = insertGroup(volleyId, "Mayores");
        changeStatus(id, "deactivate").andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false))
                .andExpect(jsonPath("$.activeEnrollments").value(0));
        expectProblem(changeStatus(id, "deactivate"), 409, "GROUP_ALREADY_INACTIVE")
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void deactivate_countsOnlyCurrentEnrollments_includingScheduledEnds() throws Exception {
        int id = insertGroup(volleyId, "Mayores");
        enroll(id, null);
        enroll(id, TODAY.plusDays(1));
        enroll(id, TODAY);
        enroll(id, TODAY.minusDays(1));

        expectProblem(changeStatus(id, "deactivate"), 409, "GROUP_HAS_ACTIVE_ENROLLMENTS")
                .andExpect(jsonPath("$.details.activeEnrollments").value(2));
        send(get(URL + "/" + id), null).andExpect(jsonPath("$.isActive").value(true));
    }

    @Test
    void deactivate_andReactivate_preserveClosedEnrollmentsAndGroupData() throws Exception {
        Map<String, Object> body = body();
        body.putAll(Map.of("price", 9000, "capacity", 10, "minAge", 12, "incomeAccountId", accountId));
        int id = idOf(create(body).andExpect(status().isCreated()));
        long enrollmentId = enroll(id, TODAY);
        enroll(id, TODAY.minusDays(1));
        issueCharge(id, enrollmentId);
        jdbc.update("""
                INSERT INTO group_schedules (discipline_group_id, weekday, start_time, end_time)
                VALUES (?, 2, TIME '16:00', TIME '17:30')
                """, id);
        int teacher = jdbc.queryForObject("INSERT INTO teachers (person_id) VALUES (?) RETURNING id",
                Integer.class, insertPerson("Profesor", "Vóley"));
        jdbc.update("INSERT INTO group_teachers (discipline_group_id, teacher_id) VALUES (?, ?)", id, teacher);
        var related = List.of("enrollments", "group_schedules", "group_teachers", "group_billing_months");
        var before = related.stream().map(table -> groupRows(table, id)).toList();
        var pricesBefore = prices(id);
        var chargeBefore = jdbc.queryForMap("SELECT * FROM charges WHERE enrollment_id = ?", enrollmentId);
        var original = send(get(URL + "/" + id), null).andReturn().getResponse().getContentAsString();

        var deactivated = changeStatus(id, "deactivate").andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false))
                .andExpect(jsonPath("$.activeEnrollments").value(0))
                .andReturn().getResponse().getContentAsString();
        send(get(URL + "/" + id), null).andExpect(content().json(deactivated));
        assertThat(related.stream().map(table -> groupRows(table, id)).toList()).isEqualTo(before);
        assertThat(prices(id)).isEqualTo(pricesBefore);
        assertThat(jdbc.queryForMap("SELECT * FROM charges WHERE enrollment_id = ?", enrollmentId))
                .isEqualTo(chargeBefore);

        changeStatus(id, "reactivate").andExpect(status().isOk()).andExpect(content().json(original));
        assertThat(related.stream().map(table -> groupRows(table, id)).toList()).isEqualTo(before);
        assertThat(prices(id)).isEqualTo(pricesBefore);
        expectProblem(changeStatus(id, "reactivate"), 409, "GROUP_ALREADY_ACTIVE");
    }

    @Test
    void deactivate_isBlockedWhenAllEnrollmentsHaveScheduledEnds() throws Exception {
        int id = insertGroup(volleyId, "Mayores");
        enroll(id, TODAY.plusDays(1));

        expectProblem(changeStatus(id, "deactivate"), 409, "GROUP_HAS_ACTIVE_ENROLLMENTS")
                .andExpect(jsonPath("$.details.activeEnrollments").value(1));
    }

    @Test
    void reactivate_underInactiveDiscipline_isRejected() throws Exception {
        int id = insertGroup(insertDiscipline("Bochas", false), "Mayores");
        changeStatus(id, "deactivate").andExpect(status().isOk());
        expectProblem(changeStatus(id, "reactivate"), 409, "DISCIPLINE_INACTIVE")
                .andExpect(jsonPath("$.details").doesNotExist());
        send(get(URL + "/" + id), null).andExpect(jsonPath("$.isActive").value(false));
    }

    @ParameterizedTest
    @CsvSource({"deactivate", "reactivate"})
    void changeStatus_groupNotFound(String action) throws Exception {
        expectProblem(changeStatus(Integer.MAX_VALUE, action), 404, "GROUP_NOT_FOUND");
    }

    // ---- Permisos --------------------------------------------------------

    @Test
    void onlyStaffAndAdmin() throws Exception {
        int id = insertGroup(volleyId, "Mayores");
        for (String role : List.of("ACCOUNTANT", "TEACHER", "MEMBER", "COLLECTOR", "GATEKEEPER")) {
            session = login(role);
            expectProblem(create(body()), 403, "FORBIDDEN");
            expectProblem(update(id, Map.of("name", "Otro")), 403, "FORBIDDEN");
            expectProblem(send(get(URL + "/" + id), null), 403, "FORBIDDEN");
            expectProblem(changeStatus(id, "deactivate"), 403, "FORBIDDEN");
            expectProblem(changeStatus(id, "reactivate"), 403, "FORBIDDEN");
        }
        session = login("ADMIN");
        create(body()).andExpect(status().isCreated());
        update(id, Map.of("name", "Otro")).andExpect(status().isOk());
        changeStatus(id, "deactivate").andExpect(status().isOk());
        changeStatus(id, "reactivate").andExpect(status().isOk());
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        session = new MockHttpSession();
        expectProblem(create(body()), 401, "UNAUTHENTICATED");
        expectProblem(update(1, Map.of("name", "Otro")), 401, "UNAUTHENTICATED");
        expectProblem(send(get(URL + "/1"), null), 401, "UNAUTHENTICATED");
        expectProblem(changeStatus(1, "deactivate"), 401, "UNAUTHENTICATED");
        expectProblem(changeStatus(1, "reactivate"), 401, "UNAUTHENTICATED");
    }

    // ---- Ayudas ----------------------------------------------------------

    /** Alta mínima: vóley, Sub-14, los doce meses. */
    private Map<String, Object> body() {
        return new HashMap<>(Map.of("disciplineId", volleyId, "name", "Sub-14", "billingMonths", ALL_MONTHS));
    }

    private ResultActions create(Map<String, Object> body) throws Exception {
        return send(post(URL), body);
    }

    private ResultActions update(int id, Map<String, Object> body) throws Exception {
        return send(put(URL + "/" + id), body);
    }

    private ResultActions changeStatus(int id, String action) throws Exception {
        return send(post(URL + "/" + id + "/" + action), null);
    }

    private List<Map<String, Object>> groupRows(String table, int id) {
        return jdbc.queryForList("SELECT * FROM " + table + " WHERE discipline_group_id = ? ORDER BY 1, 2", id);
    }

    private void issueCharge(int groupId, long enrollmentId) {
        Integer periodId = jdbc.queryForObject("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (2099, 9, DATE '2099-09-10') RETURNING id
                """, Integer.class);
        jdbc.update("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, enrollment_id,
                                     concept_id, description, amount, income_account_id)
                SELECT ?, m.id, m.person_id, 'ACTIVITY', e.id, ?, 'Vóley Sub-14 - Septiembre', 9000, ?
                FROM enrollments e JOIN members m ON m.id = e.member_id WHERE e.id = ?
                """, periodId, concepts(groupId).getFirst().get("id"), accountId, enrollmentId);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Map<String, Object> body) throws Exception {
        Cookie xsrf = xsrf();
        request.session(session).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private void expectInvalid(String field, Object value) throws Exception {
        Map<String, Object> body = body();
        body.put(field, value);
        expectProblem(create(body), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains(field)));
    }

    private static ResultActions expectProblem(ResultActions response, int status, String code) throws Exception {
        return response
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private int idOf(ResultActions response) throws Exception {
        return json.readTree(response.andReturn().getResponse().getContentAsString()).get("id").asInt();
    }

    private int groupsCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM discipline_groups WHERE discipline_id IN (?, ?)",
                Integer.class, volleyId, hockeyId);
    }

    private List<Map<String, Object>> concepts(int groupId) {
        return jdbc.queryForList("""
                SELECT id, charge_type::text AS charge_type, name, member_category_id, is_default, is_active
                FROM billable_concepts WHERE discipline_group_id = ? ORDER BY id
                """, groupId);
    }

    private List<Map<String, Object>> prices(int groupId) {
        return jdbc.queryForList("""
                SELECT cp.concept_id, cp.amount, cp.valid_from
                FROM concept_prices cp JOIN billable_concepts bc ON bc.id = cp.concept_id
                WHERE bc.discipline_group_id = ?
                """, groupId);
    }

    private Cookie xsrf() throws Exception {
        return mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
    }

    private MockHttpSession login(String role) throws Exception {
        String email = role.toLowerCase() + "@test.com";
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, insertPerson("Usuario", role), email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

        Cookie xsrf = xsrf();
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
                INSERT INTO disciplines (name, icon, is_active) VALUES (?, 'lucide:trophy', ?) RETURNING id
                """, Integer.class, name, active);
    }

    private int insertGroup(int disciplineId, String name) {
        return jdbc.queryForObject("INSERT INTO discipline_groups (discipline_id, name) VALUES (?, ?) RETURNING id",
                Integer.class, disciplineId, name);
    }

    private int insertAccount(String numberCode, String type, boolean postable, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO accounts (number_code, name, account_type, is_postable, is_active)
                VALUES (?, ?, ?::account_type, ?, ?) RETURNING id
                """, Integer.class, numberCode, "Cuenta " + numberCode, type, postable, active);
    }

    /** Inscribe a un socio nuevo; {@code endedOn} nulo: sigue inscripto. */
    private long enroll(int groupId, LocalDate endedOn) {
        sequence++;
        Integer memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE'::member_status, DATE '2026-01-10') RETURNING id
                """, Integer.class, insertPerson("Socio", "US-19 " + sequence), 910_000 + sequence, fullCategoryId);
        return jdbc.queryForObject("""
                INSERT INTO enrollments (member_id, discipline_group_id, enrolled_on, ended_on)
                VALUES (?, ?, DATE '2026-03-01', ?) RETURNING id
                """, Long.class, memberId, groupId, endedOn);
    }
}
