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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-47: ver los cargos de un socio en su ficha. Corre contra la base de tests
 * con el reloj fijo en el 09/10/2026 a las 23:30 de Argentina, cuando en UTC
 * ya es 10/10. Los períodos se crean en años lejanos (2091 en adelante) para
 * no chocar con los que ya existan. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(MemberChargeIntegrationTests.FixedClock.class)
class MemberChargeIntegrationTests {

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
    private static final String ACCOUNT_STATUS = "/api/members/{id}/account-status";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private int categoryId;
    private int conceptId;
    private int incomeAccountId;
    private int paymentMethodId;
    private int financialAccountId;
    private int nextNumber = 990101;
    private int nextReceipt = 1;
    private MockHttpSession staff;
    private int memberId;
    private int memberPersonId;

    @BeforeEach
    void setUp() throws Exception {
        categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría US-47') RETURNING id", Integer.class);
        incomeAccountId = jdbc.queryForObject(
                "SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1", Integer.class);
        conceptId = jdbc.queryForObject("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES ('US47', 'Concepto US-47', 'OTHER', ?) RETURNING id
                """, Integer.class, incomeAccountId);
        paymentMethodId = jdbc.queryForObject(
                "INSERT INTO payment_methods (code, name) VALUES ('US47', 'Medio US-47') RETURNING id", Integer.class);
        financialAccountId = jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES ('Caja US-47', 'CASH', ?) RETURNING id
                """, Integer.class, incomeAccountId);
        staff = login("STAFF");
        memberPersonId = insertPerson("Socio", "US-47", LocalDate.of(1980, 5, 5));
        memberId = insertMember(memberPersonId, null);
    }

    // ---- Situación de cuenta -----------------------------------------------

