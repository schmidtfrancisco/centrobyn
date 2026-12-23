package ar.org.centroblancoynegro.gestion.cashtransactions;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.users.UserRole;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(CashTransactionIntegrationTests.FixedClock.class)
class CashTransactionIntegrationTests {

    private static final String URL = "/api/cash-transactions";
    private static final String TODAY = "2026-10-09";
    private static final Instant NOW = Instant.parse("2026-10-10T02:30:00Z");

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
    @Autowired JsonMapper json;
    @Autowired EntityManager entities;

    private int userId;
    private int expense;
    private int income;
    private int financial;
    private int method;
    private int party;
    private Map<String, Object> request;

    @BeforeEach
    void setUp() {
        int person = insert("INSERT INTO people (first_name, last_name) VALUES ('Ana', 'Pérez') RETURNING id");
        userId = insert("INSERT INTO users (person_id, email) VALUES (?, 'ana-us68@example.com') RETURNING id", person);
        expense = account("990.68.1", "Mantenimiento", "EXPENSE");
        income = account("990.68.2", "Donaciones", "INCOME");
        int asset = account("990.68.3", "Caja en el plan", "ASSET");
        financial = insert("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES ('Caja US-68', 'CASH', ?) RETURNING id
                """, asset);
        method = insert("""
                INSERT INTO payment_methods (name, financial_account_type, has_fee, fee_percentage)
                VALUES ('Medio US-68', 'CASH', true, 5) RETURNING id
                """);
        party = insert("INSERT INTO third_parties (legal_name) VALUES ('Ferretería Ríos') RETURNING id");
        request = new HashMap<>(Map.of("direction", "EXPENSE", "date", TODAY, "description", " Arreglo ",
                "amount", new BigDecimal("9000.25"), "resultAccountId", expense,
                "financialAccountId", financial, "paymentMethodId", method, "thirdPartyId", party));
    }

    @ParameterizedTest
    @EnumSource(value = UserRole.class, names = {"ADMIN", "STAFF", "ACCOUNTANT"})
    void registersExpenseWithDocumentAndOriginalAmount(UserRole role) throws Exception {
        request.put("document", Map.of("type", "FACTURA_B", "number", " 0001-1234 ", "date", "2026-10-05"));
        send(role).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.description").value("Arreglo"))
                .andExpect(jsonPath("$.amount").value(9000.25))
                .andExpect(jsonPath("$.resultAccount.numberCode").value("990.68.1"))
                .andExpect(jsonPath("$.financialAccount.id").value(financial))
                .andExpect(jsonPath("$.paymentMethod.id").value(method))
                .andExpect(jsonPath("$.thirdParty.legalName").value("Ferretería Ríos"))
                .andExpect(jsonPath("$.document.type").value("FACTURA_B"))
                .andExpect(jsonPath("$.document.number").value("0001-1234"))
                .andExpect(jsonPath("$.createdAt").value(NOW.toString()))
                .andExpect(jsonPath("$.createdBy.name").value("Ana Pérez"));
        assertThat(jdbc.queryForMap("""
                SELECT direction::text, total_amount, document_number, receipt_number
                FROM cash_transactions WHERE created_by_user_id = ?
                """, userId)).containsEntry("direction", "EXPENSE")
                .containsEntry("total_amount", new BigDecimal("9000.25"))
                .containsEntry("document_number", "0001-1234").containsEntry("receipt_number", null);
    }

    @Test
    void acceptsExpenseWithoutDocumentOrCounterpartyAndIncomeWithFreeText() throws Exception {
        request.remove("thirdPartyId");
        send(UserRole.STAFF).andExpect(status().isCreated()).andExpect(jsonPath("$.document").isEmpty());
        request.put("direction", "INCOME");
        request.put("resultAccountId", income);
        request.put("thirdPartyName", " Aportante ocasional ");
        send(UserRole.ACCOUNTANT).andExpect(status().isCreated())
                .andExpect(jsonPath("$.thirdPartyName").value("Aportante ocasional"))
                .andExpect(jsonPath("$.thirdParty").isEmpty());
        assertThat(jdbc.queryForMap("""
                SELECT receipt_number, document_type, third_party_name
                FROM cash_transactions WHERE created_by_user_id = ? AND direction = 'INCOME'
                """, userId)).containsEntry("receipt_number", null).containsEntry("document_type", null)
                .containsEntry("third_party_name", "Aportante ocasional");
    }

    @Test
    void incomeFromAMemberLeavesTheirChargePending() throws Exception {
        int person = insert("INSERT INTO people (first_name, last_name) VALUES ('Socio', 'US-68') RETURNING id");
        int category = insert("INSERT INTO member_categories (name) VALUES ('Categoría US-68') RETURNING id");
        int member = insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, 990068, ?, 'ACTIVE', DATE '2026-01-01') RETURNING id
                """, person, category);
        int concept = insert("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES ('US68', 'Concepto US-68', 'OTHER', ?) RETURNING id
                """, income);
        int period = insert("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (2092, 8, DATE '2092-08-10') RETURNING id
                """);
        Long charge = jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id)
                VALUES (?, ?, ?, 'OTHER', ?, 'Cuota pendiente', 9000.25, ?) RETURNING id
                """, Long.class, period, member, person, concept, income);
        jdbc.update("UPDATE third_parties SET person_id = ? WHERE id = ?", person, party);
        request.put("direction", "INCOME");
        request.put("resultAccountId", income);
        send(UserRole.STAFF).andExpect(status().isCreated());
        assertThat(jdbc.queryForMap("SELECT status::text, payment_id FROM charges WHERE id = ?", charge))
                .containsEntry("status", "PENDING").containsEntry("payment_id", null);
    }

    @Test
    void rejectsInvalidFieldsAndMissingReferences() throws Exception {
        request.put("amount", 0);
        request.put("description", "x".repeat(201));
        request.put("resultAccountId", -1);
        request.put("financialAccountId", -1);
        request.put("paymentMethodId", -1);
        request.put("thirdPartyId", -1);
        request.put("thirdPartyName", "x".repeat(121));
        request.put("document", Map.of("number", "x".repeat(31)));
        rejected(400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", hasItems(
                "amount", "description", "resultAccountId", "financialAccountId", "paymentMethodId",
                "thirdPartyId", "thirdPartyName", "document.type", "document.number", "document.date")));
    }

    @Test
    void rejectsBothCounterpartiesAndDocumentsOnIncome() throws Exception {
        request.put("thirdPartyName", "Aportante ocasional");
        rejected(400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains("thirdPartyName")));
        request.remove("thirdPartyName");
        request.put("direction", "INCOME");
        request.put("resultAccountId", income);
        request.put("document", Map.of("type", "TICKET", "number", "123", "date", TODAY));
        rejected(400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains("document")));
    }

    @Test
    void rejectsFutureDateLaterDocumentAndClosedMonth() throws Exception {
        request.put("date", "2026-10-10");
        rejected(400, "FUTURE_TRANSACTION_DATE");
        request.put("date", TODAY);
        request.put("document", Map.of("type", "TICKET", "number", "123", "date", "2026-10-10"));
        rejected(400, "DOCUMENT_DATE_AFTER_TRANSACTION");
        request.remove("document");
        request.put("date", "2025-02-10");
        jdbc.update("""
                INSERT INTO accounting_periods (year, month, is_closed, closed_at) VALUES (2025, 2, true, now())
                ON CONFLICT (year, month) DO UPDATE SET is_closed = true, closed_at = now()
                """);
        rejected(409, "ACCOUNTING_PERIOD_CLOSED").andExpect(jsonPath("$.details.year").value(2025))
                .andExpect(jsonPath("$.details.month").value(2));
    }

    @Test
    void revalidatesStatusAccountTypeAndCheckCompatibility() throws Exception {
        request.put("resultAccountId", income);
        rejected(409, "INVALID_ACCOUNT").andExpect(jsonPath("$.details.reason").value("NOT_EXPENSE"));
        request.put("resultAccountId", expense);
        request.put("direction", "INCOME");
        rejected(409, "INVALID_ACCOUNT").andExpect(jsonPath("$.details.reason").value("NOT_INCOME"));
        request.put("direction", "EXPENSE");
        jdbc.update("UPDATE accounts SET is_active = false WHERE id = ?", expense);
        rejected(409, "INVALID_ACCOUNT").andExpect(jsonPath("$.details.reason").value("INACTIVE"));
        jdbc.update("UPDATE accounts SET is_active = true, is_postable = false WHERE id = ?", expense);
        rejected(409, "INVALID_ACCOUNT").andExpect(jsonPath("$.details.reason").value("NOT_POSTABLE"));
        jdbc.update("UPDATE accounts SET is_postable = true WHERE id = ?", expense);
        jdbc.update("UPDATE payment_methods SET is_active = false WHERE id = ?", method);
        rejected(409, "PAYMENT_METHOD_INACTIVE");
        jdbc.update("UPDATE payment_methods SET is_active = true, financial_account_type = 'BANK' WHERE id = ?", method);
        rejected(409, "ACCOUNT_TYPE_MISMATCH").andExpect(jsonPath("$.details.expectedType").value("BANK"));
        jdbc.update("UPDATE payment_methods SET financial_account_type = 'CHECKS' WHERE id = ?", method);
        rejected(400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains("check")));
        jdbc.update("UPDATE payment_methods SET financial_account_type = 'CASH' WHERE id = ?", method);
        jdbc.update("UPDATE financial_accounts SET account_type = 'CHECKS' WHERE id = ?", financial);
        rejected(400, "VALIDATION_ERROR").andExpect(jsonPath("$.details.fields", contains("check")));
        jdbc.update("UPDATE financial_accounts SET is_active = false, account_type = 'CASH' WHERE id = ?", financial);
        rejected(409, "FINANCIAL_ACCOUNT_INACTIVE");
        jdbc.update("UPDATE financial_accounts SET is_active = true WHERE id = ?", financial);
        jdbc.update("UPDATE third_parties SET is_active = false WHERE id = ?", party);
        rejected(409, "THIRD_PARTY_INACTIVE");
    }

    @Test
    void restrictsWritesAndLetsAccountantReadCatalogs() throws Exception {
        send(null).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        send(UserRole.TEACHER).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        for (String path : Set.of("accounts", "financial-accounts", "payment-methods", "third-parties")) {
            mvc.perform(get("/api/" + path).with(user(principal(UserRole.ACCOUNTANT)))).andExpect(status().isOk());
        }
        jdbc.update("UPDATE third_parties SET is_active = false WHERE id = ?", party);
        mvc.perform(get("/api/third-parties").param("search", "Ferretería Ríos").param("activeOnly", "true")
                        .with(user(principal(UserRole.ACCOUNTANT))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    private int account(String number, String name, String type) {
        return insert("INSERT INTO accounts (number_code, name, account_type) VALUES (?, ?, ?::account_type) RETURNING id",
                number, name, type);
    }

    private int insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private AuthenticatedUser principal(UserRole role) {
        return new AuthenticatedUser(userId, "ana-us68@example.com", "Ana", "Pérez", Set.of(role), true, null);
    }

    private ResultActions send(UserRole role) throws Exception {
        // Cada confirmación debe leer de nuevo los catálogos modificados por JDBC.
        entities.clear();
        Cookie token = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        var post = post(URL).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request))
                .cookie(token).header("X-XSRF-TOKEN", token.getValue());
        return mvc.perform(role == null ? post : post.with(user(principal(role))));
    }

    private ResultActions rejected(int statusCode, String code) throws Exception {
        ResultActions result = send(UserRole.STAFF).andExpect(status().is(statusCode))
                .andExpect(content().contentType("application/problem+json")).andExpect(jsonPath("$.code").value(code));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cash_transactions WHERE created_by_user_id = ?",
                Integer.class, userId)).isZero();
        return result;
    }
}
