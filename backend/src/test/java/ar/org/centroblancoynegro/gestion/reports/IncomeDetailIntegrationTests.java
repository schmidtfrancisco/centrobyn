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
 * US-108: ingresos detallados. El reloj está fijo en el 31/08/2093 a las 23:30 de
 * Argentina, cuando en UTC ya es septiembre. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(IncomeDetailIntegrationTests.FixedClock.class)
class IncomeDetailIntegrationTests {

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
        fees = account("9.9", "Cuotas US-108", "INCOME");
        sports = account("9.10", "Deportes US-108", "INCOME");
        wages = account("9.11", "Sueldos US-108", "EXPENSE");
        cash = financialAccount("Caja US-108");
        bank = financialAccount("Banco US-108");
        method = insert("INSERT INTO payment_methods (code, name) VALUES ('US108', 'Medio US-108') RETURNING id");
        int category = insert("INSERT INTO member_categories (name) VALUES ('Categoría US-108') RETURNING id");
        member = insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 991080, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, person("Socio"), category);
        june = insert("INSERT INTO billing_periods (year, month, due_date) VALUES (2093, 6, DATE '2093-06-10') RETURNING id");
        accountant = login("ACCOUNTANT");
    }

    // ---- Qué se ve ---------------------------------------------------------

    @Test
    void theReport_hasTheWholeContract() throws Exception {
        String receipt = receipt("ACTIVE", AUGUST, bank, charge(fees, "Cuota social - Junio 2093", "300.50"));
        income(sports, cash, "2093-08-20", "Alquiler de cancha", "100", null);

        report("").andExpect(status().isOk()).andExpect(content().json("""
                {"from": "2093-08-01", "to": "2093-08-31",
                 "items": [{"date": "2093-08-10", "concept": "Cuota social - Junio 2093", "receiptNumber": "%s",
                            "amount": 300.50,
                            "account": {"id": %d, "numberCode": "9.9", "name": "Cuotas US-108"},
                            "financialAccount": {"id": %d, "name": "Banco US-108"}},
                           {"date": "2093-08-20", "concept": "Alquiler de cancha", "receiptNumber": null,
                            "amount": 100.00,
                            "account": {"id": %d, "numberCode": "9.10", "name": "Deportes US-108"},
                            "financialAccount": {"id": %d, "name": "Caja US-108"}}],
                 "page": 0, "size": 25, "total": 2, "totalAmount": 400.50}
                """.formatted(receipt, fees, bank, sports, cash), JsonCompareMode.STRICT));
    }

    @Test
    void withoutLines_theListIsEmptyAndTheTotalZero() throws Exception {
        report("").andExpect(status().isOk())
                .andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.totalAmount").value(0));
    }

    /** Por fecha; en la misma fecha, por recibo; sin recibo, al final de su día. */
    @Test
    void theLines_goByDateAndThenByReceipt() throws Exception {
        income(fees, cash, "2093-08-05", "Sin recibo", "1", null);
        income(fees, cash, "2093-08-05", "Recibo 2", "2", "I-900002");
        income(fees, cash, "2093-08-05", "Recibo 1", "3", "I-900001");
        income(fees, cash, "2093-08-04", "Del día anterior", "4", "I-900003");

        report("").andExpect(jsonPath("$.items[*].concept",
                contains("Del día anterior", "Recibo 1", "Recibo 2", "Sin recibo")));
    }

    // ---- Páginas -----------------------------------------------------------

    /** 60 líneas del mismo recibo y la misma fecha: el desempate por cargo no repite ni saltea. */
    @Test
    void thePages_neitherRepeatNorSkipLines() throws Exception {
        List<Charge> charges = new ArrayList<>();
        for (int i = 1; i <= 60; i++) {
            charges.add(charge(i % 2 == 0 ? fees : sports, "Cargo " + i, "1"));
        }
        receipt("ACTIVE", AUGUST, cash, charges.toArray(Charge[]::new));

        List<String> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            String body = report("page=" + page)
                    .andExpect(jsonPath("$.page").value(page))
                    .andExpect(jsonPath("$.size").value(25))
                    .andExpect(jsonPath("$.total").value(60))
                    .andExpect(jsonPath("$.totalAmount").value(60))
                    .andExpect(jsonPath("$.items", hasSize(page < 2 ? 25 : 10)))
                    .andReturn().getResponse().getContentAsString();
            seen.addAll(com.jayway.jsonpath.JsonPath.read(body, "$.items[*].concept"));
        }
        assertThat(seen).doesNotHaveDuplicates().hasSize(60);
        report("page=3").andExpect(jsonPath("$.items", empty())).andExpect(jsonPath("$.total").value(60));
    }

    @ParameterizedTest
    @ValueSource(ints = {50, 100})
    void theOtherPageSizes(int size) throws Exception {
        for (int i = 1; i <= 60; i++) {
            income(fees, cash, AUGUST, "Ingreso " + i, "1", null);
        }

        report("size=" + size).andExpect(jsonPath("$.size").value(size))
                .andExpect(jsonPath("$.items", hasSize(Math.min(size, 60))));
    }

    // ---- Qué entra y qué no ------------------------------------------------

    /** Un recibo de agosto con cuotas de junio: una línea por cargo, en agosto, con el mismo recibo. */
    @Test
    void aReceipt_givesOneLinePerCharge_onThePaymentDate() throws Exception {
        String receipt = receipt("ACTIVE", "2093-08-31", cash, charge(fees, "Cuota social - Junio 2093", "300"),
                charge(sports, "Fútbol - Junio 2093", "70"));

        report("").andExpect(jsonPath("$.items[*].account.id", contains(fees, sports)))
                .andExpect(jsonPath("$.items[*].receiptNumber", contains(receipt, receipt)))
                .andExpect(jsonPath("$.items[*].date", contains("2093-08-31", "2093-08-31")))
                .andExpect(jsonPath("$.items[*].concept", contains("Cuota social - Junio 2093", "Fútbol - Junio 2093")))
                .andExpect(jsonPath("$.totalAmount").value(370));
        report("from=2093-06-01&to=2093-06-30").andExpect(jsonPath("$.items", empty()));
    }

    @Test
    void cancelledMovementsExpensesAndTransfers_doNotAppear() throws Exception {
        receipt("CANCELLED", AUGUST, cash, charge(fees, "Anulado", "300"));
        cancel(income(fees, cash, AUGUST, "Anulado", "10", "I-900009"));
        transaction("EXPENSE", wages, cash, AUGUST, "Gasto", "20", null);
        jdbc.update("""
                INSERT INTO account_transfers (from_financial_account_id, to_financial_account_id, transfer_date, amount)
                VALUES (?, ?, ?, 500)
                """, cash, bank, LocalDate.parse(AUGUST));

        report("").andExpect(jsonPath("$.items", empty()))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.totalAmount").value(0));
    }

    /** El mismo total que los recursos del reporte por cuenta (US-107). */
    @Test
    void theTotal_matchesTheIncomeOfTheReportByAccount() throws Exception {
        receipt("ACTIVE", AUGUST, cash, charge(fees, "Cuota", "300"), charge(sports, "Fútbol", "70"));
        income(sports, bank, "2093-08-20", "Alquiler", "45.25", "I-900001");
        transaction("EXPENSE", wages, cash, AUGUST, "Gasto", "20", null);

        String query = "accountIds=" + fees + "," + sports;
        report(query).andExpect(jsonPath("$.totalAmount").value(415.25));
        mvc.perform(get(URI.create(IncomeExpenseController.PATH + "?" + query)).session(accountant))
                .andExpect(jsonPath("$.totalIncome").value(415.25));
    }

    // ---- Elegir período y filtros ------------------------------------------

    @Test
    void theRange_includesBothDates() throws Exception {
        income(fees, cash, "2093-07-09", "A", "1", null);
        income(fees, cash, "2093-07-10", "B", "2", null);
        income(fees, cash, "2093-07-20", "C", "4", null);
        income(fees, cash, "2093-07-21", "D", "8", null);

        report("from=2093-07-10&to=2093-07-20").andExpect(jsonPath("$.from").value("2093-07-10"))
                .andExpect(jsonPath("$.to").value("2093-07-20"))
                .andExpect(jsonPath("$.items[*].concept", contains("B", "C")))
                .andExpect(jsonPath("$.totalAmount").value(6));
    }

    @Test
    void theFilters_limitTheLinesAndTheTotals_andCombine() throws Exception {
        income(fees, cash, AUGUST, "Cuotas en caja", "1", null);
        income(fees, bank, AUGUST, "Cuotas en banco", "2", null);
        income(sports, cash, AUGUST, "Deportes en caja", "4", null);

        report("accountIds=" + fees).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.totalAmount").value(3));
        report("financialAccountIds=" + cash).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.totalAmount").value(5));
        report("accountIds=" + fees + "&financialAccountIds=" + cash + "," + bank)
                .andExpect(jsonPath("$.totalAmount").value(3));
        report("accountIds=" + fees + "&financialAccountIds=" + cash)
                .andExpect(jsonPath("$.items[*].concept", contains("Cuotas en caja")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.totalAmount").value(1));
        report("accountIds=&financialAccountIds=").andExpect(jsonPath("$.total").value(3));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "from=2093-08-02&to=2093-08-01  | from,to",
            "from=2093-02-30                | from",
            "to=31/08/2093                  | to",
            "from=%2B12093-01-01            | from",
            "accountIds=1,,2                | accountIds",
            "financialAccountIds=abc        | financialAccountIds",
            "page=-1                        | page",
            "size=30                        | size",
            "size=x                         | size"})
    void invalidFilters_areRejected(String query, String fields) throws Exception {
        problem(report(query), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains((Object[]) fields.split(","))));
    }

    // ---- Permisos y escritura ----------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "STAFF"})
    void otherAllowedRoles_canSeeIt(String role) throws Exception {
        mvc.perform(get(IncomeDetailController.PATH).session(login(role))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void theOtherRoles_areForbidden(String role) throws Exception {
        problem(mvc.perform(get(IncomeDetailController.PATH).session(login(role))), 403, "FORBIDDEN");
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        problem(mvc.perform(get(IncomeDetailController.PATH)), 401, "UNAUTHENTICATED");
    }

    @Test
    void consulting_changesNothing() throws Exception {
        receipt("ACTIVE", AUGUST, cash, charge(fees, "Cuota", "300"));
        income(sports, cash, AUGUST, "Alquiler", "45", "I-900001");
        String before = snapshot();

        report("accountIds=" + fees + "&page=0&size=50");
        report("financialAccountIds=" + cash + "&page=1");

        assertThat(snapshot()).isEqualTo(before);
    }

    // ---- Auxiliares --------------------------------------------------------

    private ResultActions report(String query) throws Exception {
        return mvc.perform(get(URI.create(IncomeDetailController.PATH + "?" + query)).session(accountant));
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
                ORDER BY 1
                """, String.class).toString();
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us108." + role.toLowerCase() + "@test.com";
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

    private int income(int accountId, int financialAccountId, String date, String description, String amount,
                       String receiptNumber) {
        return transaction("INCOME", accountId, financialAccountId, date, description, amount, receiptNumber);
    }

    private int transaction(String direction, int accountId, int financialAccountId, String date,
                            String description, String amount, String receiptNumber) {
        return insert("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id, payment_method_id,
                                               transaction_date, description, total_amount, receipt_number)
                VALUES (?::transaction_direction, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, direction, accountId, financialAccountId, method, LocalDate.parse(date), description,
                new BigDecimal(amount), receiptNumber);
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
                """, "US108-" + receipts, "Concepto US-108 " + receipts, fees);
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