    @ParameterizedTest
    @CsvSource({"-1, UP_TO_DATE", "0, UP_TO_DATE", "1, GRACE", "10, GRACE", "11, DELINQUENT"})
    void accountStatus_classifiesPendingChargeUsingTheClubDate(int days, String expectedStatus) throws Exception {
        jdbc.update("UPDATE club_settings SET grace_period_days = 10");
        LocalDate dueDate = TODAY.minusDays(days);
        int periodId = period(2091, 1, TODAY.minusDays(40));
        charge(periodId, "Vencimiento propio", "11500.75", dueDate);

        mvc.perform(get(ACCOUNT_STATUS, memberId).session(staff))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"status":"%s","daysOverdue":%d,"oldestDueDate":%s,"gracePeriodDays":10}
                        """.formatted(expectedStatus, Math.max(0, days),
                        days > 0 ? "\"" + dueDate + "\"" : "null"), JsonCompareMode.STRICT));
    }

    @Test
    void accountStatus_usesOldestPendingDueDateAndCurrentGracePeriodForInactiveMember() throws Exception {
        jdbc.update("UPDATE club_settings SET grace_period_days = 0");
        int inactive = insertMember(insertPerson("Socio dado de baja", "US-62", null), TODAY.minusMonths(1));
        LocalDate dueDate = TODAY.minusDays(5);
        int oldPeriod = period(2091, 1, dueDate);
        int earlierPeriod = period(2091, 2, TODAY.minusDays(40));
        int nextPeriod = period(2091, 3, TODAY.plusDays(5));
        insertCharge(inactive, memberPersonId, oldPeriod, "Pendiente anterior", "110.50", null);
        insertCharge(inactive, memberPersonId, nextPeriod, "Pendiente futuro", "80.00", null);
        paid(insertCharge(inactive, memberPersonId, earlierPeriod, "Pagado", "30.00", null), TODAY);
        cancel(insertCharge(inactive, memberPersonId, earlierPeriod, "Anulado", "60.00", null), TODAY, "Error");
        charge(earlierPeriod, "De otro socio", "500.00", null);

        var request = get(ACCOUNT_STATUS, inactive).session(staff);
        mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELINQUENT"))
                .andExpect(jsonPath("$.daysOverdue").value(5))
                .andExpect(jsonPath("$.oldestDueDate").value(dueDate.toString()));

        jdbc.update("UPDATE club_settings SET grace_period_days = 5");
        mvc.perform(request)
                .andExpect(jsonPath("$.status").value("GRACE"))
                .andExpect(jsonPath("$.daysOverdue").value(5));
    }

    @Test
    void accountStatus_adminCanReadMemberWithoutCharges() throws Exception {
        mvc.perform(get(ACCOUNT_STATUS, memberId).session(login("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP_TO_DATE"))
                .andExpect(jsonPath("$.daysOverdue").value(0))
                .andExpect(jsonPath("$.oldestDueDate").value((Object) null));
    }

    @Test
    void accountStatus_unknownMemberReturnsProblemDetails() throws Exception {
        mvc.perform(get(ACCOUNT_STATUS, Integer.MAX_VALUE).session(staff))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void accountStatus_requiresAuthorizedSession() throws Exception {
        mvc.perform(get(ACCOUNT_STATUS, memberId))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get(ACCOUNT_STATUS, memberId).session(login("ACCOUNTANT")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    // ---- Pendientes --------------------------------------------------------

    @Test
    void pending_returnsAllOfThem_oldestPeriodFirst_withTheEffectiveDueDate_andTheTotal() throws Exception {
        int nov91 = period(2091, 11, LocalDate.of(2091, 11, 10));
        int aug92 = period(2092, 8, LocalDate.of(2092, 8, 10));
        int sep92 = period(2092, 9, LocalDate.of(2092, 9, 10));
        long raffle = charge(sep92, "Rifa aniversario", "11600.00", LocalDate.of(2092, 9, 20));
        long november = charge(nov91, "Cuota social - Noviembre 2091", "11500.00", null);
        long august = charge(aug92, "Cuota social - Agosto 2092", "11500.50", null);

        pending(staff)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items": [
                           {"id": %d, "period": {"year": 2091, "month": 11},
                            "description": "Cuota social - Noviembre 2091", "amount": 11500.00,
                            "dueDate": "2091-11-10", "inDebit": false},
                           {"id": %d, "period": {"year": 2092, "month": 8},
                            "description": "Cuota social - Agosto 2092", "amount": 11500.50,
                            "dueDate": "2092-08-10", "inDebit": false},
                           {"id": %d, "period": {"year": 2092, "month": 9},
                            "description": "Rifa aniversario", "amount": 11600.00,
                            "dueDate": "2092-09-20", "inDebit": false}],
                         "totalDue": 34600.50,
                         "billedTo": null,
                         "suggestedPayer": {"id": %d, "firstName": "Socio", "lastName": "US-47"}}
                        """.formatted(november, august, raffle, memberPersonId), JsonCompareMode.STRICT));
    }

    @Test
    void pending_samePeriod_isOrderedById() throws Exception {
        int p = period(2091, 3, LocalDate.of(2091, 3, 10));
        long first = charge(p, "Cuota social", "100.00", null);
        long second = charge(p, "Vóley", "200.00", null);

        pending(staff).andExpect(jsonPath("$.items[*].id", contains((int) first, (int) second)));
    }

    @Test
    void theTotalDue_addsOnlyThePending_notThePaidNorTheCancelled() throws Exception {
        int p1 = period(2091, 1, LocalDate.of(2091, 1, 10));
        int p2 = period(2091, 2, LocalDate.of(2091, 2, 10));
        int p3 = period(2091, 3, LocalDate.of(2091, 3, 10));
        long pending = charge(p3, "Pendiente", "1000.00", null);
        paid(charge(p1, "Pagado", "5000.00", null), LocalDate.of(2091, 1, 5));
        cancel(charge(p2, "Anulado", "7000.00", null), LocalDate.of(2091, 2, 1), "Duplicado");

        pending(staff)
                .andExpect(jsonPath("$.items[*].id", contains((int) pending)))
                .andExpect(jsonPath("$.totalDue").value(1000.0));
    }

    @Test
    void aMemberWithoutPendingCharges_getsAnEmptyListAndZero() throws Exception {
        pending(staff)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items": [], "totalDue": 0, "billedTo": null,
                         "suggestedPayer": {"id": %d, "firstName": "Socio", "lastName": "US-47"}}
                        """.formatted(memberPersonId), JsonCompareMode.STRICT));
    }

    @Test
    void onlyTheMembersOwnCharges_notThoseBilledToThemForAnotherMember() throws Exception {
        int p = period(2091, 4, LocalDate.of(2091, 4, 10));
        long own = charge(p, "Propio", "100.00", null);
        // Un hijo menor cuyos cargos quedan a nombre del socio.
        int childPerson = insertPerson("Hijo", "US-47", LocalDate.of(2015, 1, 1));
        int child = insertMember(childPerson, null);
        insertCharge(child, memberPersonId, p, "Del hijo", "300.00", null);

        pending(staff)
                .andExpect(jsonPath("$.items[*].id", contains((int) own)))
                .andExpect(jsonPath("$.totalDue").value(100.0));
    }

    // ---- A quién se le reclama --------------------------------------------

    @Test
    void aMinor_isBilledToTheCurrentPrimaryGuardian() throws Exception {
        int minorPerson = insertPerson("Lucía Belén", "Sosa Bianchi", LocalDate.of(2014, 3, 1));
        int minor = insertMember(minorPerson, null);
        int mother = insertPerson("Gabriela Noemí", "Bianchi", LocalDate.of(1982, 1, 1));
        int father = insertPerson("Marcelo", "Sosa", LocalDate.of(1980, 1, 1));
        guardian(minor, father, "Padre", false);
        guardian(minor, mother, "Madre", true);

        send(get(pendingUrl(minor)), staff)
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items": [], "totalDue": 0,
                         "billedTo": {"id": %d, "firstName": "Gabriela Noemí", "lastName": "Bianchi",
                                      "relationship": "Madre"},
                         "suggestedPayer": {"id": %d, "firstName": "Gabriela Noemí", "lastName": "Bianchi"}}
                        """.formatted(mother, mother), JsonCompareMode.STRICT));
    }

    @Test
    void aPrimaryGuardianWithoutRelationship_comesWithNull() throws Exception {
        int minor = insertMember(insertPerson("Menor", "US-47", LocalDate.of(2014, 3, 1)), null);
        int tutor = insertPerson("Tutor", "US-47", null);
        guardian(minor, tutor, null, true);

        send(get(pendingUrl(minor)), staff)
                .andExpect(jsonPath("$.billedTo.id").value(tutor))
                .andExpect(jsonPath("$.billedTo.relationship").doesNotExist());
    }

    /** Se mira la edad de hoy en Argentina: en UTC ya cumplió 18. */
    @Test
    void anAdult_comesWithoutBilledTo_evenIfTheyStillHaveAGuardian() throws Exception {
        int turnsEighteenTomorrow = insertMember(
                insertPerson("Cumple", "Mañana", TODAY.plusDays(1).minusYears(18)), null);
        int turnedEighteenToday = insertMember(insertPerson("Cumple", "Hoy", TODAY.minusYears(18)), null);
        int mother = insertPerson("Madre", "US-47", null);
        guardian(turnsEighteenTomorrow, mother, "Madre", true);
        guardian(turnedEighteenToday, mother, "Madre", true);

        send(get(pendingUrl(turnsEighteenTomorrow)), staff).andExpect(jsonPath("$.billedTo.id").value(mother));
        send(get(pendingUrl(turnedEighteenToday)), staff).andExpect(jsonPath("$.billedTo").value((Object) null));
    }

    @Test
    void aMinorWithoutPrimaryGuardian_comesWithoutBilledTo() throws Exception {
        int minor = insertMember(insertPerson("Menor", "US-47", LocalDate.of(2014, 3, 1)), null);
        guardian(minor, insertPerson("Abuela", "US-47", null), "Abuela", false);

        send(get(pendingUrl(minor)), staff).andExpect(jsonPath("$.billedTo").value((Object) null));
    }

    // ---- Histórico ---------------------------------------------------------

    @Test
    void history_bringsOnlyPaidAndCancelled_mostRecentPeriodFirst_withTheirDetails() throws Exception {
        int jul = period(2092, 7, LocalDate.of(2092, 7, 10));
        int apr = period(2092, 4, LocalDate.of(2092, 4, 10));
        int may = period(2092, 5, LocalDate.of(2092, 5, 10));
        charge(period(2092, 8, LocalDate.of(2092, 8, 10)), "Pendiente", "11500.00", null);
        long july = charge(jul, "Cuota social - Julio 2092", "11500.00", null);
        long payment = paid(july, LocalDate.of(2092, 8, 5));
        long april = charge(apr, "Cuota social - Abril 2092", "10900.00", null);
        cancel(april, LocalDate.of(2092, 4, 14), "Duplicado por error de emisión");
        long mayCharge = charge(may, "Cuota social - Mayo 2092", "10900.00", null);
        long mayPayment = paid(mayCharge, LocalDate.of(2092, 7, 8));

        history(staff, "")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items": [
                           {"id": %d, "period": {"year": 2092, "month": 7},
                            "description": "Cuota social - Julio 2092", "amount": 11500.00, "status": "PAID",
                            "paidOn": "2092-08-05", "paymentId": %d, "cancelledOn": null, "cancelledReason": null},
                           {"id": %d, "period": {"year": 2092, "month": 5},
                            "description": "Cuota social - Mayo 2092", "amount": 10900.00, "status": "PAID",
                            "paidOn": "2092-07-08", "paymentId": %d, "cancelledOn": null, "cancelledReason": null},
                           {"id": %d, "period": {"year": 2092, "month": 4},
                            "description": "Cuota social - Abril 2092", "amount": 10900.00, "status": "CANCELLED",
                            "paidOn": null, "paymentId": null, "cancelledOn": "2092-04-14",
                            "cancelledReason": "Duplicado por error de emisión"}],
                         "page": 0, "size": 5, "total": 3}
                        """.formatted(july, payment, mayCharge, mayPayment, april), JsonCompareMode.STRICT));
    }

    @Test
    void history_paginatesByFive_andCountsAll() throws Exception {
        List<Long> ids = new java.util.ArrayList<>();
        for (int month = 1; month <= 12; month++) {
            long id = charge(period(2093, month, LocalDate.of(2093, month, 10)), "Cuota " + month, "100.00", null);
            paid(id, LocalDate.of(2093, month, 5));
            ids.add(id);
        }

        history(staff, "")
                .andExpect(jsonPath("$.items[*].period.month", contains(12, 11, 10, 9, 8)))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.total").value(12));
        history(staff, "?page=2")
                .andExpect(jsonPath("$.items[*].period.month", contains(2, 1)))
                .andExpect(jsonPath("$.page").value(2));
        history(staff, "?page=3")
                .andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.total").value(12));
    }

    @Test
    void history_canBeReversed_andWithinAPeriodGoesById() throws Exception {
        int older = period(2091, 5, LocalDate.of(2091, 5, 10));
        int newer = period(2091, 6, LocalDate.of(2091, 6, 10));
        long a = charge(newer, "A", "100.00", null);
        long b = charge(older, "B", "100.00", null);
        long c = charge(newer, "C", "100.00", null);
        for (long id : List.of(a, b, c)) {
            paid(id, LocalDate.of(2091, 6, 20));
        }

        history(staff, "?direction=asc").andExpect(jsonPath("$.items[*].id", contains((int) b, (int) a, (int) c)));
        history(staff, "?direction=desc").andExpect(jsonPath("$.items[*].id", contains((int) c, (int) a, (int) b)));
        history(staff, "").andExpect(jsonPath("$.items[*].id", contains((int) c, (int) a, (int) b)));
    }

    /** Los pendientes no dependen de la página del histórico. */
    @Test
    void walkingTheHistoryPages_doesNotHideAnyPending() throws Exception {
        for (int month = 1; month <= 8; month++) {
            long id = charge(period(2093, month, LocalDate.of(2093, month, 10)), "Pagado " + month, "100.00", null);
            paid(id, LocalDate.of(2093, month, 5));
        }
        long first = charge(period(2093, 9, LocalDate.of(2093, 9, 10)), "Pendiente 9", "100.00", null);
        long second = charge(period(2093, 10, LocalDate.of(2093, 10, 10)), "Pendiente 10", "100.00", null);

        history(staff, "?page=1").andExpect(jsonPath("$.items", hasSize(3)));
        pending(staff).andExpect(jsonPath("$.items[*].id", contains((int) first, (int) second)));
    }

    @Test
    void consultingDoesNotModifyAnyCharge() throws Exception {
        int p = period(2091, 7, LocalDate.of(2091, 7, 10));
        charge(p, "Pendiente", "100.00", null);
        paid(charge(period(2091, 8, LocalDate.of(2091, 8, 10)), "Pagado", "200.00", null), LocalDate.of(2091, 8, 2));
        List<Map<String, Object>> before = snapshot();

        pending(staff).andExpect(status().isOk());
        history(staff, "").andExpect(status().isOk());
        history(staff, "?direction=asc&page=1").andExpect(status().isOk());

        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void anInactiveMember_canStillBeConsulted() throws Exception {
        int inactive = insertMember(insertPerson("Baja", "US-47", LocalDate.of(1970, 1, 1)), LocalDate.of(2026, 6, 30));
        long id = insertCharge(inactive, memberPersonId, period(2091, 9, LocalDate.of(2091, 9, 10)), "Deuda",
                "100.00", null);

        send(get(pendingUrl(inactive)), staff).andExpect(jsonPath("$.items[*].id", contains((int) id)));
        send(get(historyUrl(inactive)), staff).andExpect(jsonPath("$.total").value(0));
    }

    // ---- Errores -----------------------------------------------------------

    @Test
    void unknownMember_isNotFound() throws Exception {
        expectProblem(send(get(pendingUrl(Integer.MAX_VALUE)), staff), 404, "MEMBER_NOT_FOUND");
        expectProblem(send(get(historyUrl(Integer.MAX_VALUE)), staff), 404, "MEMBER_NOT_FOUND");
    }

    @Test
    void anInvalidDirectionOrPage_isAValidationError() throws Exception {
        expectProblem(history(staff, "?direction=arriba"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("direction")));
        expectProblem(history(staff, "?page=-1"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("page")));
        expectProblem(history(staff, "?page=abc"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("page")));
        expectProblem(history(staff, "?direction=DESC&page=-2"), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("direction", "page")));
    }

    // ---- Permisos ----------------------------------------------------------

    @Test
    void theAdministratorCanSeeThem() throws Exception {
        MockHttpSession admin = login("ADMIN");
        pending(admin).andExpect(status().isOk());
        history(admin, "").andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTANT", "GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void otherRoles_areForbidden(String role) throws Exception {
        MockHttpSession session = login(role);
        expectProblem(pending(session), 403, "FORBIDDEN");
        expectProblem(history(session, ""), 403, "FORBIDDEN");
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        expectProblem(mvc.perform(get(pendingUrl(memberId))), 401, "UNAUTHENTICATED");
        expectProblem(mvc.perform(get(historyUrl(memberId))), 401, "UNAUTHENTICATED");
    }

    // ---- Ayudas ------------------------------------------------------------

    private static String pendingUrl(int memberId) {
        return "/api/members/" + memberId + "/charges/pending";
    }

    private static String historyUrl(int memberId) {
        return "/api/members/" + memberId + "/charges/history";
    }

    private ResultActions pending(MockHttpSession session) throws Exception {
        return send(get(pendingUrl(memberId)), session);
    }

    private ResultActions history(MockHttpSession session, String query) throws Exception {
        return send(get(historyUrl(memberId) + query), session);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, MockHttpSession session) throws Exception {
        return mvc.perform(request.session(session));
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us47." + role.toLowerCase() + "@test.com";
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?) RETURNING id", Integer.class, role);
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, personId, email, passwordEncoder.encode(PASSWORD));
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

    private int insertPerson(String firstName, String lastName, LocalDate birthDate) {
        return jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name, birth_date) VALUES (?, ?, ?) RETURNING id",
                Integer.class, firstName, lastName, birthDate == null ? null : Date.valueOf(birthDate));
    }

    private int insertMember(int personId, LocalDate leftOn) {
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, ?, ?, ?::member_status, DATE '2020-01-01', ?) RETURNING id
                """, Integer.class, personId, nextNumber++, categoryId, leftOn == null ? "ACTIVE" : "INACTIVE",
                leftOn == null ? null : Date.valueOf(leftOn));
    }

    private void guardian(int member, int personId, String relationship, boolean primary) {
        jdbc.update("""
                INSERT INTO member_guardians (member_id, guardian_person_id, relationship, is_primary)
                VALUES (?, ?, ?, ?)
                """, member, personId, relationship, primary);
    }

    private int period(int year, int month, LocalDate dueDate) {
        return jdbc.queryForObject("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (?, ?, ?) RETURNING id
                """, Integer.class, year, month, Date.valueOf(dueDate));
    }

    private long charge(int periodId, String description, String amount, LocalDate dueDate) {
        return insertCharge(memberId, memberPersonId, periodId, description, amount, dueDate);
    }

    private long insertCharge(int member, int billedTo, int periodId, String description, String amount,
                              LocalDate dueDate) {
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id, due_date)
                VALUES (?, ?, ?, 'OTHER', ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, periodId, member, billedTo, conceptId, description, new BigDecimal(amount),
                incomeAccountId, dueDate == null ? null : Date.valueOf(dueDate));
    }

    /** Lo paga con un pago propio. Devuelve el id del pago. */
    private long paid(long chargeId, LocalDate paidOn) {
        long paymentId = jdbc.queryForObject("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount)
                SELECT ?, ?, ?, ?, amount + 1 FROM charges WHERE id = ? RETURNING id
                """, Long.class, "US47-" + nextReceipt++, paymentMethodId, financialAccountId, Date.valueOf(paidOn),
                chargeId);
        jdbc.update("UPDATE charges SET status = 'PAID', payment_id = ? WHERE id = ?", paymentId, chargeId);
        return paymentId;
    }

    private void cancel(long chargeId, LocalDate on, String reason) {
        jdbc.update("""
                UPDATE charges SET status = 'CANCELLED', cancelled_on = ?, cancelled_reason = ? WHERE id = ?
                """, Date.valueOf(on), reason, chargeId);
    }

    private List<Map<String, Object>> snapshot() {
        return jdbc.queryForList("""
                SELECT id, status::text, amount, payment_id, due_date, cancelled_on, cancelled_reason, description
                FROM charges ORDER BY id
                """);
    }
}
