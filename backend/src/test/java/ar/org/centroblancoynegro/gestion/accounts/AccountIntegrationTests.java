package ar.org.centroblancoynegro.gestion.accounts;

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

import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-63: administrar el plan de cuentas. Corre contra la base de tests (que
 * ya trae el plan inicial); cada test se deshace al terminar. Las cuentas de
 * prueba usan números 9.x para no chocar con el plan inicial.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountIntegrationTests {

    private static final String PASSWORD = "Contador2026";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    /** El pedido corre dentro de la transacción del test: hay que bajar los cambios antes de leer con SQL. */
    @Autowired
    EntityManager entityManager;

    private MockHttpSession session;
    private Cookie xsrf;

    private int rootId;
    private int childId;

    @BeforeEach
    void loginAndCreateAccounts() throws Exception {
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Jorge', 'Lell') RETURNING id", Integer.class);
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, 'contador@test.com', ?) RETURNING id",
                Integer.class, personId, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, 'ACCOUNTANT')", userId);

        Cookie anonymousXsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        MvcResult login = mvc.perform(post("/api/auth/login")
                        .cookie(anonymousXsrf)
                        .header("X-XSRF-TOKEN", anonymousXsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "contador@test.com")
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn();
        session = (MockHttpSession) login.getRequest().getSession(false);
        // Al entrar, Spring borra el token anterior (cookie vacía) y manda uno nuevo: se usa el último.
        xsrf = Arrays.stream(login.getResponse().getCookies())
                .filter(c -> c.getName().equals("XSRF-TOKEN") && !c.getValue().isEmpty())
                .reduce((first, second) -> second)
                .orElseThrow();

        rootId = insertAccount(null, "9", "TST", "Cuentas de prueba", null, false, true);
        childId = insertAccount(rootId, "9.1", "TST1", "Prueba uno", "INCOME", true, true);
    }

    // ---- Ver -------------------------------------------------------------

    @Test
    void list_returnsEveryAccountWithItsData_includingInactiveOnes() throws Exception {
        int inactiveId = insertAccount(rootId, "9.2", null, "Prueba inactiva", "EXPENSE", true, false);

        mvc.perform(get("/api/accounts").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == %d)].parentId".formatted(childId)).value(rootId))
                .andExpect(jsonPath("$[?(@.id == %d)].numberCode".formatted(childId)).value("9.1"))
                .andExpect(jsonPath("$[?(@.id == %d)].code".formatted(childId)).value("TST1"))
                .andExpect(jsonPath("$[?(@.id == %d)].name".formatted(childId)).value("Prueba uno"))
                .andExpect(jsonPath("$[?(@.id == %d)].accountType".formatted(childId)).value("INCOME"))
                .andExpect(jsonPath("$[?(@.id == %d)].isPostable".formatted(childId)).value(true))
                .andExpect(jsonPath("$[?(@.id == %d)].isActive".formatted(childId)).value(true))
                .andExpect(jsonPath("$[?(@.id == %d)].parentId".formatted(rootId)).value((Object) null))
                .andExpect(jsonPath("$[?(@.id == %d)].accountType".formatted(rootId)).value((Object) null))
                .andExpect(jsonPath("$[?(@.id == %d)].isActive".formatted(inactiveId)).value(false));
    }

    @Test
    void withoutSession_everyEndpointIsUnauthenticated() throws Exception {
        expectUnauthenticated(mvc.perform(get("/api/accounts")));
        expectUnauthenticated(mvc.perform(withXsrf(post("/api/accounts")).content("{}")));
        expectUnauthenticated(mvc.perform(withXsrf(put("/api/accounts/" + childId)).content("{}")));
        expectUnauthenticated(mvc.perform(withXsrf(post("/api/accounts/" + childId + "/deactivate"))));
        expectUnauthenticated(mvc.perform(withXsrf(post("/api/accounts/" + childId + "/reactivate"))));
        expectUnauthenticated(mvc.perform(withXsrf(delete("/api/accounts/" + childId))));
    }

    // ---- Alta ------------------------------------------------------------

    @Test
    void create_underAParent_isActiveAndBelowIt() throws Exception {
        MvcResult result = create("""
                {"parentId": %d, "numberCode": " 9.3 ", "code": " RIFAS ", "name": " Rifas y eventos ",
                 "accountType": "INCOME", "isPostable": true}
                """.formatted(rootId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.parentId").value(rootId))
                .andExpect(jsonPath("$.numberCode").value("9.3"))
                .andExpect(jsonPath("$.code").value("RIFAS"))
                .andExpect(jsonPath("$.name").value("Rifas y eventos"))
                .andExpect(jsonPath("$.accountType").value("INCOME"))
                .andExpect(jsonPath("$.isPostable").value(true))
                .andExpect(jsonPath("$.isActive").value(true))
                .andReturn();

        int id = idOf(result);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo("/api/accounts/" + id);
        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM accounts WHERE id = ?", id);
        assertThat(row.get("parent_id")).isEqualTo(rootId);
        assertThat(row.get("is_active")).isEqualTo(true);
    }

    @Test
    void create_withoutParent_isARootAccount() throws Exception {
        create("""
                {"parentId": null, "numberCode": "8", "code": null, "name": "Otra raíz",
                 "accountType": null, "isPostable": false}
                """)
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.parentId").value((Object) null))
                .andExpect(jsonPath("$.code").value((Object) null))
                .andExpect(jsonPath("$.accountType").value((Object) null))
                .andExpect(jsonPath("$.isPostable").value(false));
    }

    @Test
    void create_withEmptyCode_savesNoCode() throws Exception {
        create("""
                {"parentId": %d, "numberCode": "9.4", "code": "   ", "name": "Sin código", "isPostable": true}
                """.formatted(rootId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value((Object) null));
    }

    @Test
    void create_withRepeatedNumber_activeOrInactive_isRejectedNamingTheAccount() throws Exception {
        expectDuplicate(create("""
                {"parentId": %d, "numberCode": "9.1", "name": "Repetida", "isPostable": true}
                """.formatted(rootId)), "DUPLICATE_NUMBER_CODE", childId, "9.1", "Prueba uno");

        int inactiveId = insertAccount(rootId, "9.2", null, "Prueba inactiva", null, true, false);
        expectDuplicate(create("""
                {"parentId": %d, "numberCode": "9.2", "name": "Repetida", "isPostable": true}
                """.formatted(rootId)), "DUPLICATE_NUMBER_CODE", inactiveId, "9.2", "Prueba inactiva");
    }

    @Test
    void create_withRepeatedCode_activeOrInactive_isRejectedNamingTheAccount() throws Exception {
        expectDuplicate(create("""
                {"parentId": %d, "numberCode": "9.5", "code": "TST1", "name": "Repetida", "isPostable": true}
                """.formatted(rootId)), "DUPLICATE_CODE", childId, "9.1", "Prueba uno");

        int inactiveId = insertAccount(rootId, "9.2", "INAC", "Prueba inactiva", null, true, false);
        expectDuplicate(create("""
                {"parentId": %d, "numberCode": "9.5", "code": "INAC", "name": "Repetida", "isPostable": true}
                """.formatted(rootId)), "DUPLICATE_CODE", inactiveId, "9.2", "Prueba inactiva");
    }

    @Test
    void create_withoutNumberOrName_isAValidationError() throws Exception {
        expectValidationError(create("""
                {"parentId": null, "numberCode": "  ", "name": "", "isPostable": true}
                """), "numberCode", "name");
        expectValidationError(create("""
                {"parentId": null, "name": "Sin número", "isPostable": true}
                """), "numberCode");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM accounts WHERE name = 'Sin número'", Integer.class))
                .isZero();
    }

    @Test
    void create_withUnknownType_isAValidationError() throws Exception {
        expectValidationError(create("""
                {"parentId": null, "numberCode": "8", "name": "X", "accountType": "OTRO", "isPostable": true}
                """), "accountType");
    }

    @Test
    void create_withUnknownParent_isAValidationError() throws Exception {
        expectValidationError(create("""
                {"parentId": -1, "numberCode": "8", "name": "X", "isPostable": true}
                """), "parentId");
    }

    // ---- Editar ----------------------------------------------------------

    @Test
    void update_changesNameTypeAndPostable_butNotNumberCodeOrParent() throws Exception {
        update(childId, """
                {"name": " Prueba renombrada ", "accountType": "EXPENSE", "isPostable": false}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(childId))
                .andExpect(jsonPath("$.name").value("Prueba renombrada"))
                .andExpect(jsonPath("$.accountType").value("EXPENSE"))
                .andExpect(jsonPath("$.isPostable").value(false))
                .andExpect(jsonPath("$.numberCode").value("9.1"))
                .andExpect(jsonPath("$.code").value("TST1"))
                .andExpect(jsonPath("$.parentId").value(rootId))
                .andExpect(jsonPath("$.isActive").value(true));

        entityManager.flush();
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM accounts WHERE id = ?", childId);
        assertThat(row.get("name")).isEqualTo("Prueba renombrada");
        assertThat(row.get("account_type")).hasToString("EXPENSE");
        assertThat(row.get("is_postable")).isEqualTo(false);
    }

    @Test
    void update_canLeaveTheTypeEmpty() throws Exception {
        update(childId, """
                {"name": "Prueba uno", "accountType": null, "isPostable": true}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountType").value((Object) null));
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT account_type FROM accounts WHERE id = ?", String.class, childId))
                .isNull();
    }

    @Test
    void update_withoutName_isAValidationError() throws Exception {
        expectValidationError(update(childId, """
                {"name": "   ", "accountType": null, "isPostable": true}
                """), "name");
    }

    @Test
    void update_unknownAccount_isNotFound() throws Exception {
        update(-1, """
                {"name": "X", "isPostable": true}
                """)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
    }

    // ---- Desactivar y reactivar -----------------------------------------

    @Test
    void deactivate_thenReactivate() throws Exception {
        mvc.perform(mutation(post("/api/accounts/" + childId + "/deactivate"))).andExpect(status().isNoContent());
        assertThat(isActive(childId)).isFalse();

        mvc.perform(mutation(post("/api/accounts/" + childId + "/reactivate"))).andExpect(status().isNoContent());
        assertThat(isActive(childId)).isTrue();
    }

    // ---- Eliminar --------------------------------------------------------

    @Test
    void delete_unusedAccount_removesIt() throws Exception {
        mvc.perform(mutation(delete("/api/accounts/" + childId))).andExpect(status().isNoContent());
        entityManager.flush();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM accounts WHERE id = ?", Integer.class, childId))
                .isZero();
    }

    @Test
    void delete_withChildren_activeOrInactive_isRejected() throws Exception {
        jdbc.update("UPDATE accounts SET is_active = false WHERE id = ?", childId);

        mvc.perform(mutation(delete("/api/accounts/" + rootId)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("ACCOUNT_HAS_CHILDREN"))
                .andExpect(jsonPath("$.details").doesNotExist());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM accounts WHERE id = ?", Integer.class, rootId))
                .isOne();
    }

    @Test
    void delete_withMovements_isRejected() throws Exception {
        insertCashTransaction(childId);

        mvc.perform(mutation(delete("/api/accounts/" + childId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_HAS_MOVEMENTS"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void delete_usedInConfiguration_isRejectedSayingWhere() throws Exception {
        jdbc.update("INSERT INTO member_categories (name, income_account_id) VALUES ('Cat. prueba', ?)", childId);
        Integer disciplineId = jdbc.queryForObject(
                "INSERT INTO disciplines (name, icon, default_income_account_id) VALUES ('Disc. prueba', 'lucide:trophy', ?) RETURNING id",
                Integer.class, childId);
        jdbc.update("INSERT INTO discipline_groups (discipline_id, name, income_account_id) VALUES (?, 'G', ?)",
                disciplineId, childId);
        jdbc.update("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id)
                VALUES ('TSTBC', 'Concepto prueba', 'OTHER', ?)
                """, childId);
        jdbc.update("INSERT INTO financial_accounts (name, account_type, account_id) VALUES ('FA prueba', 'CASH', ?)",
                childId);
        jdbc.update("""
                INSERT INTO payment_methods (name, has_fee, fee_percentage, fee_expense_account_id)
                VALUES ('MP prueba', true, 1, ?)
                """, childId);

        mvc.perform(mutation(delete("/api/accounts/" + childId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_IN_USE"))
                .andExpect(jsonPath("$.details.usedIn", containsInAnyOrder("BILLABLE_CONCEPT", "MEMBER_CATEGORY",
                        "DISCIPLINE", "DISCIPLINE_GROUP", "FINANCIAL_ACCOUNT", "PAYMENT_METHOD")));
    }

    @Test
    void delete_usedOnlyByAGroup_namesOnlyTheGroup() throws Exception {
        Integer disciplineId = jdbc.queryForObject(
                "INSERT INTO disciplines (name, icon) VALUES ('Disc. prueba', 'lucide:trophy') RETURNING id", Integer.class);
        jdbc.update("INSERT INTO discipline_groups (discipline_id, name, income_account_id) VALUES (?, 'G', ?)",
                disciplineId, childId);

        mvc.perform(mutation(delete("/api/accounts/" + childId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.usedIn", containsInAnyOrder("DISCIPLINE_GROUP")));
    }

    // ---- Lo que no toca --------------------------------------------------

    @Test
    void changingPostableOrType_keepsTheMovementsOnTheAccount() throws Exception {
        long movementId = insertCashTransaction(childId);

        update(childId, """
                {"name": "Prueba uno", "accountType": "EXPENSE", "isPostable": false}
                """).andExpect(status().isOk());
        entityManager.flush();

        assertThat(jdbc.queryForObject("SELECT result_account_id FROM cash_transactions WHERE id = ?",
                Integer.class, movementId)).isEqualTo(childId);
    }

    @Test
    void deactivating_doesNotUnassignTheGroup() throws Exception {
        Integer disciplineId = jdbc.queryForObject(
                "INSERT INTO disciplines (name, icon) VALUES ('Disc. prueba', 'lucide:trophy') RETURNING id", Integer.class);
        Integer groupId = jdbc.queryForObject(
                "INSERT INTO discipline_groups (discipline_id, name, income_account_id) VALUES (?, 'G', ?) RETURNING id",
                Integer.class, disciplineId, childId);

        mvc.perform(mutation(post("/api/accounts/" + childId + "/deactivate"))).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT income_account_id FROM discipline_groups WHERE id = ?",
                Integer.class, groupId)).isEqualTo(childId);
        mvc.perform(get("/api/accounts").session(session))
                .andExpect(jsonPath("$[?(@.isActive == true)].id", not(hasItem(childId))));
    }

    // ---- Ayudas ----------------------------------------------------------

    private MockHttpServletRequestBuilder withXsrf(MockHttpServletRequestBuilder request) {
        return request.cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON);
    }

    private MockHttpServletRequestBuilder mutation(MockHttpServletRequestBuilder request) {
        return withXsrf(request).session(session);
    }

    private ResultActions create(String json) throws Exception {
        return mvc.perform(mutation(post("/api/accounts")).content(json));
    }

    private ResultActions update(int id, String json) throws Exception {
        return mvc.perform(mutation(put("/api/accounts/" + id)).content(json));
    }

    private void expectUnauthenticated(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private void expectValidationError(ResultActions result, String... fields) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder((Object[]) fields)));
    }

    private void expectDuplicate(ResultActions result, String code, int id, String numberCode, String name)
            throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.title").isString())
                .andExpect(jsonPath("$.details.account.id").value(id))
                .andExpect(jsonPath("$.details.account.numberCode").value(numberCode))
                .andExpect(jsonPath("$.details.account.name").value(name));
    }

    private int idOf(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        return Integer.parseInt(body.replaceAll("(?s).*\"id\"\\s*:\\s*(\\d+).*", "$1"));
    }

    private int insertAccount(Integer parentId, String numberCode, String code, String name, String type,
                              boolean postable, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO accounts (parent_id, number_code, code, name, account_type, is_postable, is_active)
                VALUES (?, ?, ?, ?, ?::account_type, ?, ?) RETURNING id
                """, Integer.class, parentId, numberCode, code, name, type, postable, active);
    }

    /** Un ingreso imputado a la cuenta, con su propia cuenta financiera y medio de pago. */
    private long insertCashTransaction(int resultAccountId) {
        int assetId = insertAccount(rootId, "9.9", null, "Caja de prueba", "ASSET", true, true);
        Integer financialAccountId = jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES ('Caja de prueba', 'CASH', ?) RETURNING id
                """, Integer.class, assetId);
        Integer paymentMethodId = jdbc.queryForObject(
                "INSERT INTO payment_methods (name) VALUES ('Efectivo de prueba') RETURNING id", Integer.class);
        return jdbc.queryForObject("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id,
                                               payment_method_id, transaction_date, description, total_amount)
                VALUES ('INCOME', ?, ?, ?, DATE '2026-03-10', 'Prueba', 100)
                RETURNING id
                """, Long.class, resultAccountId, financialAccountId, paymentMethodId);
    }

    private boolean isActive(int id) {
        entityManager.flush();
        return Boolean.TRUE.equals(
                jdbc.queryForObject("SELECT is_active FROM accounts WHERE id = ?", Boolean.class, id));
    }
}
