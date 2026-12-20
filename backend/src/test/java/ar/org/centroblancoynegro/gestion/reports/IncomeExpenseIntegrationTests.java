package ar.org.centroblancoynegro.gestion.reports;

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

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-107: ingresos y egresos por cuenta. El reloj está fijo en el 31/08/2093 a las
 * 23:30 de Argentina, cuando en UTC ya es septiembre. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(IncomeExpenseIntegrationTests.FixedClock.class)
class IncomeExpenseIntegrationTests {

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
    private static final String AUGUST = "2093-08-10";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    private int fees;
    private int sports;
    private int wages;
    private int cash;
    private int bank;
    private int method;
    private int receipts;
    private MockHttpSession accountant;

    @BeforeEach
    void setUp() throws Exception {
        // Se cargan al revés del orden; 9.10 va después de 9.9.
        sports = account("9.10", "Deportes US-107", "INCOME");
        fees = account("9.9", "Cuotas US-107", "INCOME");
        wages = account("9.11", "Sueldos US-107", "EXPENSE");
        cash = financialAccount("Caja US-107");
        bank = financialAccount("Banco US-107");
        method = insert("INSERT INTO payment_methods (code, name) VALUES ('US107', 'Medio US-107') RETURNING id");
        accountant = login("ACCOUNTANT");
    }

    // ---- Qué se ve ---------------------------------------------------------

    @Test
    void theReport_hasTheWholeContract() throws Exception {
        transaction("INCOME", sports, AUGUST, "100.50");
        transaction("INCOME", fees, AUGUST, "200");
        transaction("INCOME", fees, "2093-08-20", "50");
        transaction("EXPENSE", wages, AUGUST, "400.25");
        jdbc.update("UPDATE accounts SET is_active = FALSE WHERE id = ?", sports);

        report("").andExpect(status().isOk()).andExpect(content().json("""
                {"from": "2093-08-01", "to": "2093-08-31",
                 "income": [{"account": {"id": %d, "numberCode": "9.9", "name": "Cuotas US-107", "isActive": true},
                             "amount": 250.00},
                            {"account": {"id": %d, "numberCode": "9.10", "name": "Deportes US-107",
                                         "isActive": false}, "amount": 100.50}],
                 "expenses": [{"account": {"id": %d, "numberCode": "9.11", "name": "Sueldos US-107",
                                           "isActive": true}, "amount": 400.25}],
                 "totalIncome": 350.50, "totalExpenses": 400.25, "result": -49.75}
                """.formatted(fees, sports, wages), JsonCompareMode.STRICT));
    }

    @Test
    void withoutMovements_theListsAreEmptyAndTheTotalsZero() throws Exception {
        report("").andExpect(status().isOk())
                .andExpect(jsonPath("$.income", empty()))
                .andExpect(jsonPath("$.expenses", empty()))
                .andExpect(jsonPath("$.totalIncome").value(0))
                .andExpect(jsonPath("$.totalExpenses").value(0))
                .andExpect(jsonPath("$.result").value(0));
    }

    /** Cambiarle el tipo a la cuenta no cambia lo ya registrado. */
    @Test
    void theSideComesFromTheMovement_notFromTheAccountType() throws Exception {
        transaction("INCOME", fees, AUGUST, "10");
        jdbc.update("UPDATE accounts SET account_type = 'EXPENSE' WHERE id = ?", fees);

        report("").andExpect(jsonPath("$.income[*].account.id", contains(fees)))
                .andExpect(jsonPath("$.expenses", empty()));
    }

    // ---- Qué suma y qué no -------------------------------------------------

    /** Un recibo de agosto con cuotas de junio: cada cargo en su cuenta, en agosto. */
    @Test
    void aReceipt_addsEachChargeToItsAccount_onThePaymentDate() throws Exception {
        receipt("ACTIVE", "2093-08-31", "300", "70");

        report("").andExpect(jsonPath("$.income[*].account.id", contains(fees, sports)))
                .andExpect(jsonPath("$.income[0].amount").value(300))
                .andExpect(jsonPath("$.income[1].amount").value(70))
                .andExpect(jsonPath("$.totalIncome").value(370));
        report("from=2093-06-01&to=2093-06-30").andExpect(jsonPath("$.income", empty()));
    }

    @Test
    void cancelledMovementsAndTransfers_doNotCount() throws Exception {
        receipt("CANCELLED", AUGUST, "300", "70");
        cancel(transaction("INCOME", fees, AUGUST, "10"));
        cancel(transaction("EXPENSE", wages, AUGUST, "20"));
        jdbc.update("""
                INSERT INTO account_transfers (from_financial_account_id, to_financial_account_id, transfer_date, amount)
                VALUES (?, ?, ?, 500)
                """, cash, bank, LocalDate.parse(AUGUST));

        report("").andExpect(jsonPath("$.income", empty()))
                .andExpect(jsonPath("$.expenses", empty()))
                .andExpect(jsonPath("$.result").value(0));
    }

    // ---- Elegir período y cuentas ------------------------------------------

