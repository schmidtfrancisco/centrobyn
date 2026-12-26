package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-51: registrar el cobro de cargos pendientes de un socio, y US-59: cobrarlo
 * con un cheque. Corre contra la
 * base de tests con el reloj fijo en el 09/10/2026 a las 23:30 de Argentina,
 * cuando en UTC ya es 10/10. Los períodos se crean en años lejanos para no
 * chocar con los que ya existan. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(PaymentIntegrationTests.FixedClock.class)
class PaymentIntegrationTests {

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
    private static final String URL = "/api/payments";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JsonMapper json;

    private int categoryId;
    private int conceptId;
    private int accountId;
    private int cashMethod;
    private int cashAccount;
    private int bankAccount;
    private int checkMethod;
    private int checkAccount;
    private int memberId;
    private int memberPersonId;
    private int march;
    private int april;
    private int nextNumber = 990201;
    private int staffUserId;
    private MockHttpSession staff;

    @BeforeEach
    void setUp() throws Exception {
        categoryId = jdbc.queryForObject(
                "INSERT INTO member_categories (name) VALUES ('Categoría US-51') RETURNING id", Integer.class);
        accountId = jdbc.queryForObject("SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1", Integer.class);
        conceptId = jdbc.queryForObject("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES ('US51', 'Concepto US-51', 'OTHER', ?) RETURNING id
                """, Integer.class, accountId);
        cashMethod = method("US51-E", "CASH");
        cashAccount = account("Caja US-51", "CASH");
        bankAccount = account("Banco US-51", "BANK");
        checkMethod = method("US59-C", "CHECKS");
        checkAccount = account("Cartera US-59", "CHECKS");
        march = period(2091, 3);
        april = period(2091, 4);
        memberPersonId = person("Tomás", "Domínguez", LocalDate.of(1992, 1, 1), "tomas@us51.test");
        memberId = member(memberPersonId, true);
        jdbc.update("UPDATE club_settings SET last_desk_receipt_number = 900000, last_collector_receipt_number = 99, "
                + "last_income_receipt_number = 7");
        staff = login("STAFF");
        staffUserId = jdbc.queryForObject("SELECT id FROM users WHERE email = 'us51.staff@test.com'", Integer.class);
    }

    // ---- Cobro -------------------------------------------------------------

    @Test
    void paysTheChosenCharges_andAnswersWhatTheReceiptNeeds() throws Exception {
        long aprilCharge = charge(april, "Cuota - Abril 2091", "8500.50");
        long marchCharge = charge(march, "Cuota - Marzo 2091", "8500.00");
        long other = charge(april, "Vóley - Abril 2091", "11400.00");

        String location = send(request(aprilCharge, marchCharge))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                        {"receiptNumber": "S-900001", "paidOn": "2026-10-09", "totalAmount": 17000.50,
                         "payer": {"id": %d, "firstName": "Tomás", "lastName": "Domínguez"},
                         "paymentMethod": {"id": %d, "name": "Medio US51-E"},
                         "financialAccount": {"id": %d, "name": "Caja US-51"},
                         "receivedBy": {"id": %d, "firstName": "Usuario", "lastName": "STAFF"},
                         "charges": [
                            {"id": %d, "description": "Cuota - Marzo 2091", "amount": 8500.00},
                            {"id": %d, "description": "Cuota - Abril 2091", "amount": 8500.50}],
                         "emailedTo": "tomas@us51.test"}
                        """.formatted(memberPersonId, cashMethod, cashAccount, staffUserId, marchCharge, aprilCharge),
                        JsonCompareMode.LENIENT))
                .andReturn().getResponse().getHeader("Location");

