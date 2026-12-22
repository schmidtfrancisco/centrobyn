package ar.org.centroblancoynegro.gestion.billingperiods;

import ar.org.centroblancoynegro.gestion.charges.ChargeIssueRepository;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(BillingGenerationIntegrationTests.FixedClock.class)
class BillingGenerationIntegrationTests {

    private static final Instant NOW = Instant.parse("2026-12-01T02:30:00Z");
    private static final String PATH = "/api/billing-periods";
    private static final String GENERATE = PATH + "/2026/11/generate";

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ClockConfig.CLUB_ZONE);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BillingGenerationService service;
    @MockitoSpyBean ChargeIssueRepository charges;

    private int period;
    private int category;
    private int account;
    private int discipline;
    private int fee;
    private int adult;
    private int memberNumber = 994400;
    private boolean committedFixture;

    @BeforeEach
    void setUp() {
        // El reloj todavía está en noviembre en Buenos Aires.
        period = insert("INSERT INTO billing_periods (year, month, due_date) VALUES (2026, 11, DATE '2026-11-15')");
        account = insert("""
                INSERT INTO accounts (number_code, name, account_type, is_postable)
                VALUES ('9.9.9.44.001', 'Ingresos US-44', 'INCOME', true)
                """);
        category = insert("INSERT INTO member_categories (name, income_account_id) VALUES ('Cadete US-44', ?)", account);
        discipline = insert("INSERT INTO disciplines (name, icon) VALUES ('Vóley US-44', 'tabler:swimming')");
        fee = insert("""
                INSERT INTO billable_concepts (charge_type, member_category_id, is_default)
                VALUES ('MEMBERSHIP', ?, true)
                """, category);
        price(fee, "100.00", "2026-11-01");
        price(fee, "110.25", "2026-11-30");
        price(fee, "999.00", "2026-12-01");
        adult = member("Ana", "2008-11-30");
    }

    @AfterEach
    void cleanCommittedFixture() {
        if (!committedFixture) return;
        TestTransaction.start();
        var people = jdbc.queryForList("SELECT person_id FROM members WHERE member_category_id = ?", Integer.class, category);
        jdbc.update("DELETE FROM charges WHERE billing_period_id = ?", period);
        jdbc.update("DELETE FROM billing_periods WHERE id = ?", period);
        jdbc.update("DELETE FROM members WHERE member_category_id = ?", category);
        for (int person : people) {
            jdbc.update("DELETE FROM people WHERE id = ?", person);
        }
        jdbc.update("DELETE FROM concept_prices WHERE concept_id = ?", fee);
        jdbc.update("DELETE FROM billable_concepts WHERE id = ?", fee);
        jdbc.update("DELETE FROM member_categories WHERE id = ?", category);
        jdbc.update("DELETE FROM disciplines WHERE id = ?", discipline);
        jdbc.update("DELETE FROM accounts WHERE id = ?", account);
        TestTransaction.flagForCommit();
        TestTransaction.end();
    }

    @Test
    void emitsSeparateChargesUsingCurrentPricesAndTariffPrecedence() throws Exception {
        int fixedGroup = group("Sub-14", 11);
        activity(fixedGroup, null, null, "90");
        activity(fixedGroup, category, "Cadete", "80");
        int fixed = activity(fixedGroup, null, "Media cuota", "45");
        long first = enroll(adult, fixedGroup, fixed, null);

        int rateGroup = group("Sub-18", 11);
        activity(rateGroup, null, null, "90");
        int rate = activity(rateGroup, category, "Cadete", "80");
        int inactive = activity(rateGroup, null, "Media cuota", "45");
        jdbc.update("UPDATE billable_concepts SET is_active = false WHERE id = ?", inactive);
        long second = enroll(adult, rateGroup, inactive, null);

        int minor = member("Beto", "2014-03-01");
        int guardian = person("Responsable", "1980-01-01");
        jdbc.update("INSERT INTO member_guardians (member_id, guardian_person_id, is_primary) VALUES (?, ?, true)",
                minor, guardian);
        int fallbackGroup = group("Escuela", 11);
        int fallback = activity(fallbackGroup, null, null, "60");
        int inactiveRate = activity(fallbackGroup, category, "Cadete", "50");
        jdbc.update("UPDATE billable_concepts SET is_active = false WHERE id = ?", inactiveRate);
        long third = enroll(minor, fallbackGroup, null, null);

        generate("STAFF", GENERATE).andExpect(status().isOk())
                .andExpect(jsonPath("$.issued").value(5))
                .andExpect(jsonPath("$.totalAmount").value(405.50))
                .andExpect(jsonPath("$.period.status").value("GENERATED"))
                .andExpect(jsonPath("$.period.generatedAt").value(NOW.toString()));

        assertThat(jdbc.queryForList("""
                SELECT concept_id FROM charges WHERE billing_period_id = ? AND member_id = ? ORDER BY id
                """, Integer.class, period, adult)).containsExactly(fee, fixed, rate);
        assertThat(jdbc.queryForList("""
                SELECT enrollment_id FROM charges WHERE billing_period_id = ? AND charge_type = 'ACTIVITY' ORDER BY id
                """, Long.class, period)).containsExactly(first, second, third);
        assertThat(jdbc.queryForList("""
                SELECT concept_id FROM charges WHERE billing_period_id = ? AND billed_to_person_id = ? ORDER BY id
                """, Integer.class, period, guardian)).containsExactly(fee, fallback);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM charges c JOIN members m ON m.id = c.member_id
                WHERE c.billing_period_id = ? AND c.member_id = ? AND c.billed_to_person_id = m.person_id
                """, Integer.class, period, adult)).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT description FROM charges WHERE enrollment_id = ?
                """, String.class, first)).isEqualTo("Vóley US-44 - Sub-14 - Media cuota - Noviembre 2026");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM charges c JOIN billing_periods p ON p.id = c.billing_period_id
                WHERE p.id = ? AND c.status = 'PENDING' AND c.income_account_id = ?
                    AND coalesce(c.due_date, p.due_date) = DATE '2026-11-15'
                """, Integer.class, period, account)).isEqualTo(5);
        mvc.perform(get(PATH + "?year=2026").with(user("secretaria").roles("STAFF")))
                .andExpect(jsonPath("$[?(@.id == " + period + ")].generatedAt", hasItem(NOW.toString())));
        problem(generate("ADMIN", GENERATE), 409, "PERIOD_ALREADY_GENERATED")
                .andExpect(jsonPath("$.details.generatedAt").value(NOW.toString()));
    }

    @Test
    void skipsExistingAndCancelledChargesAndIneligibleRows() throws Exception {
        int group = group("General", 11);
        int general = activity(group, null, null, "50");
        int cancelled = member("Ya anulado", "1990-01-01");
        long cancelledEnrollment = enroll(cancelled, group, null, null);
        existingCharge(cancelled, null, fee, true);
        existingCharge(cancelled, cancelledEnrollment, general, true);
        existingCharge(adult, null, fee, false);
        long issued = enroll(adult, group, null, null);
        existingCharge(adult, issued, general, false);

        int closed = group("Cerrado", 11);
        activity(closed, null, null, "40");
        enroll(adult, closed, null, LocalDate.of(2026, 11, 30));
        int notBilled = group("Verano", 1);
        activity(notBilled, null, null, "40");
        enroll(adult, notBilled, null, null);
        int zero = group("Gratuito", 11);
        activity(zero, null, null, "0");
        enroll(adult, zero, null, null);
        int inactiveConcept = group("Sin tarifa activa", 11);
        int disabled = activity(inactiveConcept, null, null, "20");
        jdbc.update("UPDATE billable_concepts SET is_active = false WHERE id = ?", disabled);
        enroll(adult, inactiveConcept, null, null);
        int inactiveMember = member("Dado de baja", "1990-01-01");
        jdbc.update("UPDATE members SET status = 'INACTIVE', left_on = DATE '2026-10-01' WHERE id = ?", inactiveMember);
        enroll(inactiveMember, group, null, null);
        int other = member("Sigue activo", "1990-01-01");
        enroll(other, group, null, null);

        generate("ADMIN", GENERATE).andExpect(status().isOk())
                .andExpect(jsonPath("$.issued").value(2))
                .andExpect(jsonPath("$.totalAmount").value(160.25));
        assertThat(chargeCount()).isEqualTo(6);
    }

    @Test
    void reportsAllMissingDataWithoutChangingChargesOrPeriod() throws Exception {
        int minor = member("Sin responsable", "2014-03-01");
        int manual = member("Categoría fijada", "1980-01-01");
        jdbc.update("UPDATE members SET category_overridden = true WHERE id = ?", manual);
        jdbc.update("UPDATE member_categories SET min_age = 10, max_age = 18 WHERE id = ?", category);
        int pending = member("Reclasificar", "1980-01-01");
        int group = group("Incompleto", 11);
        jdbc.update("UPDATE discipline_groups SET income_account_id = NULL WHERE id = ?", group);
        int concept = activity(group, null, null, null);
        enroll(adult, group, null, null);
        enroll(minor, group, null, null);

        problem(generate("STAFF", GENERATE), 409, "MISSING_BILLING_DATA")
                .andExpect(jsonPath("$.details.missingPrice.length()").value(1))
                .andExpect(jsonPath("$.details.missingPrice[0].conceptId").value(concept))
                .andExpect(jsonPath("$.details.missingPrice[0].conceptName").value("Vóley US-44 - Incompleto"))
                .andExpect(jsonPath("$.details.missingPrice[0].affected").value(2))
                .andExpect(jsonPath("$.details.missingAccount[0].affected").value(2))
                .andExpect(jsonPath("$.details.minorsWithoutGuardian.length()").value(1))
                .andExpect(jsonPath("$.details.minorsWithoutGuardian[0].memberId").value(minor))
                .andExpect(jsonPath("$.details.pendingReclassification.length()").value(1))
                .andExpect(jsonPath("$.details.pendingReclassification[0].memberId").value(pending))
                .andExpect(jsonPath("$.details.pendingReclassification[0].age").value(46));
        assertThat(chargeCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT status::text FROM billing_periods WHERE id = ?", String.class, period))
                .isEqualTo("OPEN");
    }

    @Test
    void enforcesPeriodWindowAndPermissions() throws Exception {
        problem(generate("STAFF", PATH + "/2026/10/generate"), 409, "PERIOD_OUT_OF_RANGE");
        problem(generate("STAFF", PATH + "/2027/1/generate"), 409, "PERIOD_OUT_OF_RANGE");
        problem(generate("STAFF", PATH + "/2026/12/generate"), 404, "PERIOD_NOT_FOUND");
        problem(generate("ACCOUNTANT", GENERATE), 403, "FORBIDDEN");
        problem(mvc.perform(post(GENERATE)), 401, "UNAUTHENTICATED");
        problem(mvc.perform(get(PATH + "?year=2026")), 401, "UNAUTHENTICATED");
        mvc.perform(get(PATH + "?year=2026").with(user("secretaria").roles("STAFF")))
                .andExpect(jsonPath("$[?(@.id == " + period + ")].generatedAt", hasItem(nullValue())));

        insert("INSERT INTO billing_periods (year, month, due_date) VALUES (2026, 12, DATE '2026-12-15')");
        generate("STAFF", PATH + "/2026/12/generate").andExpect(status().isOk())
                .andExpect(jsonPath("$.issued").value(1))
                .andExpect(jsonPath("$.totalAmount").value(110.25));
    }

    @Test
    void rollsBackAnInsertWhenTheNextChargeFails() throws Exception {
        member("Segundo cargo", "1990-01-01");
        commitFixture();
        doCallRealMethod().doThrow(new IllegalStateException("Falla al insertar")).when(charges).insert(any());

        problem(generate("STAFF", GENERATE), 500, "INTERNAL_ERROR");

        assertThat(chargeCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT status::text FROM billing_periods WHERE id = ?", String.class, period))
                .isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("SELECT generated_at FROM billing_periods WHERE id = ?", Object.class, period))
                .isNull();
    }

    @Test
    void concurrentGenerationsOnlyIssueOnce() throws Exception {
        commitFixture();
        var start = new CompletableFuture<Void>();
        var first = start.thenApplyAsync(ignored -> attemptGeneration());
        var second = start.thenApplyAsync(ignored -> attemptGeneration());
        start.complete(null);

        assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder("1", "PERIOD_ALREADY_GENERATED");
        assertThat(chargeCount()).isOne();
    }

    private String attemptGeneration() {
        try {
            return String.valueOf(service.generate(2026, 11).issued());
        } catch (ApiException exception) {
            return exception.getProblem().code();
        }
    }

    private void commitFixture() {
        TestTransaction.flagForCommit();
        TestTransaction.end();
        committedFixture = true;
    }

    private ResultActions generate(String role, String path) throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return mvc.perform(post(path).with(user("operador").roles(role))
                .cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue()));
    }

    private static ResultActions problem(ResultActions response, int status, String code) throws Exception {
        return response.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value(code));
    }

    private int insert(String sql, Object... params) {
        return jdbc.queryForObject(sql + " RETURNING id", Integer.class, params);
    }

    private int person(String name, String date) {
        return insert("INSERT INTO people (first_name, last_name, birth_date) VALUES (?, 'US-44', ?::date)", name, date);
    }

    private int member(String name, String birthDate) {
        return insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-01')
                """, person(name, birthDate), memberNumber++, category);
    }

    private int group(String name, int month) {
        int group = insert("""
                INSERT INTO discipline_groups (discipline_id, name, income_account_id) VALUES (?, ?, ?)
                """, discipline, name, account);
        jdbc.update("INSERT INTO group_billing_months (discipline_group_id, month) VALUES (?, ?)", group, month);
        return group;
    }

    private int activity(int group, Integer category, String name, String amount) {
        int concept = insert("""
                INSERT INTO billable_concepts (charge_type, discipline_group_id, member_category_id, name, is_default)
                VALUES ('ACTIVITY', ?, ?, ?, ?)
                """, group, category, name, name == null);
        if (amount != null) price(concept, amount, "2026-11-01");
        return concept;
    }

    private void price(int concept, String amount, String from) {
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, ?, ?::date)",
                concept, new BigDecimal(amount), from);
    }

    private long enroll(int member, int group, Integer concept, LocalDate endedOn) {
        return insert("""
                INSERT INTO enrollments (member_id, discipline_group_id, concept_id, enrolled_on, ended_on)
                VALUES (?, ?, ?, DATE '2026-01-01', ?::date)
                """, member, group, concept, endedOn);
    }

    private void existingCharge(int member, Long enrollment, int concept, boolean cancelled) {
        jdbc.update("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, enrollment_id,
                                     concept_id, description, amount, income_account_id, status, cancelled_on)
                SELECT ?, id, person_id, ?::charge_type, ?, ?, 'Cargo previo', 10, ?, ?::charge_status, ?::date
                FROM members WHERE id = ?
                """, period, enrollment == null ? "MEMBERSHIP" : "ACTIVITY", enrollment, concept, account,
                cancelled ? "CANCELLED" : "PENDING", cancelled ? LocalDate.of(2026, 11, 16) : null, member);
    }

    private int chargeCount() {
        return jdbc.queryForObject("SELECT count(*) FROM charges WHERE billing_period_id = ?", Integer.class, period);
    }
}
