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
import tools.jackson.databind.json.JsonMapper;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-46: anular un cargo. Corre contra la base de tests con el reloj fijo en el
 * 09/10/2026 a las 23:30 de Argentina, cuando en UTC ya es 10/10. Cada test se
 * deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(ChargeCancelIntegrationTests.FixedClock.class)
class ChargeCancelIntegrationTests {

    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 10, 9, 23, 30, 0, 0, ClockConfig.CLUB_ZONE);
    static final LocalDate TODAY = NOW.toLocalDate();

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW.toInstant(), ClockConfig.CLUB_ZONE);
        }
    }

    private static final String PASSWORD = "Prueba2026";
    private static final String REASON = "Cargado dos veces por error";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JsonMapper json;

    private int accountId;
    private int conceptId;
    private int periodId;
    private int personId;
    private int memberId;
    private int methodId;
    private MockHttpSession staff;

    @BeforeEach
    void setUp() throws Exception {
        accountId = jdbc.queryForObject("SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1", Integer.class);
        int categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría US-46') RETURNING id", Integer.class);
        conceptId = jdbc.queryForObject("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES ('US46', 'Concepto US-46', 'OTHER', ?) RETURNING id
                """, Integer.class, accountId);
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, 11500, DATE '2020-01-01')",
                conceptId);
        periodId = jdbc.queryForObject(
                "INSERT INTO billing_periods (year, month, due_date) VALUES (2091, 11, DATE '2091-11-10') RETURNING id",
                Integer.class);
        methodId = jdbc.queryForObject(
                "INSERT INTO payment_methods (code, name) VALUES ('US46', 'Medio US-46') RETURNING id", Integer.class);
        personId = person("Socio", "US-46");
        memberId = jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 990461, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, Integer.class, personId, categoryId);
        staff = login("STAFF");
    }

    // ---- Anular ------------------------------------------------------------

    @Test
    void cancelsAPendingCharge_withTodaysDateInTheClubZone_andTheReason() throws Exception {
        long id = charge("Cuota social");

        cancel(id, "  " + REASON + " \n")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"id": %d, "status": "CANCELLED", "cancelledOn": "2026-10-09",
                         "cancelledReason": "Cargado dos veces por error"}
                        """.formatted(id), JsonCompareMode.STRICT));

        assertThat(row(id))
                .containsEntry("status", "CANCELLED")
                .containsEntry("cancelled_on", Date.valueOf(TODAY))
                .containsEntry("cancelled_reason", REASON)
                .containsEntry("payment_id", null);
        mvc.perform(get("/api/members/" + memberId + "/charges/pending").session(staff))
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalDue").value(0));
    }

    @Test
    void nothingElseChanges() throws Exception {
        long id = charge("Cuota social");
        long volley = charge("Vóley");
        long swimming = charge("Natación");
        List<Map<String, Object>> others = List.of(all("charges", volley), all("charges", swimming));
        Map<String, Object> period = all("billing_periods", periodId);
        Map<String, Object> concept = all("billable_concepts", conceptId);
        List<Map<String, Object>> prices = prices();
        int charges = count("charges");
        int payments = count("payments");
        int movements = count("cash_transactions");

        cancel(id, REASON).andExpect(status().isOk());

        assertThat(List.of(all("charges", volley), all("charges", swimming))).isEqualTo(others);
        assertThat(row(volley)).containsEntry("status", "PENDING");
        assertThat(all("billing_periods", periodId)).isEqualTo(period);
        assertThat(all("billable_concepts", conceptId)).isEqualTo(concept);
        assertThat(prices()).isEqualTo(prices);
        assertThat(count("charges")).isEqualTo(charges);
        assertThat(count("payments")).isEqualTo(payments);
        assertThat(count("cash_transactions")).isEqualTo(movements);
    }

    // ---- Motivo ------------------------------------------------------------

    @Test
    void withoutAReason_isRejected() throws Exception {
        long id = charge("Cuota social");

        for (String reason : new String[] {null, "", "  \n\t ", "a".repeat(251)}) {
            expectProblem(cancel(id, reason), 400, "VALIDATION_ERROR")
                    .andExpect(jsonPath("$.details.fields", contains("reason")));
        }
        assertThat(row(id)).containsEntry("status", "PENDING").containsEntry("cancelled_on", null);

        cancel(id, "a".repeat(250)).andExpect(status().isOk());
    }

    // ---- Estados que no se pueden anular -------------------------------------

    @Test
    void anUnknownCharge_isNotFound() throws Exception {
        expectProblem(cancel(Long.MAX_VALUE, REASON), 404, "CHARGE_NOT_FOUND")
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void aCancelledCharge_keepsItsDateAndReason() throws Exception {
        long id = charge("Cuota social");
        cancel(id, REASON).andExpect(status().isOk());

        expectProblem(cancel(id, "Otro motivo"), 409, "CHARGE_NOT_PENDING")
                .andExpect(jsonPath("$.details.status").value("CANCELLED"));

        assertThat(row(id)).containsEntry("cancelled_reason", REASON);
    }

    @Test
    void aPaidCharge_isRejected_andStaysPaid() throws Exception {
        long id = charge("Cuota social");
        pay(id);

        expectProblem(cancel(id, REASON), 409, "CHARGE_NOT_PENDING")
                .andExpect(jsonPath("$.details.status").value("PAID"));

        assertThat(row(id)).containsEntry("status", "PAID").containsEntry("cancelled_on", null);
    }

    @Test
    void aChargeInAPresentedBatchWithoutAnswer_isRejected() throws Exception {
        long id = charge("Cuota social");
        debit(id, "PRESENTED", "PENDING");

        expectProblem(cancel(id, REASON), 409, "CHARGE_IN_DEBIT")
                .andExpect(jsonPath("$.details").doesNotExist());

        assertThat(row(id)).containsEntry("status", "PENDING");
    }

    @ParameterizedTest
    @CsvSource({"DRAFT, PENDING", "PRESENTED, REJECTED", "PROCESSED, REJECTED"})
    void aDraftOrAnsweredDebit_doesNotBlock(String batch, String result) throws Exception {
        long id = charge("Cuota social");
        debit(id, batch, result);

        cancel(id, REASON).andExpect(status().isOk());
    }

    // ---- Permisos ----------------------------------------------------------

    @Test
    void theAdministratorCanCancel() throws Exception {
        send(charge("Cuota social"), REASON, login("ADMIN")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void otherRoles_areForbidden(String role) throws Exception {
        long id = charge("Cuota social");

        expectProblem(send(id, REASON, login(role)), 403, "FORBIDDEN");

        assertThat(row(id)).containsEntry("status", "PENDING");
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        expectProblem(send(charge("Cuota social"), REASON, new MockHttpSession()), 401, "UNAUTHENTICATED");
    }

    // ---- Ayudas ------------------------------------------------------------

    private ResultActions cancel(long id, String reason) throws Exception {
        return send(id, reason, staff);
    }

    private ResultActions send(long id, String reason, MockHttpSession session) throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/me").session(session)).andReturn().getResponse()
                .getCookie("XSRF-TOKEN");
        return mvc.perform(post("/api/charges/" + id + "/cancel")
                .session(session)
                .cookie(xsrf)
                .header("X-XSRF-TOKEN", xsrf.getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Collections.singletonMap("reason", reason))));
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us46." + role.toLowerCase() + "@test.com";
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, person("Usuario", role), email, passwordEncoder.encode(PASSWORD));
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

    private int person(String firstName, String lastName) {
        return jdbc.queryForObject("INSERT INTO people (first_name, last_name) VALUES (?, ?) RETURNING id",
                Integer.class, firstName, lastName);
    }

    private long charge(String description) {
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id)
                VALUES (?, ?, ?, 'OTHER', ?, ?, 11500, ?) RETURNING id
                """, Long.class, periodId, memberId, personId, conceptId, description, accountId);
    }

    private void pay(long chargeId) {
        int cash = jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id) VALUES ('Caja US-46', 'CASH', ?)
                RETURNING id
                """, Integer.class, accountId);
        long paymentId = jdbc.queryForObject("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount)
                VALUES ('US46-1', ?, ?, DATE '2026-10-01', 11500) RETURNING id
                """, Long.class, methodId, cash);
        jdbc.update("UPDATE charges SET status = 'PAID', payment_id = ? WHERE id = ?", paymentId, chargeId);
    }

    private void debit(long chargeId, String batchStatus, String result) {
        int mandate = jdbc.queryForObject("""
                INSERT INTO debit_mandates (payer_person_id, payment_method_id, card_last_four, authorized_on)
                VALUES (?, ?, '1234', DATE '2026-01-01') RETURNING id
                """, Integer.class, personId, methodId);
        int batch = jdbc.queryForObject("""
                INSERT INTO debit_batches (billing_period_id, status, processed_on)
                VALUES (?, ?::debit_batch_status, ?::date) RETURNING id
                """, Integer.class, periodId, batchStatus, batchStatus.equals("PROCESSED") ? "2026-10-05" : null);
        long item = jdbc.queryForObject("""
                INSERT INTO debit_batch_items (debit_batch_id, debit_mandate_id, reference, amount, result,
                                               rejection_reason)
                VALUES (?, ?, 'US46', 11500, ?::debit_item_result, ?) RETURNING id
                """, Long.class, batch, mandate, result, result.equals("REJECTED") ? "Sin fondos" : null);
        jdbc.update("INSERT INTO debit_batch_item_charges (debit_batch_item_id, charge_id) VALUES (?, ?)", item,
                chargeId);
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("""
                SELECT status::text AS status, cancelled_on, cancelled_reason, payment_id FROM charges WHERE id = ?
                """, id);
    }

    private Map<String, Object> all(String table, long id) {
        return jdbc.queryForMap("SELECT to_jsonb(t)::text AS data FROM " + table + " t WHERE id = ?", id);
    }

    private List<Map<String, Object>> prices() {
        return jdbc.queryForList("SELECT to_jsonb(p)::text AS data FROM concept_prices p WHERE concept_id = ?",
                conceptId);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }
}
