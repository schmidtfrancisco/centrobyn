package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountController;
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
import java.util.ArrayList;
import java.util.List;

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
 * US-109: resumen de una cuenta financiera. El reloj está fijo en el 31/08/2093 a
 * las 23:30 de Argentina, cuando en UTC ya es septiembre. Cada test se deshace al
 * terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(AccountStatementIntegrationTests.FixedClock.class)
class AccountStatementIntegrationTests {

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
    private int member;
    private int june;
    private int receipts;
    private MockHttpSession accountant;

    @BeforeEach
    void setUp() throws Exception {
        fees = account("9.9", "Cuotas US-109", "INCOME");
        sports = account("9.10", "Deportes US-109", "INCOME");
        wages = account("9.11", "Sueldos US-109", "EXPENSE");
        cash = financialAccount("Caja US-109");
        bank = financialAccount("Banco US-109");
        method = insert("INSERT INTO payment_methods (code, name) VALUES ('US109', 'Medio US-109') RETURNING id");
        int category = insert("INSERT INTO member_categories (name) VALUES ('Categoría US-109') RETURNING id");
        member = insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 991090, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, person("Socio"), category);
        june = insert("INSERT INTO billing_periods (year, month, due_date) VALUES (2093, 6, DATE '2093-06-10') RETURNING id");
        accountant = login("ACCOUNTANT");
    }

    // ---- Qué se ve ---------------------------------------------------------

    @Test
    void theReport_hasTheWholeContract() throws Exception {
        income(fees, cash, "2093-07-15", "De julio", "1000", null);
        String receipt = receipt("ACTIVE", AUGUST, cash, charge(fees, "Cuota", "300.50"));
        transfer(cash, bank, "2093-08-20", "Depósito", "200");
        expense(cash, "2093-08-25", "Luz", "50", "B 0001-00000123");

        report("financialAccountId=" + cash).andExpect(status().isOk()).andExpect(content().json("""
                {"from": "2093-08-01", "to": "2093-08-31",
                 "financialAccount": {"id": %d, "name": "Caja US-109", "isActive": true},
                 "openingBalance": 1000.00, "totalIn": 300.50, "totalOut": 250.00, "closingBalance": 1050.50,
                 "items": [{"date": "2093-08-10", "detail": "Cobro a socios", "reference": "%s",
                            "counterpartAccount": null, "amountIn": 300.50, "amountOut": null, "balance": 1300.50},
                           {"date": "2093-08-20", "detail": "Depósito", "reference": null,
                            "counterpartAccount": {"id": %d, "name": "Banco US-109"},
                            "amountIn": null, "amountOut": 200.00, "balance": 1100.50},
                           {"date": "2093-08-25", "detail": "Luz", "reference": "B 0001-00000123",
                            "counterpartAccount": null, "amountIn": null, "amountOut": 50.00, "balance": 1050.50}],
                 "page": 0, "size": 25, "total": 3}
                """.formatted(cash, receipt, bank), JsonCompareMode.STRICT));
    }

    @Test
    void withoutMovements_theOpeningEqualsTheClosing() throws Exception {
        income(fees, cash, "2093-07-15", "De julio", "80", null);

        report("financialAccountId=" + cash).andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.openingBalance").value(80))
                .andExpect(jsonPath("$.totalIn").value(0))
                .andExpect(jsonPath("$.totalOut").value(0))
                .andExpect(jsonPath("$.closingBalance").value(80));
    }

    /** De la más antigua a la más reciente; en el mismo día, primero las entradas. */
    @Test
    void theLines_goByDate_inFirst() throws Exception {
        expense(cash, "2093-08-05", "Salida del 5", "1", null);
        income(fees, cash, "2093-08-05", "Entrada del 5", "2", null);
        expense(cash, "2093-08-04", "Salida del 4", "3", null);
        income(fees, cash, "2093-08-06", "Entrada del 6", "4", null);

        report("financialAccountId=" + cash).andExpect(jsonPath("$.items[*].detail",
                contains("Salida del 4", "Entrada del 5", "Salida del 5", "Entrada del 6")));
    }

    @Test
    void transfers_withoutDescription_sayTransfer_andShowTheOtherAccount() throws Exception {
        transfer(bank, cash, AUGUST, null, "500");
        transfer(cash, bank, "2093-08-11", "  ", "100");

        report("financialAccountId=" + cash)
                .andExpect(jsonPath("$.items[*].detail", contains("Transferencia", "Transferencia")))
                .andExpect(jsonPath("$.items[*].counterpartAccount.id", contains(bank, bank)))
                .andExpect(jsonPath("$.items[0].amountIn").value(500))
                .andExpect(jsonPath("$.items[1].amountOut").value(100));
        report("financialAccountId=" + bank)
                .andExpect(jsonPath("$.items[*].counterpartAccount.name", contains("Caja US-109", "Caja US-109")))
                .andExpect(jsonPath("$.items[0].amountOut").value(500))
                .andExpect(jsonPath("$.items[1].amountIn").value(100));
    }

    // ---- Qué entra y qué no ------------------------------------------------

    @Test
    void aReceipt_isOneLine_forItsTotal() throws Exception {
        String receipt = receipt("ACTIVE", AUGUST, cash, charge(fees, "Cuota", "300"), charge(sports, "Fútbol", "70"));

        report("financialAccountId=" + cash).andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].reference").value(receipt))
                .andExpect(jsonPath("$.items[0].amountIn").value(370))
                .andExpect(jsonPath("$.totalIn").value(370));
    }

    @Test
    void anIncome_bringsItsReceipt() throws Exception {
        income(fees, cash, AUGUST, "Alquiler", "45", "I-900001");

        report("financialAccountId=" + cash).andExpect(jsonPath("$.items[0].reference").value("I-900001"))
                .andExpect(jsonPath("$.items[0].detail").value("Alquiler"));
    }

    @Test
    void cancelledMovements_andOtherAccounts_doNotAppear_norChangeTheBalances() throws Exception {
        receipt("CANCELLED", AUGUST, cash, charge(fees, "Anulado", "300"));
        receipt("CANCELLED", "2093-07-10", cash, charge(fees, "Anulado antes", "300"));
        cancel(income(fees, cash, AUGUST, "Anulado", "10", null));
        cancel(expense(cash, "2093-07-01", "Anulado antes", "10", null));
        jdbc.update("""
                INSERT INTO account_transfers (from_financial_account_id, to_financial_account_id, transfer_date, amount,
                                               status, cancelled_on)
                VALUES (?, ?, ?, 500, 'CANCELLED', ?)
                """, cash, bank, LocalDate.parse(AUGUST), LocalDate.parse(AUGUST));
        income(fees, bank, AUGUST, "De otra cuenta", "1", null);

        report("financialAccountId=" + cash).andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.openingBalance").value(0))
                .andExpect(jsonPath("$.closingBalance").value(0));
    }

    // ---- Saldo de arranque -------------------------------------------------

    @Test
    void anOpeningBeforeThePeriod_isInTheOpeningBalance() throws Exception {
        opening(cash, "1000", "2093-07-01");
        expense(cash, "2093-07-20", "Julio", "100", null);

        report("financialAccountId=" + cash).andExpect(jsonPath("$.openingBalance").value(900))
                .andExpect(jsonPath("$.closingBalance").value(900))
                .andExpect(jsonPath("$.items", empty()));
    }

    @Test
    void anOpeningInsideThePeriod_isTheFirstLineOfItsDay() throws Exception {
        expense(cash, "2093-08-10", "Del mismo día", "100", null);
        income(fees, cash, "2093-08-10", "Entrada del mismo día", "10", null);
        income(fees, cash, "2093-08-09", "Del día anterior", "5", null);
        opening(cash, "1000", "2093-08-10");

        report("financialAccountId=" + cash)
                .andExpect(jsonPath("$.items[*].detail",
                        contains("Del día anterior", "Saldo de arranque", "Entrada del mismo día", "Del mismo día")))
                .andExpect(jsonPath("$.items[1].reference").doesNotExist())
                .andExpect(jsonPath("$.items[1].amountIn").value(1000))
                .andExpect(jsonPath("$.items[*].balance", contains(5.0, 1005.0, 1015.0, 915.0)))
                .andExpect(jsonPath("$.openingBalance").value(0))
                .andExpect(jsonPath("$.totalIn").value(1015))
                .andExpect(jsonPath("$.totalOut").value(100))
                .andExpect(jsonPath("$.closingBalance").value(915));
        // Las dos fechas incluidas.
        report("financialAccountId=" + cash + "&from=2093-08-10&to=2093-08-10")
                .andExpect(jsonPath("$.items[0].detail").value("Saldo de arranque"));
        report("financialAccountId=" + cash + "&from=2093-08-01&to=2093-08-10")
                .andExpect(jsonPath("$.items[1].detail").value("Saldo de arranque"));
    }

    @Test
    void aNegativeOpening_isAnOutflow() throws Exception {
        opening(cash, "-250", AUGUST);

        report("financialAccountId=" + cash).andExpect(jsonPath("$.items[0].amountIn").doesNotExist())
                .andExpect(jsonPath("$.items[0].amountOut").value(250))
                .andExpect(jsonPath("$.items[0].balance").value(-250))
                .andExpect(jsonPath("$.totalOut").value(250))
                .andExpect(jsonPath("$.closingBalance").value(-250));
    }

    @Test
    void aPeriodBeforeTheOpening_doesNotCountIt() throws Exception {
        opening(cash, "1000", AUGUST);

        report("financialAccountId=" + cash + "&from=2093-07-01&to=2093-07-31")
                .andExpect(jsonPath("$.openingBalance").value(0))
                .andExpect(jsonPath("$.closingBalance").value(0))
                .andExpect(jsonPath("$.items", empty()));
    }

    /** Hasta hoy, el saldo final es el del listado de cuentas financieras (US-67). */
    @Test
    void untilToday_theClosingMatchesTheAccountList() throws Exception {
        opening(cash, "1000", "2093-06-01");
        receipt("ACTIVE", "2093-06-10", cash, charge(fees, "Cuota", "300"), charge(sports, "Fútbol", "70"));
        expense(cash, "2093-07-10", "Luz", "45.25", null);
        transfer(cash, bank, AUGUST, null, "100");
        transfer(bank, cash, "2093-08-31", null, "10");
        income(fees, cash, "2093-08-31", "Hoy", "1.5", null);

        String body = mvc.perform(get(FinancialAccountController.PATH).session(accountant))
                .andReturn().getResponse().getContentAsString();
        List<Number> balances = com.jayway.jsonpath.JsonPath.read(body, "$[?(@.id == " + cash + ")].balance");
        assertThat(new BigDecimal(balances.get(0).toString())).isEqualByComparingTo("1236.25");
        report("financialAccountId=" + cash + "&from=2093-07-01&to=2093-08-31")
                .andExpect(jsonPath("$.openingBalance").value(1370))
                .andExpect(jsonPath("$.closingBalance").value(1236.25));
    }

    @Test
    void anInactiveAccount_canBeSeen() throws Exception {
        jdbc.update("UPDATE financial_accounts SET is_active = FALSE WHERE id = ?", cash);

        report("financialAccountId=" + cash).andExpect(status().isOk())
                .andExpect(jsonPath("$.financialAccount.isActive").value(false));
    }

    // ---- Páginas -----------------------------------------------------------

    /** 60 líneas en la misma fecha: el desempate por tipo e id no repite ni saltea. */
    @Test
    void thePages_neitherRepeatNorSkipLines_andKeepTheBalances() throws Exception {
        for (int i = 1; i <= 30; i++) {
            income(fees, cash, AUGUST, "Entrada " + i, "2", null);
            expense(cash, AUGUST, "Salida " + i, "1", null);
        }

        List<String> seen = new ArrayList<>();
        List<Number> balances = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            String body = report("financialAccountId=" + cash + "&page=" + page)
                    .andExpect(jsonPath("$.page").value(page))
                    .andExpect(jsonPath("$.size").value(25))
                    .andExpect(jsonPath("$.total").value(60))
                    .andExpect(jsonPath("$.totalIn").value(60))
                    .andExpect(jsonPath("$.totalOut").value(30))
                    .andExpect(jsonPath("$.closingBalance").value(30))
                    .andExpect(jsonPath("$.items", hasSize(page < 2 ? 25 : 10)))
                    .andReturn().getResponse().getContentAsString();
            seen.addAll(com.jayway.jsonpath.JsonPath.read(body, "$.items[*].detail"));
            balances.addAll(com.jayway.jsonpath.JsonPath.read(body, "$.items[*].balance"));
        }
        assertThat(seen).doesNotHaveDuplicates().hasSize(60);
        // Las 30 entradas primero (2, 4 … 60) y después las salidas (59 … 30).
        assertThat(balances.get(29).doubleValue()).isEqualTo(60);
        assertThat(balances.get(59).doubleValue()).isEqualTo(30);
        report("financialAccountId=" + cash + "&page=3").andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.total").value(60));
    }

    @ParameterizedTest
    @ValueSource(ints = {50, 100})
    void theOtherPageSizes(int size) throws Exception {
        for (int i = 1; i <= 60; i++) {
            income(fees, cash, AUGUST, "Ingreso " + i, "1", null);
        }

        report("financialAccountId=" + cash + "&size=" + size).andExpect(jsonPath("$.size").value(size))
                .andExpect(jsonPath("$.items", hasSize(Math.min(size, 60))));
    }

    // ---- Elegir período ----------------------------------------------------

    @Test
    void theRange_includesBothDates() throws Exception {
        income(fees, cash, "2093-07-09", "A", "1", null);
        income(fees, cash, "2093-07-10", "B", "2", null);
        income(fees, cash, "2093-07-20", "C", "4", null);
        income(fees, cash, "2093-07-21", "D", "8", null);

        report("financialAccountId=" + cash + "&from=2093-07-10&to=2093-07-20")
                .andExpect(jsonPath("$.from").value("2093-07-10"))
                .andExpect(jsonPath("$.to").value("2093-07-20"))
                .andExpect(jsonPath("$.items[*].detail", contains("B", "C")))
                .andExpect(jsonPath("$.openingBalance").value(1))
                .andExpect(jsonPath("$.totalIn").value(6))
                .andExpect(jsonPath("$.closingBalance").value(7));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "''                                                  | financialAccountId",
            "financialAccountId=                                 | financialAccountId",
            "financialAccountId=abc                              | financialAccountId",
            "financialAccountId=1&from=2093-08-02&to=2093-08-01  | from,to",
            "financialAccountId=1&from=2093-02-30                | from",
            "financialAccountId=1&to=31/08/2093                  | to",
            "financialAccountId=1&page=-1                        | page",
            "financialAccountId=1&size=30                        | size",
            "financialAccountId=1&size=x                         | size"})
    void invalidFilters_areRejected(String query, String fields) throws Exception {
        problem(report(query), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains((Object[]) fields.split(","))));
    }

    @Test
    void aMissingAccount_isNotFound() throws Exception {
        problem(report("financialAccountId=999999"), 404, "FINANCIAL_ACCOUNT_NOT_FOUND");
    }

    // ---- Permisos y escritura ----------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "STAFF"})
    void otherAllowedRoles_canSeeIt(String role) throws Exception {
        mvc.perform(get(URI.create(AccountStatementController.PATH + "?financialAccountId=" + cash))
                .session(login(role))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void theOtherRoles_areForbidden(String role) throws Exception {
        problem(mvc.perform(get(AccountStatementController.PATH).session(login(role))), 403, "FORBIDDEN");
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        problem(mvc.perform(get(AccountStatementController.PATH)), 401, "UNAUTHENTICATED");
    }

    @Test
    void consulting_changesNothing() throws Exception {
        receipt("ACTIVE", AUGUST, cash, charge(fees, "Cuota", "300"));
        expense(cash, AUGUST, "Luz", "45", null);
        transfer(cash, bank, AUGUST, null, "10");
        String before = snapshot();

        report("financialAccountId=" + cash + "&page=0&size=50");
        report("financialAccountId=" + bank + "&page=1&from=2093-01-01");

        assertThat(snapshot()).isEqualTo(before);
    }

    // ---- Auxiliares --------------------------------------------------------

    private ResultActions report(String query) throws Exception {
        return mvc.perform(get(URI.create(AccountStatementController.PATH + "?" + query)).session(accountant));
    }

    private static ResultActions problem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    private String snapshot() {
        return jdbc.queryForList("""
                SELECT 'P' || id || status || total_amount FROM payments
                UNION ALL SELECT 'C' || id || status || amount || coalesce(payment_id, 0) FROM charges
                UNION ALL SELECT 'T' || id || status || total_amount FROM cash_transactions
                UNION ALL SELECT 'X' || id || status || amount FROM account_transfers
                UNION ALL SELECT 'F' || id || is_active || opening_balance FROM financial_accounts
                ORDER BY 1
                """, String.class).toString();
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us109." + role.toLowerCase() + "@test.com";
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

    private void opening(int financialAccountId, String amount, String date) {
        jdbc.update("UPDATE financial_accounts SET opening_balance = ?, opening_date = ? WHERE id = ?",
                new BigDecimal(amount), LocalDate.parse(date), financialAccountId);
    }

    private int income(int accountId, int financialAccountId, String date, String description, String amount,
                       String receiptNumber) {
        return insert("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id, payment_method_id,
                                               transaction_date, description, total_amount, receipt_number)
                VALUES ('INCOME', ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, accountId, financialAccountId, method, LocalDate.parse(date), description,
                new BigDecimal(amount), receiptNumber);
    }

    private int expense(int financialAccountId, String date, String description, String amount,
                        String documentNumber) {
        return insert("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id, payment_method_id,
                                               transaction_date, description, total_amount, document_number)
                VALUES ('EXPENSE', ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, wages, financialAccountId, method, LocalDate.parse(date), description,
                new BigDecimal(amount), documentNumber);
    }

    private int transfer(int fromId, int toId, String date, String description, String amount) {
        return insert("""
                INSERT INTO account_transfers (from_financial_account_id, to_financial_account_id, transfer_date,
                                               amount, description)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, fromId, toId, LocalDate.parse(date), new BigDecimal(amount), description);
    }

    private void cancel(int transactionId) {
        jdbc.update("UPDATE cash_transactions SET status = 'CANCELLED', cancelled_on = transaction_date WHERE id = ?",
                transactionId);
    }

    private record Charge(int accountId, String description, BigDecimal amount) {
    }

    private static Charge charge(int accountId, String description, String amount) {
        return new Charge(accountId, description, new BigDecimal(amount));
    }

    /** Un recibo con cargos del período de junio del mismo socio; devuelve su número. */
    private String receipt(String status, String paidOn, int financialAccountId, Charge... charges) {
        String number = "S-9%05d".formatted(++receipts);
        BigDecimal total = List.of(charges).stream().map(Charge::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        int payment = insert("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount,
                                      status, cancelled_on)
                VALUES (?, ?, ?, ?, ?, ?::record_status, ?) RETURNING id
                """, number, method, financialAccountId, LocalDate.parse(paidOn), total, status,
                status.equals("CANCELLED") ? LocalDate.parse(paidOn) : null);
        int concept = insert("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES (?, ?, 'OTHER', ?) RETURNING id
                """, "US109-" + receipts, "Concepto US-109 " + receipts, fees);
        for (Charge charge : charges) {
            jdbc.update("""
                    INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                         description, amount, income_account_id, status, payment_id)
                    VALUES (?, ?, (SELECT person_id FROM members WHERE id = ?), 'OTHER', ?, ?, ?, ?, 'PAID', ?)
                    """, june, member, member, concept, charge.description(), charge.amount(), charge.accountId(),
                    payment);
        }
        return number;
    }
}
