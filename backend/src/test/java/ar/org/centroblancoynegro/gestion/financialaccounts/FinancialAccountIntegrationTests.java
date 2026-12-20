package ar.org.centroblancoynegro.gestion.financialaccounts;

import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-67: administrar las cuentas financieras. Corre contra la base de tests
 * (que ya trae las cuentas financieras iniciales); cada test se deshace al
 * terminar. Las cuentas del plan de prueba usan números 9.x.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FinancialAccountIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/financial-accounts";
    private static final Date CANCELLED_ON = Date.valueOf("2026-03-11");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    /** El pedido corre dentro de la transacción del test: hay que bajar los cambios antes de leer con SQL. */
    @Autowired
    EntityManager entityManager;

    @Autowired
    Clock clock;

    /** Sesión iniciada con su token CSRF. */
    private record Login(MockHttpSession session, Cookie xsrf) {
    }

    private Login accountant;

    private int assetId;
    private int otherAssetId;
    private int inactiveAssetId;
    private int titleAssetId;
    private int incomeId;
    private int expenseId;
    private int paymentMethodId;
    private int receipts;

    @BeforeEach
    void setUp() throws Exception {
        accountant = login("contador@test.com", "ACCOUNTANT");

        int rootId = insertAccount(null, "9", "Cuentas de prueba", "ASSET", false, true);
        assetId = insertAccount(rootId, "9.1", "Caja de prueba", "ASSET", true, true);
        otherAssetId = insertAccount(rootId, "9.2", "Banco de prueba", "ASSET", true, true);
        inactiveAssetId = insertAccount(rootId, "9.3", "Activo inactivo", "ASSET", true, false);
        titleAssetId = insertAccount(rootId, "9.4", "Activo título", "ASSET", false, true);
        incomeId = insertAccount(rootId, "9.5", "Ingreso de prueba", "INCOME", true, true);
        expenseId = insertAccount(rootId, "9.6", "Gasto de prueba", "EXPENSE", true, true);
        paymentMethodId = jdbc.queryForObject(
                "INSERT INTO payment_methods (name) VALUES ('Medio de prueba') RETURNING id", Integer.class);
    }

    // ---- Ver -------------------------------------------------------------

    @Test
    void list_returnsEveryAccountWithItsData_includingInactiveOnes() throws Exception {
        int id = insertFinancialAccount("Caja sede", "CAJA-T1", "CASH", assetId, true);
        int inactiveId = insertFinancialAccount("Cheques viejos", null, "CHECKS", otherAssetId, false);

        mvc.perform(get(URL).session(accountant.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(at(id, "name")).value("Caja sede"))
                .andExpect(jsonPath(at(id, "code")).value("CAJA-T1"))
                .andExpect(jsonPath(at(id, "accountType")).value("CASH"))
                .andExpect(jsonPath(at(id, "account.id")).value(assetId))
                .andExpect(jsonPath(at(id, "account.numberCode")).value("9.1"))
                .andExpect(jsonPath(at(id, "account.name")).value("Caja de prueba"))
                .andExpect(jsonPath(at(id, "balance")).value(0.0))
                .andExpect(jsonPath(at(id, "hasMovements")).value(false))
                .andExpect(jsonPath(at(id, "activeCollector")).value((Object) null))
                .andExpect(jsonPath(at(id, "isActive")).value(true))
                .andExpect(jsonPath(at(inactiveId, "code")).value((Object) null))
                .andExpect(jsonPath(at(inactiveId, "isActive")).value(false));
    }

    @Test
    void balance_isWhatCameInMinusWhatWentOut_withoutCancelledMovements() throws Exception {
        int id = insertFinancialAccount("Caja sede", null, "CASH", assetId, true);
        int bankId = insertFinancialAccount("Banco", null, "BANK", otherAssetId, true);
        insertPayment(id, "1000.00", false);
        insertPayment(id, "500.00", true);
        insertCashTransaction(id, "INCOME", "200.50", false);
        insertCashTransaction(id, "EXPENSE", "300.00", false);
        insertCashTransaction(id, "EXPENSE", "50.00", true);
        insertTransfer(bankId, id, "400.00", false);
        insertTransfer(id, bankId, "100.25", false);
        insertTransfer(bankId, id, "999.00", true);

        // Caja: 1000 + 200,50 − 300 + 400 − 100,25. Banco: − 400 + 100,25.
        mvc.perform(get(URL).session(accountant.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(at(id, "balance")).value(1200.25))
                .andExpect(jsonPath(at(id, "hasMovements")).value(true))
                .andExpect(jsonPath(at(bankId, "balance")).value(-299.75));
    }

    @Test
    void balance_alwaysHasTwoDecimals() throws Exception {
        int id = insertFinancialAccount("Caja sede", null, "CASH", assetId, true);
        insertPayment(id, "1500.00", false);

        mvc.perform(get(URL).session(accountant.session()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"balance\":1500.00")));
    }

    @Test
    void balance_addsTheOpeningBalance_fromItsDateOn() throws Exception {
        LocalDate today = LocalDate.now(clock);
        int id = insertFinancialAccount("Caja sede", null, "CASH", assetId, true);
        int bankId = insertFinancialAccount("Banco", null, "BANK", otherAssetId, true);
        setOpening(id, "5000.50", today.minusDays(30));
        setOpening(bankId, "800.00", today);
        insertPayment(id, "1000.00", false);
        insertCashTransaction(id, "EXPENSE", "300.25", false);
        insertTransfer(id, bankId, "200.00", false);

        // Caja: 5000,50 + 1000 − 300,25 − 200. Banco, que arranca hoy: 800 + 200.
        mvc.perform(get(URL).session(accountant.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(at(id, "balance")).value(5500.25))
                .andExpect(jsonPath(at(bankId, "balance")).value(1000.0));
    }

    @Test
    void balance_ignoresAnOpeningBalanceWithAFutureDate() throws Exception {
        int id = insertFinancialAccount("Caja sede", null, "CASH", assetId, true);
        setOpening(id, "5000.00", LocalDate.now(clock).plusDays(1));
        insertPayment(id, "1000.00", false);

        mvc.perform(get(URL).session(accountant.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(at(id, "balance")).value(1000.0));
    }

    @Test
    void balance_withoutOpeningBalance_isOnlyItsMovements() throws Exception {
        int id = insertFinancialAccount("Caja sede", null, "CASH", assetId, true);
        insertPayment(id, "1000.00", false);
        insertCashTransaction(id, "EXPENSE", "300.00", false);

        mvc.perform(get(URL).session(accountant.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(at(id, "balance")).value(700.0));
    }

    @Test
    void hasMovements_alsoCountsCancelledOnes() throws Exception {
        int id = insertFinancialAccount("Caja sede", null, "CASH", assetId, true);
        insertCashTransaction(id, "EXPENSE", "80.00", true);

        mvc.perform(get(URL).session(accountant.session()))
                .andExpect(jsonPath(at(id, "balance")).value(0.0))
                .andExpect(jsonPath(at(id, "hasMovements")).value(true));
    }

    @Test
    void list_namesTheActiveCollector_butNotAnInactiveOne() throws Exception {
        int id = insertFinancialAccount("A rendir Ibáñez", null, "TO_SETTLE", assetId, true);
        int collectorId = insertCollector(id, "Carlos", "Ibáñez", true);
        int formerId = insertFinancialAccount("A rendir Gómez", null, "TO_SETTLE", otherAssetId, true);
        insertCollector(formerId, "Ana", "Gómez", false);

        mvc.perform(get(URL).session(accountant.session()))
                .andExpect(jsonPath(at(id, "activeCollector.id")).value(collectorId))
                .andExpect(jsonPath(at(id, "activeCollector.firstName")).value("Carlos"))
                .andExpect(jsonPath(at(id, "activeCollector.lastName")).value("Ibáñez"))
                .andExpect(jsonPath(at(formerId, "activeCollector")).value((Object) null));
    }

    // ---- Alta ------------------------------------------------------------

    @Test
    void create_isActiveWithZeroBalance() throws Exception {
        MvcResult result = create("""
                {"name": " Banco Galicia cta. cte. ", "code": " BCO-T2 ", "accountType": "BANK", "accountId": %d}
                """.formatted(assetId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Banco Galicia cta. cte."))
                .andExpect(jsonPath("$.code").value("BCO-T2"))
                .andExpect(jsonPath("$.accountType").value("BANK"))
                .andExpect(jsonPath("$.account.id").value(assetId))
                .andExpect(jsonPath("$.account.numberCode").value("9.1"))
                .andExpect(jsonPath("$.account.name").value("Caja de prueba"))
                .andExpect(jsonPath("$.balance").value(0.0))
                .andExpect(jsonPath("$.hasMovements").value(false))
                .andExpect(jsonPath("$.activeCollector").value((Object) null))
                .andExpect(jsonPath("$.isActive").value(true))
                .andReturn();

        int id = idOf(result);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo(URL + "/" + id);
        assertThat(isActive(id)).isTrue();
    }

    @Test
    void create_withoutCode_savesNoCode_andTwoWithoutCodeDoNotClash() throws Exception {
        create("""
                {"name": "Caja uno", "code": "  ", "accountType": "CASH", "accountId": %d}
                """.formatted(assetId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value((Object) null));
        create(body("Caja dos", null, "CASH", assetId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value((Object) null));
    }

    @Test
    void create_withoutNameTypeOrAccount_isAValidationError() throws Exception {
        expectValidationError(create("""
                {"name": "   ", "code": "X", "accountType": null, "accountId": null}
                """), "name", "accountType", "accountId");
        expectValidationError(create("{}"), "name", "accountType", "accountId");
    }

    @Test
    void create_withUnknownTypeOrAccount_isAValidationError() throws Exception {
        expectValidationError(create("""
                {"name": "Caja", "accountType": "SAFE", "accountId": %d}
                """.formatted(assetId)), "accountType");
        expectValidationError(create(body("Caja", null, "CASH", 999999)), "accountId");
    }

    @Test
    void create_withRepeatedCode_activeOrInactive_isRejectedNamingTheAccount() throws Exception {
        int activeId = insertFinancialAccount("Banco Nación", "BCO-T1", "BANK", assetId, true);
        int inactiveId = insertFinancialAccount("Banco viejo", "BCO-T9", "BANK", assetId, false);

        expectDuplicate(create(body("Otro", "BCO-T1", "BANK", assetId)), activeId, "BCO-T1", "Banco Nación");
        expectDuplicate(create(body("Otro", "BCO-T9", "BANK", assetId)), inactiveId, "BCO-T9", "Banco viejo");
    }

    @Test
    void create_withAnAccountThatCannotBeUsed_isRejectedWithTheReason() throws Exception {
        expectInvalidAccount(create(body("Caja", null, "CASH", inactiveAssetId)), "INACTIVE");
        expectInvalidAccount(create(body("Caja", null, "CASH", titleAssetId)), "NOT_POSTABLE");
        expectInvalidAccount(create(body("Caja", null, "CASH", incomeId)), "NOT_ASSET");
    }

    // ---- Edición ---------------------------------------------------------

    @Test
    void update_changesNameCodeAndAccount() throws Exception {
        int id = insertFinancialAccount("Caja", "CAJA-T1", "CASH", assetId, true);

        update(id, body(" Caja central ", "CAJA-T2", "CASH", otherAssetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value("Caja central"))
                .andExpect(jsonPath("$.code").value("CAJA-T2"))
                .andExpect(jsonPath("$.account.id").value(otherAssetId))
                .andExpect(jsonPath("$.isActive").value(true));

        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT account_id FROM financial_accounts WHERE id = ?", Integer.class, id))
                .isEqualTo(otherAssetId);
    }

    @Test
    void update_keepingItsOwnCode_isNotADuplicate() throws Exception {
        int id = insertFinancialAccount("Caja", "CAJA-T1", "CASH", assetId, true);

        update(id, body("Caja renombrada", "CAJA-T1", "CASH", assetId)).andExpect(status().isOk());
    }

    @Test
    void update_withAnotherAccountsCode_isRejectedNamingIt() throws Exception {
        int otherId = insertFinancialAccount("Banco viejo", "BCO-T9", "BANK", assetId, false);
        int id = insertFinancialAccount("Caja", "CAJA-T1", "CASH", assetId, true);

        expectDuplicate(update(id, body("Caja", "BCO-T9", "CASH", assetId)), otherId, "BCO-T9", "Banco viejo");
    }

    @Test
    void update_withAnAccountThatCannotBeUsed_isRejectedWithTheReason() throws Exception {
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);

        expectInvalidAccount(update(id, body("Caja", null, "CASH", inactiveAssetId)), "INACTIVE");
        expectInvalidAccount(update(id, body("Caja", null, "CASH", titleAssetId)), "NOT_POSTABLE");
        expectInvalidAccount(update(id, body("Caja", null, "CASH", incomeId)), "NOT_ASSET");
    }

    @Test
    void update_withoutName_isAValidationError() throws Exception {
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);

        expectValidationError(update(id, body(" ", null, "CASH", assetId)), "name");
    }

    @Test
    void update_typeOfAnAccountWithoutMovements_changesIt() throws Exception {
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);

        update(id, body("Caja", null, "WALLET", assetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountType").value("WALLET"));
    }

    @Test
    void update_typeOfAnAccountWithMovements_evenCancelled_isRejected() throws Exception {
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);
        insertPayment(id, "100.00", true);

        update(id, body("Caja", null, "BANK", assetId))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("TYPE_CHANGE_NOT_ALLOWED"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void update_otherDataOfAnAccountWithMovements_keepsTheMovements() throws Exception {
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);
        long paymentId = insertPayment(id, "100.00", false);

        update(id, body("Caja central", "CAJA-T5", "CASH", otherAssetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(100.0))
                .andExpect(jsonPath("$.hasMovements").value(true));

        assertThat(paymentAccount(paymentId)).isEqualTo(id);
    }

    @Test
    void update_unknownAccount_isNotFound() throws Exception {
        update(999999, body("Caja", null, "CASH", assetId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FINANCIAL_ACCOUNT_NOT_FOUND"));
    }

    // ---- Desactivar y reactivar ---------------------------------------------

    @Test
    void deactivate_withZeroBalance_keepsTheMovements_thenReactivate() throws Exception {
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);
        int bankId = insertFinancialAccount("Banco", null, "BANK", otherAssetId, true);
        long paymentId = insertPayment(id, "300.00", false);
        insertTransfer(id, bankId, "300.00", false);

        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), accountant)).andExpect(status().isNoContent());
        assertThat(isActive(id)).isFalse();
        assertThat(paymentAccount(paymentId)).isEqualTo(id);
        assertThat(jdbc.queryForObject("SELECT status::text FROM payments WHERE id = ?", String.class, paymentId))
                .isEqualTo("ACTIVE");

        mvc.perform(mutation(post(URL + "/" + id + "/reactivate"), accountant)).andExpect(status().isNoContent());
        assertThat(isActive(id)).isTrue();
    }

    @Test
    void deactivate_withBalance_isRejectedWithTheBalance() throws Exception {
        int id = insertFinancialAccount("Mercado Pago", null, "WALLET", assetId, true);
        insertPayment(id, "124500.00", false);
        insertPayment(id, "50.00", true);

        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), accountant))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("NONZERO_BALANCE"))
                .andExpect(jsonPath("$.details.balance").value(124500.0));
        assertThat(isActive(id)).isTrue();
    }

    @Test
    void deactivate_withNegativeBalance_isRejected() throws Exception {
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);
        insertCashTransaction(id, "EXPENSE", "20.00", false);

        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), accountant))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NONZERO_BALANCE"))
                .andExpect(jsonPath("$.details.balance").value(-20.0));
    }

    @Test
    void deactivate_accountOfAnActiveCollector_isRejectedNamingTheCollector() throws Exception {
        int id = insertFinancialAccount("A rendir Ibáñez", null, "TO_SETTLE", assetId, true);
        int collectorId = insertCollector(id, "Carlos", "Ibáñez", true);

        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), accountant))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_COLLECTOR_ACCOUNT"))
                .andExpect(jsonPath("$.details.collector.id").value(collectorId))
                .andExpect(jsonPath("$.details.collector.firstName").value("Carlos"))
                .andExpect(jsonPath("$.details.collector.lastName").value("Ibáñez"));
        assertThat(isActive(id)).isTrue();
    }

    @Test
    void deactivate_accountOfAnInactiveCollector_isAllowed() throws Exception {
        int id = insertFinancialAccount("A rendir Gómez", null, "TO_SETTLE", assetId, true);
        insertCollector(id, "Ana", "Gómez", false);

        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), accountant)).andExpect(status().isNoContent());
        assertThat(isActive(id)).isFalse();
    }

    @Test
    void thereIsNoDelete() throws Exception {
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);

        mvc.perform(mutation(delete(URL + "/" + id), accountant)).andExpect(status().isMethodNotAllowed());
        assertThat(isActive(id)).isTrue();
    }

    // ---- Permisos --------------------------------------------------------

    @Test
    void administrator_canManageAccounts() throws Exception {
        Login admin = login("admin@test.com", "ADMIN");
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);

        mvc.perform(get(URL).session(admin.session())).andExpect(status().isOk());
        mvc.perform(mutation(post(URL), admin).content(body("Caja nueva", null, "CASH", assetId)))
                .andExpect(status().isCreated());
        mvc.perform(mutation(put(URL + "/" + id), admin).content(body("Caja", null, "CASH", assetId)))
                .andExpect(status().isOk());
        mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), admin)).andExpect(status().isNoContent());
        mvc.perform(mutation(post(URL + "/" + id + "/reactivate"), admin)).andExpect(status().isNoContent());
    }

    @Test
    void secretary_canSeeButNotManage() throws Exception {
        Login staff = login("secretaria@test.com", "STAFF");
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);

        mvc.perform(get(URL).session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(at(id, "name")).value("Caja"));
        expectForbidden(mvc.perform(mutation(post(URL), staff).content(body("Caja", null, "CASH", assetId))));
        expectForbidden(mvc.perform(mutation(put(URL + "/" + id), staff).content(body("X", null, "CASH", assetId))));
        expectForbidden(mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), staff)));
        expectForbidden(mvc.perform(mutation(post(URL + "/" + id + "/reactivate"), staff)));
        assertThat(isActive(id)).isTrue();
    }

    @Test
    void userWithoutAnAllowedRole_cannotSeeNorManage() throws Exception {
        Login member = login("socio@test.com", "MEMBER");
        int id = insertFinancialAccount("Caja", null, "CASH", assetId, true);

        expectForbidden(mvc.perform(get(URL).session(member.session())));
        expectForbidden(mvc.perform(mutation(post(URL), member).content(body("Caja", null, "CASH", assetId))));
        expectForbidden(mvc.perform(mutation(post(URL + "/" + id + "/deactivate"), member)));
    }

    @Test
    void withoutSession_everyEndpointIsUnauthenticated() throws Exception {
        Cookie xsrf = accountant.xsrf();
        expectUnauthenticated(mvc.perform(get(URL)));
        expectUnauthenticated(mvc.perform(withXsrf(post(URL), xsrf).content("{}")));
        expectUnauthenticated(mvc.perform(withXsrf(put(URL + "/1"), xsrf).content("{}")));
        expectUnauthenticated(mvc.perform(withXsrf(post(URL + "/1/deactivate"), xsrf)));
        expectUnauthenticated(mvc.perform(withXsrf(post(URL + "/1/reactivate"), xsrf)));
    }

    // ---- Ayudas ----------------------------------------------------------

    /** Ruta JSON a un campo de la cuenta con ese id dentro del listado. */
    private static String at(int id, String field) {
        return "$[?(@.id == %d)].%s".formatted(id, field);
    }

    private Login login(String email, String role) throws Exception {
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?) RETURNING id", Integer.class, role);
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, personId, email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

        Cookie anonymousXsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .cookie(anonymousXsrf)
                        .header("X-XSRF-TOKEN", anonymousXsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn();
        // Al entrar, Spring borra el token anterior (cookie vacía) y manda uno nuevo: se usa el último.
        Cookie xsrf = Arrays.stream(result.getResponse().getCookies())
                .filter(c -> c.getName().equals("XSRF-TOKEN") && !c.getValue().isEmpty())
                .reduce((first, second) -> second)
                .orElseThrow();
        return new Login((MockHttpSession) result.getRequest().getSession(false), xsrf);
    }

    private MockHttpServletRequestBuilder withXsrf(MockHttpServletRequestBuilder request, Cookie xsrf) {
        return request.cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON);
    }

    private MockHttpServletRequestBuilder mutation(MockHttpServletRequestBuilder request, Login login) {
        return withXsrf(request, login.xsrf()).session(login.session());
    }

    private ResultActions create(String json) throws Exception {
        return mvc.perform(mutation(post(URL), accountant).content(json));
    }

    private ResultActions update(int id, String json) throws Exception {
        return mvc.perform(mutation(put(URL + "/" + id), accountant).content(json));
    }

    private static String body(String name, String code, String type, int accountId) {
        return """
                {"name": "%s", "code": %s, "accountType": "%s", "accountId": %d}
                """.formatted(name, code == null ? "null" : "\"" + code + "\"", type, accountId);
    }

    private void expectUnauthenticated(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private void expectForbidden(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private void expectValidationError(ResultActions result, String... fields) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder((Object[]) fields)));
    }

    private void expectDuplicate(ResultActions result, int id, String code, String name) throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DUPLICATE_CODE"))
                .andExpect(jsonPath("$.title").isString())
                .andExpect(jsonPath("$.details.financialAccount.id").value(id))
                .andExpect(jsonPath("$.details.financialAccount.code").value(code))
                .andExpect(jsonPath("$.details.financialAccount.name").value(name));
    }

    private void expectInvalidAccount(ResultActions result, String reason) throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("INVALID_ACCOUNT"))
                .andExpect(jsonPath("$.details.reason").value(reason));
    }

    private int idOf(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        return Integer.parseInt(body.replaceAll("(?s)^\\{\"id\":(\\d+),.*", "$1"));
    }

    private int insertAccount(Integer parentId, String numberCode, String name, String type,
                              boolean postable, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO accounts (parent_id, number_code, name, account_type, is_postable, is_active)
                VALUES (?, ?, ?, ?::account_type, ?, ?) RETURNING id
                """, Integer.class, parentId, numberCode, name, type, postable, active);
    }

    private int insertFinancialAccount(String name, String code, String type, int accountId, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, code, account_type, account_id, is_active)
                VALUES (?, ?, ?::financial_account_type, ?, ?) RETURNING id
                """, Integer.class, name, code, type, accountId, active);
    }

    /** El saldo de arranque se carga por script, no por la API. */
    private void setOpening(int id, String balance, LocalDate date) {
        jdbc.update("UPDATE financial_accounts SET opening_balance = ?, opening_date = ? WHERE id = ?",
                new BigDecimal(balance), date, id);
    }

    private long insertPayment(int financialAccountId, String amount, boolean cancelled) {
        return jdbc.queryForObject("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on,
                                      total_amount, status, cancelled_on)
                VALUES (?, ?, ?, DATE '2026-03-10', ?, ?::record_status, ?)
                RETURNING id
                """, Long.class, "T-" + (++receipts), paymentMethodId, financialAccountId, new BigDecimal(amount),
                cancelled ? "CANCELLED" : "ACTIVE", cancelled ? CANCELLED_ON : null);
    }

    private void insertCashTransaction(int financialAccountId, String direction, String amount, boolean cancelled) {
        jdbc.update("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id, payment_method_id,
                                               transaction_date, description, total_amount, status, cancelled_on)
                VALUES (?::transaction_direction, ?, ?, ?, DATE '2026-03-10', 'Prueba', ?, ?::record_status, ?)
                """, direction, direction.equals("INCOME") ? incomeId : expenseId, financialAccountId,
                paymentMethodId, new BigDecimal(amount),
                cancelled ? "CANCELLED" : "ACTIVE", cancelled ? CANCELLED_ON : null);
    }

    private void insertTransfer(int fromId, int toId, String amount, boolean cancelled) {
        jdbc.update("""
                INSERT INTO account_transfers (from_financial_account_id, to_financial_account_id, transfer_date,
                                               amount, status, cancelled_on)
                VALUES (?, ?, DATE '2026-03-10', ?, ?::record_status, ?)
                """, fromId, toId, new BigDecimal(amount),
                cancelled ? "CANCELLED" : "ACTIVE", cancelled ? CANCELLED_ON : null);
    }

    private int insertCollector(int financialAccountId, String firstName, String lastName, boolean active) {
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES (?, ?) RETURNING id",
                Integer.class, firstName, lastName);
        return jdbc.queryForObject("""
                INSERT INTO collectors (person_id, financial_account_id, is_active) VALUES (?, ?, ?) RETURNING id
                """, Integer.class, personId, financialAccountId, active);
    }

    private boolean isActive(int id) {
        entityManager.flush();
        return Boolean.TRUE.equals(
                jdbc.queryForObject("SELECT is_active FROM financial_accounts WHERE id = ?", Boolean.class, id));
    }

    private Integer paymentAccount(long paymentId) {
        entityManager.flush();
        return jdbc.queryForObject("SELECT financial_account_id FROM payments WHERE id = ?", Integer.class, paymentId);
    }
}
