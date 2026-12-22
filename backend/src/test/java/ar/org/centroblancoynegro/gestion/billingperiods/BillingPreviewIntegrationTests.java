package ar.org.centroblancoynegro.gestion.billingperiods;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.servlet.http.Cookie;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(BillingPreviewIntegrationTests.FixedClock.class)
class BillingPreviewIntegrationTests {

    private static final Instant NOW = Instant.parse("2026-12-01T02:30:00Z");
    private static final String PATH = "/api/billing-periods";
    private static final String PREVIEW = PATH + "/2026/11/preview";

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

    private int period;
    private int category;
    private int account;
    private int discipline;
    private int fee;
    private int adult;
    private int memberNumber = 994300;

    @BeforeEach
    void setUp() {
        // El reloj todavía está en noviembre en Buenos Aires.
        period = insert("INSERT INTO billing_periods (year, month, due_date) VALUES (2026, 11, DATE '2026-11-15')");
        account = insert("""
                INSERT INTO accounts (number_code, name, account_type, is_postable)
                VALUES ('9.9.9.43.001', 'Ingresos US-43', 'INCOME', true)
                """);
        category = category("Cadete US-43");
        discipline = insert("INSERT INTO disciplines (name, icon) VALUES ('Vóley US-43', 'tabler:ball-volleyball')");
        fee = membership(category);
        price(fee, "100.00", "2026-11-01");
        price(fee, "110.25", "2026-11-30");
        price(fee, "999.00", "2026-12-01");
        adult = member("Ana", "2008-11-30", category);
    }

    @Test
    void summarizesWhatWouldBeIssuedByConceptWithCurrentPricesAndTariffPrecedence() throws Exception {
        int active = category("Activo US-43");
        int activeFee = membership(active);
        price(activeFee, "200.00", "2026-11-01");
        member("Bruno", "1980-01-01", active);

        int fixedGroup = group("Sub-14", 11);
        activity(fixedGroup, null, null, "90");
        activity(fixedGroup, category, "Cadete", "80");
        int fixed = activity(fixedGroup, null, "Media cuota", "45");
        enroll(adult, fixedGroup, fixed);

        int rateGroup = group("Sub-18", 11);
        activity(rateGroup, null, null, "90");
        int rate = activity(rateGroup, category, "Cadete", "80");
        int inactive = activity(rateGroup, null, "Media cuota", "45");
        jdbc.update("UPDATE billable_concepts SET is_active = false WHERE id = ?", inactive);
        enroll(adult, rateGroup, inactive);
        int second = member("Carla", "2000-01-01", category);
        enroll(second, rateGroup, null);

        int fallbackGroup = group("Escuela", 11);
        int fallback = activity(fallbackGroup, null, null, "60");
        int inactiveRate = activity(fallbackGroup, category, "Cadete", "50");
        jdbc.update("UPDATE billable_concepts SET is_active = false WHERE id = ?", inactiveRate);
        enroll(adult, fallbackGroup, null);

        preview("STAFF").andExpect(status().isOk())
                .andExpect(jsonPath("$.period.id").value(period))
                .andExpect(jsonPath("$.period.status").value("OPEN"))
                .andExpect(jsonPath("$.period.generatedAt").value(nullValue()))
                .andExpect(jsonPath("$.membership.count").value(3))
                .andExpect(jsonPath("$.membership.total").value(420.50))
                .andExpect(jsonPath("$.activity.count").value(4))
                .andExpect(jsonPath("$.activity.total").value(265))
                .andExpect(jsonPath("$.concepts.length()").value(5))
                .andExpect(jsonPath("$.concepts[0].conceptId").value(activeFee))
                .andExpect(jsonPath("$.concepts[0].conceptName").value("Cuota societaria - Activo US-43"))
                .andExpect(jsonPath("$.concepts[0].chargeType").value("MEMBERSHIP"))
                .andExpect(jsonPath("$.concepts[1].conceptId").value(fee))
                .andExpect(jsonPath("$.concepts[1].count").value(2))
                .andExpect(jsonPath("$.concepts[1].unitAmount").value(110.25))
                .andExpect(jsonPath("$.concepts[1].total").value(220.50))
                .andExpect(jsonPath("$.concepts[2].conceptId").value(fallback))
                .andExpect(jsonPath("$.concepts[2].conceptName").value("Vóley US-43 - Escuela"))
                .andExpect(jsonPath("$.concepts[3].conceptId").value(fixed))
                .andExpect(jsonPath("$.concepts[3].conceptName").value("Vóley US-43 - Sub-14 - Media cuota"))
                .andExpect(jsonPath("$.concepts[4].conceptId").value(rate))
                .andExpect(jsonPath("$.concepts[4].chargeType").value("ACTIVITY"))
                .andExpect(jsonPath("$.concepts[4].count").value(2))
                .andExpect(jsonPath("$.concepts[4].total").value(160))
                .andExpect(jsonPath("$.zeroPriceCount").value(0))
                .andExpect(jsonPath("$.alreadyIssuedCount").value(0))
                .andExpect(jsonPath("$.missingPrice.length()").value(0))
                .andExpect(jsonPath("$.pendingReclassification.length()").value(0))
                .andExpect(jsonPath("$.readyToGenerate").value(true));

        assertThat(chargeCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT status::text FROM billing_periods WHERE id = ?", String.class, period))
                .isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("SELECT generated_at FROM billing_periods WHERE id = ?", Object.class, period))
                .isNull();

        // La generación emite exactamente lo que mostró la previa.
        generate().andExpect(status().isOk())
                .andExpect(jsonPath("$.issued").value(7))
                .andExpect(jsonPath("$.totalAmount").value(685.50));
    }

