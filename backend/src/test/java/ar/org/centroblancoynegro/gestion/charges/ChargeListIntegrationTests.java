package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-45: ver y buscar cargos emitidos. El reloj está fijo en el 31/08/2093 a las
 * 23:30 de Argentina, cuando en UTC ya es septiembre. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(ChargeListIntegrationTests.FixedClock.class)
class ChargeListIntegrationTests {

    static final ZonedDateTime NOW = ZonedDateTime.of(2093, 8, 31, 23, 30, 0, 0, ClockConfig.CLUB_ZONE);

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW.toInstant(), ClockConfig.CLUB_ZONE);
        }
    }

    private static final String PASSWORD = "Prueba2026";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private int accountId;
    private int activeId;
    private int cadetId;
    private int volleyId;
    private int basketId;
    private int activeFee;
    private int cadetFee;
    private int volleyFee;
    private int volleyHalf;
    private int basketFee;
    private int insurance;
    private int july;
    private int august;
    private int september;
    private int bentancor;
    private int perez;
    private int perezJuan;
    private int memberNumber = 990450;
    private MockHttpSession staff;

    @BeforeEach
    void setUp() throws Exception {
        accountId = jdbc.queryForObject("SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1", Integer.class);
        activeId = insert("INSERT INTO member_categories (name) VALUES ('Activo US-45') RETURNING id");
        cadetId = insert("INSERT INTO member_categories (name) VALUES ('Cadete US-45') RETURNING id");
        // Se cargan al revés del orden alfabético.
        volleyId = insert("INSERT INTO disciplines (name, icon) VALUES ('Vóley US-45', 'tabler:swimming') RETURNING id");
        basketId = insert("INSERT INTO disciplines (name, icon) VALUES ('Básquet US-45', 'tabler:swimming') RETURNING id");
        int volleyGroup = group(volleyId, "Sub-14");
        int basketGroup = group(basketId, "Primera");
        activeFee = concept("MEMBERSHIP", null, activeId, null, true);
        cadetFee = concept("MEMBERSHIP", null, cadetId, null, true);
        volleyFee = concept("ACTIVITY", null, null, volleyGroup, true);
        volleyHalf = concept("ACTIVITY", "Media cuota", null, volleyGroup, false);
        basketFee = concept("ACTIVITY", null, null, basketGroup, true);
        insurance = insert("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES ('US45', 'Seguro US-45', 'OTHER', ?) RETURNING id
                """, accountId);
        july = period(7);
        august = period(8);
        september = period(9);
        bentancor = member("Laura", "Bentancor", activeId);
        perez = member("Ana", "Pérez", cadetId);
        perezJuan = member("Juan", "Perez", activeId);
        staff = login("STAFF");
    }

    // ---- Qué se ve ---------------------------------------------------------

    @Test
    void aCharge_hasTheWholeContract() throws Exception {
        long id = charge(perez, cadetFee, august, 62000);
        int guardian = person("Silvia", "Ferreyra");
        // 01/09 a las 02:00 UTC: en el club todavía es 31/08.
        jdbc.update("""
                UPDATE charges SET billed_to_person_id = ?, due_date = DATE '2093-08-20', description = 'Cuota vieja',
                                   created_at = TIMESTAMPTZ '2093-09-01 02:00:00+00' WHERE id = ?
                """, guardian, id);
        int number = jdbc.queryForObject("SELECT member_number FROM members WHERE id = ?", Integer.class, perez);

        list("").andExpect(status().isOk()).andExpect(content().json("""
                {"items": [{"id": %d, "description": "Cuota vieja", "amount": 62000.00, "status": "PENDING",
                            "dueDate": "2093-08-20", "hasOwnDueDate": true, "issuedOn": "2093-08-31",
                            "cancelledOn": null, "cancelledReason": null, "inDebit": false,
                            "period": {"id": %d, "year": 2093, "month": 8},
                            "member": {"id": %d, "memberNumber": %d, "firstName": "Ana", "lastName": "Pérez",
                                       "category": {"id": %d, "name": "Cadete US-45"}},
                            "billedTo": {"id": %d, "firstName": "Silvia", "lastName": "Ferreyra"},
                            "concept": {"id": %d, "chargeType": "MEMBERSHIP", "fullName": "Cadete US-45"},
                            "group": {"chargeType": "MEMBERSHIP", "discipline": null}}],
                 "groups": [{"chargeType": "MEMBERSHIP", "discipline": null, "count": 1, "totalAmount": 62000.00}],
                 "page": 0, "size": 50, "total": 1, "totalAmount": 62000.00}
                """.formatted(id, august, perez, number, cadetId, guardian, cadetFee), JsonCompareMode.STRICT));
    }

    @Test
    void withoutPeriods_usesTheCurrentMonthOfTheClub() throws Exception {
        charge(perez, cadetFee, july, 100);
        long current = charge(perez, cadetFee, august, 100);
        charge(perez, cadetFee, september, 100);

        ids(list(""), current);
        ids(list("periodIds="), current);
    }

    @Test
    void withoutTheCurrentPeriod_thereIsNothing() throws Exception {
        jdbc.update("DELETE FROM billing_periods WHERE id = ?", august);
        charge(perez, cadetFee, july, 100);

        list("").andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.groups", empty()))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.totalAmount").value(0));
    }

    @Test
    void groupsAndMembersAreInOrder_andThePagesFollowIt() throws Exception {
        long other = charge(bentancor, insurance, august, 1);
        long volley = charge(perezJuan, volleyFee, august, 2);
        long volleyHalfFee = charge(perez, volleyHalf, august, 4);
        long basket = charge(perezJuan, basketFee, august, 8);
        long feeJuan = charge(perezJuan, activeFee, august, 16);
        long feeAna = charge(perez, cadetFee, august, 32);
        long feeLaura = charge(bentancor, activeFee, august, 64);

        ids(list(""), feeLaura, feeAna, feeJuan, basket, volleyHalfFee, volley, other)
                .andExpect(jsonPath("$.groups[*].chargeType", contains("MEMBERSHIP", "ACTIVITY", "ACTIVITY", "OTHER")))
                .andExpect(jsonPath("$.groups[1].discipline.name").value("Básquet US-45"))
                .andExpect(jsonPath("$.groups[2].discipline.name").value("Vóley US-45"))
                .andExpect(jsonPath("$.groups[*].count", contains(3, 1, 2, 1)))
                .andExpect(jsonPath("$.groups[2].totalAmount").value(6))
                .andExpect(jsonPath("$.items[4].concept.fullName").value("Vóley US-45 · Sub-14 — Media cuota"));
    }

    @Test
    void theTotalsCoverEveryPage() throws Exception {
        for (int i = 0; i < 30; i++) {
            charge(bentancor, insurance, august, 10);
        }

        list("size=25&page=1").andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.total").value(30))
                .andExpect(jsonPath("$.totalAmount").value(300))
                .andExpect(jsonPath("$.groups[0].count").value(30));
        list("size=25&page=7").andExpect(jsonPath("$.items", empty())).andExpect(jsonPath("$.total").value(30));
    }

    @Test
    void cancelledCharges_areListed_butDoNotAddUp() throws Exception {
        charge(bentancor, activeFee, august, 100);
        long cancelled = cancelled(charge(perezJuan, activeFee, august, 40));
        cancelled(charge(perezJuan, insurance, august, 7));

        list("").andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.totalAmount").value(100))
                .andExpect(jsonPath("$.groups[*].count", contains(1, 0)))
                .andExpect(jsonPath("$.groups[1].totalAmount").value(0))
                .andExpect(jsonPath("$.items[1].id").value(cancelled))
                .andExpect(jsonPath("$.items[1].status").value("CANCELLED"))
                .andExpect(jsonPath("$.items[1].cancelledOn").value("2093-08-05"))
                .andExpect(jsonPath("$.items[1].cancelledReason").value("Baja del socio"));
    }

    @Test
    void withoutItsOwnDueDate_usesThePeriods() throws Exception {
        charge(perez, cadetFee, august, 100);

        list("").andExpect(jsonPath("$.items[0].dueDate").value("2093-08-10"))
                .andExpect(jsonPath("$.items[0].hasOwnDueDate").value(false));
    }

    @ParameterizedTest
    @CsvSource({"PRESENTED, true", "DRAFT, false"})
    void aChargeInAPresentedDebit_isMarked(String batchStatus, boolean inDebit) throws Exception {
        debit(charge(perez, cadetFee, august, 100), batchStatus);

        list("").andExpect(jsonPath("$.items[0].inDebit").value(inDebit));
    }

    // ---- Buscar y filtrar ----------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"pérez", "PEREZ", "  perez ", "ére"})
    void search_ignoresCaseAndAccents(String text) throws Exception {
        charge(bentancor, activeFee, august, 1);
        long ana = charge(perez, cadetFee, august, 1);
        long juan = charge(perezJuan, activeFee, august, 1);

        ids(search(text), ana, juan);
    }

    @Test
    void search_matchesEveryWord_andTakesWildcardsLiterally() throws Exception {
        long ana = charge(perez, cadetFee, august, 1);
        charge(perezJuan, activeFee, august, 1);

        ids(search("Pérez, Ana"), ana);
        ids(search("ana perez"), ana);
        ids(search("%"));
        ids(search("_"));
    }

    @Test
    void filtersByPeriods() throws Exception {
        long first = charge(perez, cadetFee, july, 1);
        charge(perez, cadetFee, august, 1);
        long last = charge(perez, cadetFee, september, 1);

        ids(list("periodIds=" + july), first);
        ids(list("periodIds=" + september + "," + july), first, last);
    }

    @Test
    void filtersByStatuses() throws Exception {
        long pending = charge(bentancor, activeFee, august, 1);
        long cancelled = cancelled(charge(perez, cadetFee, august, 2));
        long paid = paid(charge(perezJuan, activeFee, august, 4));

        ids(list("statuses=PENDING"), pending).andExpect(jsonPath("$.totalAmount").value(1));
        ids(list("statuses=PAID,CANCELLED"), cancelled, paid).andExpect(jsonPath("$.totalAmount").value(4));
        ids(list(""), pending, cancelled, paid);
    }

    @Test
    void filtersByConcepts_disciplineAndCategory() throws Exception {
        long fee = charge(perez, cadetFee, august, 1);
        long half = charge(perez, volleyHalf, august, 1);
        long volley = charge(perezJuan, volleyFee, august, 1);
        long basket = charge(perezJuan, basketFee, august, 1);
        long other = charge(bentancor, insurance, august, 1);

        ids(list("conceptIds=" + cadetFee + "," + insurance), fee, other);
        ids(list("disciplineId=" + volleyId), half, volley);
        ids(list("categoryId=" + cadetId), fee, half);
        ids(list("disciplineId=" + volleyId + "&categoryId=" + cadetId), half);
        ids(list("disciplineId=" + basketId + "&statuses=PENDING&search=juan&periodIds=" + august), basket);
        ids(list("disciplineId=" + basketId + "&conceptIds=" + volleyFee));
    }

    @Test
    void theCategoryFilter_usesTheCurrentOne() throws Exception {
        long id = charge(perez, cadetFee, august, 1);
        jdbc.update("UPDATE members SET member_category_id = ? WHERE id = ?", activeId, perez);

        ids(list("categoryId=" + activeId), id).andExpect(jsonPath("$.items[0].member.category.name")
                .value("Activo US-45"));
        ids(list("categoryId=" + cadetId));
    }

    // ---- Filtros inválidos ---------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "periodIds=abc | periodIds", "periodIds=2147483647 | periodIds", "periodIds=,1 | periodIds",
            "statuses=PENDING,OTRO | statuses", "statuses=PAID,,PENDING | statuses", "conceptIds=x | conceptIds",
            "conceptIds=2147483647 | conceptIds", "disciplineId=abc | disciplineId",
            "disciplineId=2147483647 | disciplineId", "categoryId=2147483647 | categoryId",
            "page=-1 | page", "page=x | page", "size=10 | size", "size=0 | size"})
    void invalidFilters_areRejected(String query, String field) throws Exception {
        problem(list(query), 400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains(field)));
    }

    @Test
    void severalInvalidFilters_areAllReported() throws Exception {
        problem(list("page=-1&size=7&categoryId=2147483647"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder("categoryId", "page", "size")));
    }

    // ---- No escribe nada -------------------------------------------------------

    @Test
    void readingChangesNothing() throws Exception {
        charge(perez, cadetFee, august, 1);
        cancelled(charge(perezJuan, volleyFee, august, 2));
        List<Map<String, Object>> before = jdbc.queryForList("SELECT * FROM charges ORDER BY id");

        list("").andExpect(status().isOk());
        list("statuses=CANCELLED&search=perez&size=25").andExpect(status().isOk());

        assertThat(jdbc.queryForList("SELECT * FROM charges ORDER BY id")).isEqualTo(before);
    }

    // ---- Permisos ----------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "ACCOUNTANT"})
    void theAdministratorAndTheAccountantCanSee(String role) throws Exception {
        MockHttpSession session = login(role);
        mvc.perform(get("/api/charges").session(session)).andExpect(status().isOk());
        mvc.perform(get("/api/billing-periods?year=2093").session(session)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void otherRoles_areForbidden(String role) throws Exception {
        problem(mvc.perform(get("/api/charges").session(login(role))), 403, "FORBIDDEN");
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        problem(mvc.perform(get("/api/charges")), 401, "UNAUTHENTICATED");
    }

    // ---- Ayudas ------------------------------------------------------------

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get("/api/charges?" + query).session(staff));
    }

    private ResultActions search(String text) throws Exception {
        return mvc.perform(get("/api/charges").param("search", text).session(staff));
    }

    /** Vienen esos cargos, en ese orden. */
    private static ResultActions ids(ResultActions result, long... expected) throws Exception {
        result.andExpect(status().isOk()).andExpect(jsonPath("$.total").value(expected.length))
                .andExpect(jsonPath("$.items.length()").value(expected.length));
        for (int i = 0; i < expected.length; i++) {
            result.andExpect(jsonPath("$.items[" + i + "].id").value(expected[i]));
        }
        return result;
    }

    private static ResultActions problem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us45." + role.toLowerCase() + "@test.com";
        int userId = insert("INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                person("Usuario", role), email, passwordEncoder.encode(PASSWORD));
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

    private int insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int person(String firstName, String lastName) {
        return insert("INSERT INTO people (first_name, last_name) VALUES (?, ?) RETURNING id", firstName, lastName);
    }

    private int member(String firstName, String lastName, int categoryId) {
        return insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, person(firstName, lastName), ++memberNumber, categoryId);
    }

    private int group(int disciplineId, String name) {
        return insert("INSERT INTO discipline_groups (discipline_id, name) VALUES (?, ?) RETURNING id",
                disciplineId, name);
    }

    private int concept(String type, String name, Integer categoryId, Integer groupId, boolean isDefault) {
        return insert("""
                INSERT INTO billable_concepts (name, charge_type, member_category_id, discipline_group_id, is_default)
                VALUES (?, ?::charge_type, ?, ?, ?) RETURNING id
                """, name, type, categoryId, groupId, isDefault);
    }

    private int period(int month) {
        return insert("INSERT INTO billing_periods (year, month, due_date) VALUES (2093, ?, make_date(2093, ?, 10)) "
                + "RETURNING id", month, month);
    }

    /** Pendiente, a nombre del propio socio; los de actividad, con su inscripción. */
    private long charge(int memberId, int conceptId, int periodId, int amount) {
        Map<String, Object> concept = jdbc.queryForMap(
                "SELECT charge_type::text AS type, discipline_group_id FROM billable_concepts WHERE id = ?", conceptId);
        Integer enrollmentId = concept.get("type").equals("ACTIVITY") ? insert("""
                INSERT INTO enrollments (member_id, discipline_group_id, enrolled_on)
                VALUES (?, ?, DATE '2093-01-01') RETURNING id
                """, memberId, concept.get("discipline_group_id")) : null;
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, enrollment_id,
                                     concept_id, description, amount, income_account_id)
                VALUES (?, ?, (SELECT person_id FROM members WHERE id = ?), ?::charge_type, ?, ?, 'Cargo US-45', ?, ?)
                RETURNING id
                """, Long.class, periodId, memberId, memberId, concept.get("type"), enrollmentId, conceptId, amount,
                accountId);
    }

    private long cancelled(long id) {
        jdbc.update("""
                UPDATE charges SET status = 'CANCELLED', cancelled_on = DATE '2093-08-05',
                                   cancelled_reason = 'Baja del socio' WHERE id = ?
                """, id);
        return id;
    }

    private int method() {
        return insert("INSERT INTO payment_methods (code, name) VALUES ('US45', 'Medio US-45') RETURNING id");
    }

    private long paid(long id) {
        int cash = insert("""
                INSERT INTO financial_accounts (name, account_type, account_id) VALUES ('Caja US-45', 'CASH', ?)
                RETURNING id
                """, accountId);
        int payment = insert("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount)
                VALUES ('US45-1', ?, ?, DATE '2093-08-01', 4) RETURNING id
                """, method(), cash);
        jdbc.update("UPDATE charges SET status = 'PAID', payment_id = ? WHERE id = ?", payment, id);
        return id;
    }

    private void debit(long chargeId, String batchStatus) {
        int mandate = insert("""
                INSERT INTO debit_mandates (payer_person_id, payment_method_id, card_last_four, authorized_on)
                VALUES (?, ?, '1234', DATE '2093-01-01') RETURNING id
                """, person("Pagador", "US-45"), method());
        int batch = insert("""
                INSERT INTO debit_batches (billing_period_id, status) VALUES (?, ?::debit_batch_status) RETURNING id
                """, august, batchStatus);
        int item = insert("""
                INSERT INTO debit_batch_items (debit_batch_id, debit_mandate_id, reference, amount, result)
                VALUES (?, ?, 'US45', 100, 'PENDING') RETURNING id
                """, batch, mandate);
        jdbc.update("INSERT INTO debit_batch_item_charges (debit_batch_item_id, charge_id) VALUES (?, ?)", item,
                chargeId);
    }
}