        Map<String, Object> payment = payment();
        assertThat(location).isEqualTo(URL + "/" + payment.get("id"));
        assertThat(payment)
                .containsEntry("receipt_number", "S-900001")
                .containsEntry("total_amount", new BigDecimal("17000.50"))
                .containsEntry("paid_on", Date.valueOf(TODAY))
                .containsEntry("received_by_user_id", staffUserId)
                .containsEntry("status", "ACTIVE");
        assertThat(chargeRow(marchCharge)).containsEntry("status", "PAID").containsEntry("payment_id", payment.get("id"));
        assertThat(chargeRow(aprilCharge)).containsEntry("status", "PAID");
        assertThat(chargeRow(other)).containsEntry("status", "PENDING").containsEntry("payment_id", null);
    }

    @Test
    void aLaterMonthCanBePaidFirst() throws Exception {
        long marchCharge = charge(march, "Marzo", "100");
        long aprilCharge = charge(april, "Abril", "100");

        send(request(aprilCharge)).andExpect(status().isCreated());

        assertThat(chargeRow(marchCharge)).containsEntry("status", "PENDING");
        assertThat(chargeRow(aprilCharge)).containsEntry("status", "PAID");
    }

    @Test
    void onlyTheStatusAndThePaymentOfTheChargeChange_andNoChargeIsIssued() throws Exception {
        int guardian = person("Gabriela", "Bianchi", LocalDate.of(1980, 1, 1), null);
        long id = charge(memberId, guardian, march, "Cuota - Marzo 2091", "8500");
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, 99999, DATE '2026-01-01')",
                conceptId);
        Map<String, Object> before = chargeRow(id);
        int charges = count("charges");

        send(request(id)).andExpect(status().isCreated()).andExpect(jsonPath("$.totalAmount").value(8500.0));

        Map<String, Object> after = chargeRow(id);
        before.put("status", "PAID");
        before.put("payment_id", payment().get("id"));
        assertThat(after).isEqualTo(before).containsEntry("billed_to_person_id", guardian);
        assertThat(count("charges")).isEqualTo(charges);
    }

    @Test
    void anInactiveMemberCanPay_andStaysInactive() throws Exception {
        int person = person("Diego", "Ávalos", LocalDate.of(1970, 1, 1), null);
        int inactive = member(person, false);
        long id = charge(inactive, person, march, "Cuota", "100");
        Map<String, Object> request = request(id);
        request.put("memberId", inactive);

        send(request).andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT status::text FROM members WHERE id = ?", String.class, inactive))
                .isEqualTo("INACTIVE");
    }

    @Test
    void theTotalSentByTheClientIsIgnored() throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put("totalAmount", 1);

        send(request).andExpect(status().isCreated()).andExpect(jsonPath("$.totalAmount").value(100.0));
    }

    // ---- Número de recibo --------------------------------------------------

    @Test
    void theDeskSeriesIsConsecutive_andDoesNotTouchTheOthers() throws Exception {
        long first = charge(march, "Marzo", "100");
        long second = charge(april, "Abril", "100");
        jdbc.update("UPDATE club_settings SET last_desk_receipt_number = 98, last_collector_receipt_number = 99");
        jdbc.update("DELETE FROM payments WHERE receipt_number IN ('S-000099', 'S-000100', 'C-000099')");
        jdbc.update("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount)
                VALUES ('C-000099', ?, ?, DATE '2026-10-01', 1)
                """, cashMethod, cashAccount);

        send(request(first)).andExpect(jsonPath("$.receiptNumber").value("S-000099"));
        send(request(second)).andExpect(jsonPath("$.receiptNumber").value("S-000100"));

        assertThat(jdbc.queryForMap("SELECT last_desk_receipt_number AS desk, last_collector_receipt_number AS collector, "
                + "last_income_receipt_number AS income FROM club_settings"))
                .isEqualTo(Map.of("desk", 100L, "collector", 99L, "income", 7L));
    }

    @Test
    void eachSeriesHasItsPrefix() {
        assertThat(ReceiptSeries.DESK.format(1248)).isEqualTo("S-001248");
        assertThat(ReceiptSeries.COLLECTOR.format(877)).isEqualTo("C-000877");
        assertThat(ReceiptSeries.INCOME.format(1_234_567)).isEqualTo("I-1234567");
    }

    // ---- Pagador y correo --------------------------------------------------

    @Test
    void anotherRegisteredPersonCanBeThePayer_andGetsTheReceipt() throws Exception {
        int aunt = person("Norma", "Sosa", null, "norma@us51.test");
        long id = charge(march, "Cuota", "100");
        Map<String, Object> request = request(id);
        request.put("payerPersonId", aunt);

        send(request)
                .andExpect(jsonPath("$.payer.id").value(aunt))
                .andExpect(jsonPath("$.emailedTo").value("norma@us51.test"));

        assertThat(payment()).containsEntry("payer_person_id", aunt);
        assertThat(chargeRow(id)).containsEntry("member_id", memberId)
                .containsEntry("billed_to_person_id", memberPersonId);
    }

    @Test
    void withoutPayer_theReceiptGoesToTheMember_asAPendingEmailOfThePayment() throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put("payerPersonId", null);

        send(request)
                .andExpect(jsonPath("$.payer").value((Object) null))
                .andExpect(jsonPath("$.emailedTo").value("tomas@us51.test"));

        assertThat(payment()).containsEntry("payer_person_id", null);
        Map<String, Object> email = jdbc.queryForMap(
                "SELECT to_address, subject, template, status::text, attempts, payload FROM email_deliveries "
                        + "WHERE payment_id = ?", payment().get("id"));
        assertThat(email).containsEntry("to_address", "tomas@us51.test").containsEntry("template", "RECEIPT")
                .containsEntry("status", "PENDING").containsEntry("attempts", 0)
                .containsEntry("subject", "Recibo N° S-900001");
        assertThat((String) email.get("payload")).contains("S-900001", "Domínguez, Tomás", "2026-10-09");
    }

    @Test
    void aPayerWithoutEmail_fallsBackToTheMember() throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put("payerPersonId", person("Sin", "Correo", null, null));

        send(request).andExpect(jsonPath("$.emailedTo").value("tomas@us51.test"));
    }

    @Test
    void withoutAnyEmail_nothingIsQueued_andThePaymentIsRegistered() throws Exception {
        jdbc.update("UPDATE people SET email = NULL WHERE id = ?", memberPersonId);
        int emails = count("email_deliveries");

        send(request(charge(march, "Cuota", "100")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.emailedTo").value((Object) null));

        assertThat(count("email_deliveries")).isEqualTo(emails);
    }

    // ---- Fecha -------------------------------------------------------------

    @Test
    void aPastDateInAnOpenMonth_isAccepted() throws Exception {
        closeMonth(2026, 8, false);
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put("paidOn", "2026-08-28");

        send(request).andExpect(status().isCreated()).andExpect(jsonPath("$.paidOn").value("2026-08-28"));
    }

    /** En UTC ya es 10/10, pero en el club sigue siendo 09/10. */
    @Test
    void aFutureDate_isRejected() throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put("paidOn", "2026-10-10");

        rejected(request, 400, "FUTURE_PAYMENT_DATE");
    }

    @Test
    void aClosedMonth_isRejected() throws Exception {
        closeMonth(2026, 8, true);
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put("paidOn", "2026-08-28");

        rejected(request, 409, "ACCOUNTING_PERIOD_CLOSED")
                .andExpect(jsonPath("$.details.year").value(2026))
                .andExpect(jsonPath("$.details.month").value(8));
    }

    // ---- Medio y cuenta ----------------------------------------------------

    @Test
    void anInactiveMethodOrAccount_isRejected() throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));

        jdbc.update("UPDATE financial_accounts SET is_active = false WHERE id = ?", cashAccount);
        rejected(request, 409, "FINANCIAL_ACCOUNT_INACTIVE");
        jdbc.update("UPDATE payment_methods SET is_active = false WHERE id = ?", cashMethod);
        rejected(request, 409, "PAYMENT_METHOD_INACTIVE");
    }

    @Test
    void aMethodWithAType_onlyAcceptsAccountsOfThatType() throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put("financialAccountId", bankAccount);

        rejected(request, 409, "ACCOUNT_TYPE_MISMATCH").andExpect(jsonPath("$.details.expectedType").value("CASH"));
    }

    @Test
    void aMethodWithoutType_acceptsAnyAccount_exceptTheCheckPortfolio() throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put("paymentMethodId", method("US51-L", null));
        request.put("financialAccountId", account("Cheques US-51", "CHECKS"));
        request.put("check", check("100"));
        rejected(request, 409, "ACCOUNT_TYPE_MISMATCH");

        request.put("financialAccountId", bankAccount);
        request.remove("check");
        send(request).andExpect(status().isCreated());
    }

    // ---- Cheque (US-59) ----------------------------------------------------

    @Test
    void aCheck_staysInThePortfolio_linkedOnlyToItsPayment_andNothingIsTransferred() throws Exception {
        int transfers = count("account_transfers");
        int transactions = count("cash_transactions");
        Map<String, Object> check = check("8500.50");
        check.put("number", " 4417823 ");
        check.put("bank", " Banco   Nación ");
        check.put("isElectronic", true);
        check.put("issuerName", " Domínguez, Tomás ");
        check.put("issuerTaxId", "20-38214660-4");

        send(checkRequest(charge(march, "Cuota", "8500.50"), check))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                        {"totalAmount": 8500.50,
                         "check": {"number": "4417823", "bank": "Banco Nación", "amount": 8500.50,
                                   "issueDate": "2026-10-01", "dueDate": "2026-10-09", "isElectronic": true,
                                   "issuerName": "Domínguez, Tomás", "issuerTaxId": "20382146604",
                                   "status": "IN_PORTFOLIO"}}
                        """, JsonCompareMode.LENIENT))
                .andExpect(jsonPath("$.check.id").isNumber());

        Object paymentId = payment().get("id");
        mvc.perform(get(URL + "/{id}", paymentId).session(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payerMemberId").value(memberId))
                .andExpect(jsonPath("$.checks[0].number").value("4417823"))
                .andExpect(jsonPath("$.checks[0].bank").value("Banco Nación"))
                .andExpect(jsonPath("$.checks[0].amount").value(8500.50));
        assertThat(jdbc.queryForMap("""
                SELECT direction::text, status::text, check_number, bank_name, amount, issue_date, due_date, is_electronic,
                       issuer_name, issuer_tax_id, received_cash_transaction_id, spent_cash_transaction_id,
                       deposit_transfer_id, created_by_user_id
                FROM checks WHERE payment_id = ?
                """, paymentId))
                .containsEntry("direction", "RECEIVED").containsEntry("status", "IN_PORTFOLIO")
                .containsEntry("check_number", "4417823").containsEntry("bank_name", "Banco Nación")
                .containsEntry("amount", new BigDecimal("8500.50"))
                .containsEntry("issue_date", Date.valueOf("2026-10-01"))
                .containsEntry("due_date", Date.valueOf("2026-10-09"))
                .containsEntry("is_electronic", true)
                .containsEntry("issuer_name", "Domínguez, Tomás").containsEntry("issuer_tax_id", "20382146604")
                .containsEntry("received_cash_transaction_id", null).containsEntry("spent_cash_transaction_id", null)
                .containsEntry("deposit_transfer_id", null).containsEntry("created_by_user_id", staffUserId);
        assertThat(count("account_transfers")).isEqualTo(transfers);
        assertThat(count("cash_transactions")).isEqualTo(transactions);
        assertThat(jdbc.queryForObject("SELECT payload FROM email_deliveries WHERE payment_id = ?", String.class,
                paymentId)).contains("4417823", "Banco Nación");
    }

    @Test
    void theIssuerIsOptional_andTheCheckIsNotElectronicUnlessSaid() throws Exception {
        Map<String, Object> check = check("100");
        check.put("issuerName", " ");
        check.put("issuerTaxId", "");

        send(checkRequest(charge(march, "Cuota", "100"), check))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.check.issuerName").value((Object) null))
                .andExpect(jsonPath("$.check.issuerTaxId").value((Object) null))
                .andExpect(jsonPath("$.check.isElectronic").value(false));
    }

    @Test
    void thePortfolioNeedsACheck_andAnyOtherAccountRejectsIt() throws Exception {
        long id = charge(march, "Cuota", "100");
        rejected(checkRequest(id, null), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("check")));

        Map<String, Object> cash = request(id);
        cash.put("check", check("100"));
        rejected(cash, 400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains("check")));

        cash.remove("check");
        send(cash).andExpect(status().isCreated()).andExpect(jsonPath("$.check").value((Object) null));
    }

    @Test
    void missingCheckData_isReportedTogether() throws Exception {
        rejected(checkRequest(charge(march, "Cuota", "100"), Map.of("number", " ")), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("check.number", "check.bank", "check.amount",
                        "check.issueDate", "check.dueDate")));
    }

    @ParameterizedTest
    @CsvSource({"amount, 0", "amount, -100", "amount, 100.001", "amount, 10000000000", "issuerTaxId, 20-3821466-4",
            "issuerTaxId, 2038214660A", "issueDate, 2026-02-31", "dueDate, ayer"})
    void invalidCheckData_isRejected(String field, String value) throws Exception {
        Map<String, Object> check = check("100");
        check.put(field, field.equals("amount") ? new BigDecimal(value) : value);

        rejected(checkRequest(charge(march, "Cuota", "100"), check), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains("check." + field)));
    }

    @Test
    void aDueDateBeforeTheIssueDate_isRejected() throws Exception {
        Map<String, Object> check = check("100");
        check.put("issueDate", "2026-10-08");
        check.put("dueDate", "2026-10-07");

        rejected(checkRequest(charge(march, "Cuota", "100"), check), 400, "CHECK_DUE_BEFORE_ISSUE")
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    /** Se cuenta desde hoy (09/10 en el club), aunque el pago se registre con otra fecha. */
    @Test
    void aCheckDueMoreThan30DaysAgo_isExpired() throws Exception {
        Map<String, Object> check = check("100");
        check.put("issueDate", "2026-08-01");
        check.put("dueDate", "2026-09-08");
        Map<String, Object> request = checkRequest(charge(march, "Cuota", "100"), check);
        request.put("paidOn", "2026-09-10");

        rejected(request, 400, "CHECK_EXPIRED").andExpect(jsonPath("$.details.dueDate").value("2026-09-08"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-09-09", "2026-10-09", "2026-11-08", "2027-06-30"})
    void aCheckDueWithinThe30Days_orFarInTheFuture_isAccepted(String dueDate) throws Exception {
        Map<String, Object> check = check("100");
        check.put("issueDate", "2026-09-01");
        check.put("dueDate", dueDate);

        send(checkRequest(charge(march, "Cuota", "100"), check)).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @CsvSource({"18000, 1900.0", "20000.50, -100.5"})
    void aCheckThatDoesNotMatchTheTotal_isRejected_withTheDifference(String amount, double difference)
            throws Exception {
        rejected(checkRequest(charge(march, "Cuota", "19900"), check(amount)), 400, "CHECK_AMOUNT_MISMATCH")
                .andExpect(jsonPath("$.details.totalAmount").value(19900.0))
                .andExpect(jsonPath("$.details.difference").value(difference));
    }

    @Test
    void aRepeatedCheck_isRejected_evenWithAnotherIssuer_unlessTheOtherWasCancelled() throws Exception {
        send(checkRequest(charge(march, "Marzo", "100"), check("100"))).andExpect(status().isCreated());
        long id = charge(april, "Abril", "100");
        Map<String, Object> repeated = check("100");
        repeated.put("issuerTaxId", "20382146604");

        rejected(checkRequest(id, repeated), 409, "DUPLICATE_CHECK");

        jdbc.update("UPDATE checks SET status = 'CANCELLED', cancelled_reason = 'Error de carga' WHERE payment_id = ?",
                payment().get("id"));
        send(checkRequest(id, repeated)).andExpect(status().isCreated());
    }

    @Test
    void theSameNumberOfAnotherBank_isAnotherCheck() throws Exception {
        send(checkRequest(charge(march, "Marzo", "100"), check("100"))).andExpect(status().isCreated());
        Map<String, Object> other = check("100");
        other.put("bank", "Banco Galicia US-59");

        send(checkRequest(charge(april, "Abril", "100"), other)).andExpect(status().isCreated());
    }

    // ---- Cargos ------------------------------------------------------------

    @Test
    void chargesNoLongerPending_rejectEverything_andSayWhich() throws Exception {
        long paid = charge(march, "Pagado", "100");
        long cancelled = charge(march, "Anulado", "100");
        long pending = charge(april, "Pendiente", "100");
        send(request(paid)).andExpect(status().isCreated());
        jdbc.update("UPDATE charges SET status = 'CANCELLED', cancelled_on = DATE '2026-10-01' WHERE id = ?", cancelled);

        rejected(request(paid, pending, cancelled), 409, "CHARGE_NOT_PENDING")
                .andExpect(jsonPath("$.details.chargeIds", contains((int) paid, (int) cancelled)));
        assertThat(chargeRow(pending)).containsEntry("status", "PENDING");
    }

    @Test
    void aChargeInAPresentedBatch_isBlocked_andThePendingListSaysSo() throws Exception {
        long inDebit = charge(march, "En débito", "100");
        long free = charge(april, "Libre", "100");
        debit(inDebit, "PRESENTED", "PENDING");

        pending("").andExpect(jsonPath("$.items[*].id", contains((int) inDebit, (int) free)))
                .andExpect(jsonPath("$.items[*].inDebit", contains(true, false)));
        rejected(request(inDebit, free), 409, "CHARGE_IN_DEBIT")
                .andExpect(jsonPath("$.details.chargeIds", contains((int) inDebit)));
    }

    @ParameterizedTest
    @CsvSource({"DRAFT, PENDING", "PROCESSED, REJECTED", "PRESENTED, REJECTED", "CANCELLED, PENDING"})
    void anyOtherBatch_doesNotBlock(String batch, String result) throws Exception {
        long id = charge(march, "Cuota", "100");
        debit(id, batch, result);

        pending("").andExpect(jsonPath("$.items[0].inDebit").value(false));
        send(request(id)).andExpect(status().isCreated());
    }

    // ---- Pagador sugerido --------------------------------------------------

    @Test
    void theSuggestedPayer_isTheMember_orThePrimaryGuardianOfAMinor_orNobody() throws Exception {
        pending("").andExpect(jsonPath("$.suggestedPayer.id").value(memberPersonId))
                .andExpect(jsonPath("$.suggestedPayer.firstName").value("Tomás"))
                .andExpect(jsonPath("$.suggestedPayer.lastName").value("Domínguez"));

        jdbc.update("UPDATE people SET birth_date = DATE '2014-01-01' WHERE id = ?", memberPersonId);
        pending("").andExpect(jsonPath("$.suggestedPayer").value((Object) null));

        int mother = person("Gabriela", "Bianchi", null, null);
        guardian(mother);
        pending("").andExpect(jsonPath("$.suggestedPayer.id").value(mother));
    }

    /** Cumplió 18 el 01/10/2026: para un pago del 30/09 todavía era menor. */
    @Test
    void theSuggestedPayer_dependsOnTheAgeOnThePaymentDate() throws Exception {
        jdbc.update("UPDATE people SET birth_date = DATE '2008-10-01' WHERE id = ?", memberPersonId);
        int mother = person("Gabriela", "Bianchi", null, null);
        guardian(mother);

        pending("").andExpect(jsonPath("$.suggestedPayer.id").value(memberPersonId));
        pending("?paidOn=2026-09-30").andExpect(jsonPath("$.suggestedPayer.id").value(mother));
        pending("?paidOn=2026-10-01").andExpect(jsonPath("$.suggestedPayer.id").value(memberPersonId));
        pending("?paidOn=ayer").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.fields", contains("paidOn")));
    }

    // ---- Datos inválidos y orden de los errores ----------------------------

    @Test
    void missingData_isReportedTogether() throws Exception {
        send(Map.of()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields",
                        contains("memberId", "chargeIds", "paymentMethodId", "financialAccountId", "paidOn")));
    }

    @Test
    void invalidCharges_areRejected() throws Exception {
        long own = charge(march, "Propio", "100");
        int otherPerson = person("Otro", "Socio", null, null);
        long foreign = charge(member(otherPerson, true), otherPerson, march, "Ajeno", "100");

        for (long[] ids : List.of(new long[]{}, new long[]{own, own}, new long[]{own, foreign}, new long[]{0})) {
            rejected(request(ids), 400, "VALIDATION_ERROR")
                    .andExpect(jsonPath("$.details.fields", contains("chargeIds")));
        }
        Map<String, Object> withNull = request(own);
        withNull.put("chargeIds", Arrays.asList(own, null));
        rejected(withNull, 400, "VALIDATION_ERROR");
    }

    @ParameterizedTest
    @ValueSource(strings = {"payerPersonId", "paymentMethodId", "financialAccountId"})
    void referencesThatDoNotExist_areInvalid(String field) throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put(field, 0);

        rejected(request, 400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains(field)));
    }

    @Test
    void anUnknownMember_is404() throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        request.put("memberId", 0);

        rejected(request, 404, "MEMBER_NOT_FOUND");
    }

    @Test
    void withSeveralErrors_theFirstOfTheContractIsAnswered() throws Exception {
        long paid = charge(march, "Pagado", "100");
        send(request(paid)).andExpect(status().isCreated());
        long inDebit = charge(april, "En débito", "100");
        debit(inDebit, "PRESENTED", "PENDING");
        closeMonth(2026, 8, true);
        int inactiveMethod = method("US51-I", "CASH");
        jdbc.update("UPDATE payment_methods SET is_active = false WHERE id = ?", inactiveMethod);

        Map<String, Object> request = request(paid, inDebit);
        request.put("payerPersonId", 0);
        request.put("memberId", 0);
        request.put("paymentMethodId", inactiveMethod);
        request.put("financialAccountId", bankAccount);
        request.put("paidOn", "2030-01-01");

        rejected(request, 400, "VALIDATION_ERROR");
        request.put("payerPersonId", null);
        rejected(request, 400, "FUTURE_PAYMENT_DATE");
        request.put("paidOn", "2026-08-28");
        rejected(request, 404, "MEMBER_NOT_FOUND");
        request.put("memberId", memberId);
        rejected(request, 409, "PAYMENT_METHOD_INACTIVE");
        request.put("paymentMethodId", cashMethod);
        rejected(request, 409, "ACCOUNT_TYPE_MISMATCH");
        request.put("financialAccountId", cashAccount);
        rejected(request, 409, "ACCOUNTING_PERIOD_CLOSED");
        request.put("paidOn", "2026-10-09");
        rejected(request, 409, "CHARGE_IN_DEBIT");
        request.put("chargeIds", List.of(paid));
        rejected(request, 409, "CHARGE_NOT_PENDING");
    }

    // ---- Medios de pago y permisos -----------------------------------------

    @Test
    void paymentMethods_listsActiveAndInactive_withTheirAccountType() throws Exception {
        jdbc.update("UPDATE payment_methods SET is_active = false WHERE id = ?", cashMethod);
        int free = method("US51-L", null);

        mvc.perform(get("/api/payment-methods").session(staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItems(cashMethod, free)))
                .andExpect(jsonPath("$[?(@.id == %d)].isActive".formatted(cashMethod), contains(false)))
                .andExpect(jsonPath("$[?(@.id == %d)].code".formatted(cashMethod), contains("US51-E")))
                .andExpect(jsonPath("$[?(@.id == %d)].financialAccountType".formatted(cashMethod), contains("CASH")))
                .andExpect(jsonPath("$[?(@.id == %d)].financialAccountType".formatted(free), hasItem((Object) null)));
    }

    @Test
    void onlyStaffAndAdminCanRegisterPayments() throws Exception {
        Map<String, Object> request = request(charge(march, "Cuota", "100"));
        int before = count("payments");
        for (String role : List.of("ACCOUNTANT", "TEACHER", "COLLECTOR", "MEMBER")) {
            MockHttpSession session = login(role);
            mvc.perform(body(request).session(session)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mvc.perform(get("/api/payment-methods").session(session))
                    .andExpect(role.equals("ACCOUNTANT") ? status().isOk() : status().isForbidden());
        }
        assertThat(count("payments")).isEqualTo(before);
        mvc.perform(body(request).session(login("ADMIN"))).andExpect(status().isCreated());
    }

    @Test
    void withoutSession_is401() throws Exception {
        mvc.perform(body(Map.of())).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/payment-methods")).andExpect(status().isUnauthorized());
    }

    @Test
    void findsPayerAndCoveredMemberOnceAndPreservesCancelledCharges() throws Exception {
        long first = charge(march, "Primer cargo", "40.25");
        long second = charge(april, "Segundo cargo", "59.75");
        long active = Long.parseLong(send(request(first, second)).andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location").substring((URL + "/").length()));
        long cancelled = jdbc.queryForObject("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on,
                                      total_amount, status, cancelled_on, cancelled_reason, cancelled_by_user_id)
                VALUES ('C-999999', ?, ?, ?, 31.50, 'CANCELLED', ?, 'Cobro duplicado', ?)
                RETURNING id
                """, Long.class, cashMethod, cashAccount, TODAY, TODAY, staffUserId);
        jdbc.update("INSERT INTO cancelled_payment_charges (payment_id, charge_id, amount) VALUES (?, ?, 31.50)",
                cancelled, first);
        jdbc.update("UPDATE people SET document_number = '39286721' WHERE id = ?", memberPersonId);

        mvc.perform(get(URL).session(staff).param("search", "39.286.721")
                        .param("paymentMethodIds", cashMethod + "," + checkMethod)
                        .param("financialAccountIds", cashAccount + "," + checkAccount))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].id").value(cancelled))
                .andExpect(jsonPath("$.items[0].matchedBy").value("CHARGES"))
                .andExpect(jsonPath("$.items[0].total").value(31.5))
                .andExpect(jsonPath("$.items[0].cancellation.cancelledBy.id").value(staffUserId))
                .andExpect(jsonPath("$.items[1].id").value(active))
                .andExpect(jsonPath("$.items[1].matchedBy").value("BOTH"))
                .andExpect(jsonPath("$.items[1].members.length()").value(1))
                .andExpect(jsonPath("$.totals.amount").value(100))
                .andExpect(jsonPath("$.totals.byPaymentMethod[0].amount").value(100))
                .andExpect(jsonPath("$.totals.byFinancialAccount[0].amount").value(100));

        mvc.perform(get(URL + "/{id}", cancelled).session(staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.receiptNumber").value("C-999999"))
                .andExpect(jsonPath("$.charges[0].description").value("Primer cargo"))
                .andExpect(jsonPath("$.charges[0].amount").value(31.5))
                .andExpect(jsonPath("$.cancellation.reason").value("Cobro duplicado"));
        mvc.perform(get(URL).session(staff).param("search", "999999").param("status", "CANCELLED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(cancelled))
                .andExpect(jsonPath("$.totals.amount").value(0));

        MockHttpSession accountant = login("ACCOUNTANT");
        byte[] file = mvc.perform(get(URL + "/export").session(accountant).param("format", "xlsx")
                        .param("search", "dominguez"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            var sheet = workbook.getSheet("Cobros");
            assertThat(workbook.getNumberOfSheets()).isEqualTo(1);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isNotBlank();
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Cobros");
            assertThat(sheet.getRow(2).getCell(0).getStringCellValue()).contains("Emitido el 09/10/2026, 23:30");
            assertThat(sheet.getRow(3).getCell(0).getStringCellValue())
                    .contains("Desde 01/10/2026", "Hasta 31/10/2026", "Buscar dominguez");
            assertThat(sheet.getRow(5).getCell(0).getStringCellValue()).isEqualTo("N° de recibo");
            assertThat(sheet.getRow(6).getCell(6).getStringCellValue()).isEqualTo("Anulado");
            assertThat(sheet.getRow(6).getCell(7).getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(sheet.getRow(6).getCell(7).getNumericCellValue()).isEqualTo(31.5);
            assertThat(sheet.getRow(6).getCell(7).getCellStyle().getDataFormatString()).isEqualTo("#,##0.00");
            assertThat(sheet.getRow(9).getCell(6).getStringCellValue()).isEqualTo("Total cobrado");
            assertThat(sheet.getRow(9).getCell(7).getNumericCellValue()).isEqualTo(100);
            assertThat(sheet.getRow(11).getCell(6).getStringCellValue()).isEqualTo("Por medio");
            assertThat(sheet.getRow(14).getCell(6).getStringCellValue()).isEqualTo("Por cuenta");
        }
        byte[] pdf = mvc.perform(get(URL + "/export").session(accountant).param("format", "pdf")
                        .param("search", "dominguez"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var document = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(document))
                    .contains("Cobros", "Emitido el 09/10/2026, 23:30", "2 cobros · 1 anulado", "C-999999",
                            "Anulado", "Total cobrado", "$100", "POR MEDIO", "POR CUENTA",
                            "Los cobros anulados no suman.");
            for (var fontName : document.getPage(0).getResources().getFontNames()) {
                var font = document.getPage(0).getResources().getFont(fontName);
                assertThat(font.getName()).contains("Inter");
                assertThat(font.isEmbedded()).isTrue();
            }
        }
        assertThat(chargeRow(first)).containsEntry("status", "PAID").containsEntry("payment_id", active);
    }

    @Test
    void paginatesOnlyTheRowsAndFiltersOnTheBusinessDate() throws Exception {
        jdbc.update("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount)
                SELECT 'C-' || (999990 + n), ?, ?, ?, 2.50 FROM generate_series(1, 26) n
                """, cashMethod, cashAccount, TODAY);
        mvc.perform(get(URL).session(staff).param("paymentMethodIds", String.valueOf(cashMethod)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(25))
                .andExpect(jsonPath("$.items[0].receiptNumber").value("C-1000016"))
                .andExpect(jsonPath("$.total").value(26)).andExpect(jsonPath("$.totals.amount").value(65));
        mvc.perform(get(URL).session(staff).param("paymentMethodIds", String.valueOf(cashMethod)).param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].receiptNumber").value("C-999991"))
                .andExpect(jsonPath("$.totals.amount").value(65));
        mvc.perform(get(URL).session(staff).param("paymentMethodIds", String.valueOf(cashMethod))
                        .param("from", TODAY.plusDays(1).toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void queryEndpointsValidateFiltersAndRequireAReadRole() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        MockHttpSession teacher = login("TEACHER");
        for (String path : List.of(URL, URL + "/export", URL + "/1")) {
            mvc.perform(get(path).session(teacher)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        mvc.perform(get(URL).session(staff).param("size", "42").param("from", "2026-02-30"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", hasItems("size", "from")));
        mvc.perform(get(URL).session(staff).param("status", "PAID"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.fields", hasItem("status")));
        mvc.perform(get(URL + "/export").session(staff).param("format", "csv"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.fields", hasItem("format")));
        mvc.perform(get(URL + "/0").session(staff)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));
    }

    // ---- Auxiliares --------------------------------------------------------

    /** Un cobro válido de esos cargos, a nombre del socio, hoy y en efectivo. */
    private Map<String, Object> request(long... chargeIds) {
        Map<String, Object> request = new HashMap<>();
        request.put("memberId", memberId);
        request.put("chargeIds", Arrays.stream(chargeIds).boxed().toList());
        request.put("payerPersonId", memberPersonId);
        request.put("paymentMethodId", cashMethod);
        request.put("financialAccountId", cashAccount);
        request.put("paidOn", TODAY.toString());
        return request;
    }

    /** Un cobro válido de ese cargo a la cartera de cheques. */
    private Map<String, Object> checkRequest(long chargeId, Map<String, Object> check) {
        Map<String, Object> request = request(chargeId);
        request.put("paymentMethodId", checkMethod);
        request.put("financialAccountId", checkAccount);
        request.put("check", check);
        return request;
    }

    /** Un cheque al día, sin los datos opcionales. */
    private static Map<String, Object> check(String amount) {
        Map<String, Object> check = new HashMap<>();
        check.put("number", "4417823");
        check.put("bank", "Banco US-59");
        check.put("amount", new BigDecimal(amount));
        check.put("issueDate", "2026-10-01");
        check.put("dueDate", "2026-10-09");
        return check;
    }

    private MockHttpServletRequestBuilder body(Map<String, Object> request) throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return post(URL).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(request));
    }

    private ResultActions send(Map<String, Object> request) throws Exception {
        return mvc.perform(body(request).session(staff));
    }

    /** Se rechaza con ese código y no queda nada: ni pago, ni cheque, ni cargo pagado, ni número, ni correo. */
    private ResultActions rejected(Map<String, Object> request, int status, String code) throws Exception {
        List<Object> before = footprint();
        ResultActions result = send(request)
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
        assertThat(footprint()).isEqualTo(before);
        return result;
    }

    private List<Object> footprint() {
        return List.of(count("payments"), count("checks"), count("email_deliveries"),
                jdbc.queryForObject("SELECT last_desk_receipt_number FROM club_settings", Long.class),
                jdbc.queryForObject("SELECT count(*) FROM charges WHERE status = 'PAID'", Long.class));
    }

    private ResultActions pending(String query) throws Exception {
        return mvc.perform(get("/api/members/" + memberId + "/charges/pending" + query).session(staff));
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    /** El último pago registrado. */
    private Map<String, Object> payment() {
        return jdbc.queryForMap("""
                SELECT id, receipt_number, payer_person_id, paid_on, total_amount, status::text, received_by_user_id
                FROM payments ORDER BY id DESC LIMIT 1
                """);
    }

    private Map<String, Object> chargeRow(long id) {
        return new HashMap<>(jdbc.queryForMap("""
                SELECT member_id, billed_to_person_id, billing_period_id, concept_id, description, amount,
                       income_account_id, due_date, status::text, payment_id
                FROM charges WHERE id = ?
                """, id));
    }

    private int method(String code, String accountType) {
        return jdbc.queryForObject("""
                INSERT INTO payment_methods (code, name, financial_account_type)
                VALUES (?, ?, ?::financial_account_type) RETURNING id
                """, Integer.class, code, "Medio " + code, accountType);
    }

    private int account(String name, String type) {
        return jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES (?, ?::financial_account_type, ?) RETURNING id
                """, Integer.class, name, type, accountId);
    }

    private int period(int year, int month) {
        return jdbc.queryForObject("INSERT INTO billing_periods (year, month, due_date) VALUES (?, ?, ?) RETURNING id",
                Integer.class, year, month, Date.valueOf(LocalDate.of(year, month, 10)));
    }

    private int person(String firstName, String lastName, LocalDate birthDate, String email) {
        return jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name, birth_date, email) VALUES (?, ?, ?, ?) RETURNING id",
                Integer.class, firstName, lastName, birthDate == null ? null : Date.valueOf(birthDate), email);
    }

    private int member(int personId, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, ?, ?, ?::member_status, DATE '2020-01-01', ?::date) RETURNING id
                """, Integer.class, personId, nextNumber++, categoryId, active ? "ACTIVE" : "INACTIVE",
                active ? null : "2026-06-30");
    }

    private void guardian(int personId) {
        jdbc.update("INSERT INTO member_guardians (member_id, guardian_person_id, is_primary) VALUES (?, ?, true)",
                memberId, personId);
    }

    private long charge(int periodId, String description, String amount) {
        return charge(memberId, memberPersonId, periodId, description, amount);
    }

    private long charge(int member, int billedTo, int periodId, String description, String amount) {
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id)
                VALUES (?, ?, ?, 'OTHER', ?, ?, ?, ?) RETURNING id
                """, Long.class, periodId, member, billedTo, conceptId, description, new BigDecimal(amount), accountId);
    }

    private void closeMonth(int year, int month, boolean closed) {
        jdbc.update("""
                INSERT INTO accounting_periods (year, month, is_closed, closed_at)
                VALUES (?, ?, ?, CASE WHEN ? THEN now() END)
                """, year, month, closed, closed);
    }

    /** Pone el cargo en una línea de un lote con ese estado y esa respuesta. */
    private void debit(long chargeId, String batchStatus, String result) {
        int mandate = jdbc.queryForObject("""
                INSERT INTO debit_mandates (payer_person_id, payment_method_id, card_last_four, authorized_on)
                VALUES (?, ?, '1234', DATE '2026-01-01') RETURNING id
                """, Integer.class, memberPersonId, cashMethod);
        int batch = jdbc.queryForObject("""
                INSERT INTO debit_batches (billing_period_id, status, processed_on)
                VALUES (?, ?::debit_batch_status, ?::date) RETURNING id
                """, Integer.class, march, batchStatus, batchStatus.equals("PROCESSED") ? "2026-10-05" : null);
        long item = jdbc.queryForObject("""
                INSERT INTO debit_batch_items (debit_batch_id, debit_mandate_id, reference, amount, result,
                                               rejection_reason)
                VALUES (?, ?, 'US51', 100, ?::debit_item_result, ?) RETURNING id
                """, Long.class, batch, mandate, result, result.equals("REJECTED") ? "Sin fondos" : null);
        jdbc.update("INSERT INTO debit_batch_item_charges (debit_batch_item_id, charge_id) VALUES (?, ?)", item, chargeId);
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us51." + role.toLowerCase() + "@test.com";
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, person("Usuario", role, null, null), email, passwordEncoder.encode(PASSWORD));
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
}