    @Test
    void leavesOutIssuedCancelledInactiveUnbilledAndZeroPriceCharges() throws Exception {
        int group = group("General", 11);
        int general = activity(group, null, null, "50");
        int cancelled = member("Ya anulado", "1990-01-01", category);
        long cancelledEnrollment = enroll(cancelled, group, null);
        existingCharge(cancelled, null, fee, true);
        existingCharge(cancelled, cancelledEnrollment, general, true);
        existingCharge(adult, null, fee, false);
        long issued = enroll(adult, group, null);
        existingCharge(adult, issued, general, false);

        int notBilled = group("Verano", 1);
        activity(notBilled, null, null, "40");
        enroll(adult, notBilled, null);
        int zero = group("Gratuito", 11);
        activity(zero, null, null, "0");
        enroll(adult, zero, null);
        int other = member("Sigue activo", "1990-01-01", category);
        enroll(other, zero, null);
        int inactiveMember = member("Dado de baja", "1990-01-01", category);
        jdbc.update("UPDATE members SET status = 'INACTIVE', left_on = DATE '2026-10-01' WHERE id = ?", inactiveMember);
        enroll(inactiveMember, group, null);
        enroll(other, group, null);

        preview("ADMIN").andExpect(status().isOk())
                .andExpect(jsonPath("$.membership.count").value(1))
                .andExpect(jsonPath("$.membership.total").value(110.25))
                .andExpect(jsonPath("$.activity.count").value(1))
                .andExpect(jsonPath("$.activity.total").value(50))
                .andExpect(jsonPath("$.concepts.length()").value(2))
                .andExpect(jsonPath("$.zeroPriceCount").value(2))
                .andExpect(jsonPath("$.alreadyIssuedCount").value(2))
                .andExpect(jsonPath("$.readyToGenerate").value(true));
    }

    @Test
    void reportsMissingDataWithoutBlockingThePreview() throws Exception {
        int minor = member("Sin responsable", "2014-03-01", category);
        int manual = member("Categoría fijada", "1980-01-01", category);
        jdbc.update("UPDATE members SET category_overridden = true WHERE id = ?", manual);
        jdbc.update("UPDATE member_categories SET min_age = 10, max_age = 18 WHERE id = ?", category);
        int pending = member("Reclasificar", "1980-01-01", category);
        int incomplete = group("Incompleto", 11);
        jdbc.update("UPDATE discipline_groups SET income_account_id = NULL WHERE id = ?", incomplete);
        int concept = activity(incomplete, null, null, null);
        enroll(adult, incomplete, null);
        enroll(minor, incomplete, null);
        int free = group("Gratuito sin cuenta", 11);
        jdbc.update("UPDATE discipline_groups SET income_account_id = NULL WHERE id = ?", free);
        activity(free, null, null, "0");
        enroll(adult, free, null);

        preview("STAFF").andExpect(status().isOk())
                .andExpect(jsonPath("$.missingPrice.length()").value(1))
                .andExpect(jsonPath("$.missingPrice[0].conceptId").value(concept))
                .andExpect(jsonPath("$.missingPrice[0].conceptName").value("Vóley US-43 - Incompleto"))
                .andExpect(jsonPath("$.missingPrice[0].affected").value(2))
                .andExpect(jsonPath("$.missingAccount.length()").value(1))
                .andExpect(jsonPath("$.missingAccount[0].conceptId").value(concept))
                .andExpect(jsonPath("$.missingAccount[0].affected").value(2))
                .andExpect(jsonPath("$.minorsWithoutGuardian.length()").value(1))
                .andExpect(jsonPath("$.minorsWithoutGuardian[0].memberId").value(minor))
                .andExpect(jsonPath("$.minorsWithoutGuardian[0].name").value("US-43, Sin responsable"))
                .andExpect(jsonPath("$.pendingReclassification.length()").value(1))
                .andExpect(jsonPath("$.pendingReclassification[0].memberId").value(pending))
                .andExpect(jsonPath("$.pendingReclassification[0].category").value("Cadete US-43"))
                .andExpect(jsonPath("$.pendingReclassification[0].age").value(46))
                .andExpect(jsonPath("$.zeroPriceCount").value(1))
                // Los cargos con faltantes no se cuentan entre los que se emitirían.
                .andExpect(jsonPath("$.membership.count").value(3))
                .andExpect(jsonPath("$.activity.count").value(0))
                .andExpect(jsonPath("$.concepts.length()").value(1))
                .andExpect(jsonPath("$.readyToGenerate").value(false));
        assertThat(chargeCount()).isZero();
    }