    @Test
    void theRange_includesBothDates() throws Exception {
        transaction("INCOME", fees, "2093-07-09", "1");
        transaction("INCOME", fees, "2093-07-10", "2");
        transaction("INCOME", fees, "2093-07-20", "4");
        transaction("INCOME", fees, "2093-07-21", "8");

        report("from=2093-07-10&to=2093-07-20").andExpect(jsonPath("$.from").value("2093-07-10"))
                .andExpect(jsonPath("$.to").value("2093-07-20"))
                .andExpect(jsonPath("$.totalIncome").value(6));
        report("from=2093-07-10&to=2093-07-10").andExpect(jsonPath("$.totalIncome").value(2));
    }

    @Test
    void choosingAccounts_limitsTheListsAndTheTotals() throws Exception {
        transaction("INCOME", fees, AUGUST, "1");
        transaction("INCOME", sports, AUGUST, "2");
        transaction("EXPENSE", wages, AUGUST, "4");

        report("accountIds=" + sports + "," + wages)
                .andExpect(jsonPath("$.income[*].account.id", contains(sports)))
                .andExpect(jsonPath("$.expenses[*].account.id", contains(wages)))
                .andExpect(jsonPath("$.result").value(-2));
        report("accountIds=").andExpect(jsonPath("$.totalIncome").value(3));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "from=2093-08-02&to=2093-08-01 | from,to",
            "from=2093-02-30               | from",
            "to=31/08/2093                 | to",
            "from=&to=x                    | from,to",
            "from=%2B12093-01-01           | from",
            "accountIds=1,,2               | accountIds",
            "accountIds=abc                | accountIds"})
    void invalidFilters_areRejected(String query, String fields) throws Exception {
        problem(report(query), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains((Object[]) fields.split(","))));
    }

    // ---- Permisos ----------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "STAFF"})
    void otherAllowedRoles_canSeeIt(String role) throws Exception {
        mvc.perform(get(IncomeExpenseController.PATH).session(login(role))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void theOtherRoles_areForbidden(String role) throws Exception {
        problem(mvc.perform(get(IncomeExpenseController.PATH).session(login(role))), 403, "FORBIDDEN");
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        problem(mvc.perform(get(IncomeExpenseController.PATH)), 401, "UNAUTHENTICATED");
    }

    // ---- Auxiliares --------------------------------------------------------

    private ResultActions report(String query) throws Exception {
        return mvc.perform(get(URI.create(IncomeExpenseController.PATH + "?" + query)).session(accountant));
    }

    private static ResultActions problem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us107." + role.toLowerCase() + "@test.com";
        int userId = insert("INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                person(role), email, passwordEncoder.encode(PASSWORD));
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

    private int person(String lastName) {
        return insert("INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?) RETURNING id", lastName);
    }

    private int account(String numberCode, String name, String type) {
        return insert("""
                INSERT INTO accounts (number_code, name, account_type, is_postable)
                VALUES (?, ?, ?::account_type, TRUE) RETURNING id
                """, numberCode, name, type);
    }

    private int financialAccount(String name) {
        return insert("""
                INSERT INTO financial_accounts (name, account_type, account_id) VALUES (?, 'CASH', ?) RETURNING id
                """, name, fees);
    }

    private int transaction(String direction, int accountId, String date, String amount) {
        return insert("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id, payment_method_id,
                                               transaction_date, description, total_amount)
                VALUES (?::transaction_direction, ?, ?, ?, ?, 'Prueba', ?) RETURNING id
                """, direction, accountId, cash, method, LocalDate.parse(date), new BigDecimal(amount));
    }

    private void cancel(int transactionId) {
        jdbc.update("UPDATE cash_transactions SET status = 'CANCELLED', cancelled_on = transaction_date WHERE id = ?",
                transactionId);
    }

    /** Un recibo con dos cargos del período de junio: uno de la cuenta de cuotas y otro de la de deportes. */
    private void receipt(String status, String paidOn, String feeAmount, String sportAmount) {
        int payment = insert("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount,
                                      status, cancelled_on)
                VALUES (?, ?, ?, ?, ?, ?::record_status, ?) RETURNING id
                """, "US107-" + ++receipts, method, cash, LocalDate.parse(paidOn),
                new BigDecimal(feeAmount).add(new BigDecimal(sportAmount)), status,
                status.equals("CANCELLED") ? LocalDate.parse(paidOn) : null);
        int category = insert("INSERT INTO member_categories (name) VALUES ('Categoría US-107') RETURNING id");
        int member = insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 991070, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, person("Socio"), category);
        int june = insert("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (2093, 6, DATE '2093-06-10') RETURNING id
                """);
        charge(payment, member, june, fees, feeAmount);
        charge(payment, member, june, sports, sportAmount);
    }

    private void charge(int payment, int member, int period, int accountId, String amount) {
        int concept = insert("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES (?, ?, 'OTHER', ?) RETURNING id
                """, "US107-" + accountId, "Concepto US-107 " + accountId, accountId);
        jdbc.update("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id, status, payment_id)
                VALUES (?, ?, (SELECT person_id FROM members WHERE id = ?), 'OTHER', ?, 'Cargo US-107', ?, ?,
                        'PAID', ?)
                """, period, member, member, concept, new BigDecimal(amount), accountId, payment);
    }
}