    @Test
    void generatedPeriodShowsWhatIsLeftButIsNotReady() throws Exception {
        generate().andExpect(status().isOk());
        int late = member("Socio nuevo", "1990-01-01", category);

        preview("STAFF").andExpect(status().isOk())
                .andExpect(jsonPath("$.period.status").value("GENERATED"))
                .andExpect(jsonPath("$.period.generatedAt").value(NOW.toString()))
                .andExpect(jsonPath("$.alreadyIssuedCount").value(1))
                .andExpect(jsonPath("$.membership.count").value(1))
                .andExpect(jsonPath("$.readyToGenerate").value(false));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM charges WHERE member_id = ?", Integer.class, late))
                .isZero();
    }

    @Test
    void enforcesPeriodWindowAndPermissions() throws Exception {
        problem(mvc.perform(get(PATH + "/2026/10/preview").with(user("secretaria").roles("STAFF"))),
                409, "PERIOD_OUT_OF_RANGE");
        problem(mvc.perform(get(PATH + "/2027/1/preview").with(user("secretaria").roles("STAFF"))),
                409, "PERIOD_OUT_OF_RANGE");
        problem(mvc.perform(get(PATH + "/2026/12/preview").with(user("secretaria").roles("STAFF"))),
                404, "PERIOD_NOT_FOUND");
        problem(preview("ACCOUNTANT"), 403, "FORBIDDEN");
        problem(mvc.perform(get(PREVIEW)), 401, "UNAUTHENTICATED");

        insert("INSERT INTO billing_periods (year, month, due_date) VALUES (2026, 12, DATE '2026-12-15')");
        mvc.perform(get(PATH + "/2026/12/preview").with(user("secretaria").roles("STAFF")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.month").value(12))
                .andExpect(jsonPath("$.membership.total").value(110.25));
    }

    private ResultActions preview(String role) throws Exception {
        return mvc.perform(get(PREVIEW).with(user("operador").roles(role)));
    }

    private ResultActions generate() throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return mvc.perform(post(PATH + "/2026/11/generate").with(user("operador").roles("STAFF"))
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

    private int category(String name) {
        return insert("INSERT INTO member_categories (name, income_account_id) VALUES (?, ?)", name, account);
    }

    private int membership(int memberCategory) {
        return insert("""
                INSERT INTO billable_concepts (charge_type, member_category_id, is_default)
                VALUES ('MEMBERSHIP', ?, true)
                """, memberCategory);
    }

    private int member(String name, String birthDate, int memberCategory) {
        int person = insert("INSERT INTO people (first_name, last_name, birth_date) VALUES (?, 'US-43', ?::date)",
                name, birthDate);
        return insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-01')
                """, person, memberNumber++, memberCategory);
    }

    private int group(String name, int month) {
        int group = insert("""
                INSERT INTO discipline_groups (discipline_id, name, income_account_id) VALUES (?, ?, ?)
                """, discipline, name, account);
        jdbc.update("INSERT INTO group_billing_months (discipline_group_id, month) VALUES (?, ?)", group, month);
        return group;
    }

    private int activity(int group, Integer memberCategory, String name, String amount) {
        int concept = insert("""
                INSERT INTO billable_concepts (charge_type, discipline_group_id, member_category_id, name, is_default)
                VALUES ('ACTIVITY', ?, ?, ?, ?)
                """, group, memberCategory, name, name == null);
        if (amount != null) price(concept, amount, "2026-11-01");
        return concept;
    }

    private void price(int concept, String amount, String from) {
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, ?, ?::date)",
                concept, new BigDecimal(amount), from);
    }

    private long enroll(int member, int group, Integer concept) {
        return insert("""
                INSERT INTO enrollments (member_id, discipline_group_id, concept_id, enrolled_on)
                VALUES (?, ?, ?, DATE '2026-01-01')
                """, member, group, concept);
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
