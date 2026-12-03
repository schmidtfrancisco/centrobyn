package ar.org.centroblancoynegro.gestion.membercategories;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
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
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-12: administrar el catálogo de categorías de socio. Corre contra la base
 * de tests; cada test se deshace al terminar. Las cuentas del plan de prueba
 * usan números 9.x.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberCategoryIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/member-categories";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    /** El pedido corre dentro de la transacción del test: hay que bajar los cambios antes de leer con SQL. */
    @Autowired
    EntityManager entityManager;

    /** Sesión iniciada con su token CSRF. */
    private record Login(MockHttpSession session, Cookie xsrf) {
    }

    private Login admin;

    private int incomeId;
    private int otherIncomeId;
    private int inactiveIncomeId;
    private int titleIncomeId;
    private int assetId;
    private int people;

    @BeforeEach
    void setUp() throws Exception {
        admin = login("admin@test.com", "ADMIN");

        int rootId = insertAccount(null, "9", "Cuentas de prueba", "INCOME", false, true);
        incomeId = insertAccount(rootId, "9.1", "Cuotas sociales", "INCOME", true, true);
        otherIncomeId = insertAccount(rootId, "9.2", "Cuotas de pileta", "INCOME", true, true);
        inactiveIncomeId = insertAccount(rootId, "9.3", "Ingreso inactivo", "INCOME", true, false);
        titleIncomeId = insertAccount(rootId, "9.4", "Ingreso título", "INCOME", false, true);
        assetId = insertAccount(rootId, "9.5", "Caja de prueba", "ASSET", true, true);
    }

    // ---- Listado ---------------------------------------------------------

    @Test
    void list_returnsEveryCategoryWithItsData_includingInactiveOnes() throws Exception {
        int id = insertCategory("CAD", "Cadete", 13, 17, true, incomeId);
        jdbc.update("UPDATE member_categories SET description = 'De 13 a 17', charges_enrollment = true WHERE id = ?",
                id);
        int inactiveId = insertCategory(null, "Adherente", null, null, false, null);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(at(id, "code")).value("CAD"))
                .andExpect(jsonPath(at(id, "name")).value("Cadete"))
                .andExpect(jsonPath(at(id, "description")).value("De 13 a 17"))
                .andExpect(jsonPath(at(id, "minAge")).value(13))
                .andExpect(jsonPath(at(id, "maxAge")).value(17))
                .andExpect(jsonPath(at(id, "chargesEnrollment")).value(true))
                .andExpect(jsonPath(at(id, "incomeAccount.id")).value(incomeId))
                .andExpect(jsonPath(at(id, "incomeAccount.numberCode")).value("9.1"))
                .andExpect(jsonPath(at(id, "incomeAccount.name")).value("Cuotas sociales"))
                .andExpect(jsonPath(at(id, "currentPrice")).value((Object) null))
                .andExpect(jsonPath(at(id, "membersCount")).value(0))
                .andExpect(jsonPath(at(id, "isActive")).value(true))
                .andExpect(jsonPath(at(inactiveId, "code")).value((Object) null))
                .andExpect(jsonPath(at(inactiveId, "minAge")).value((Object) null))
                .andExpect(jsonPath(at(inactiveId, "maxAge")).value((Object) null))
                .andExpect(jsonPath(at(inactiveId, "incomeAccount")).value((Object) null))
                .andExpect(jsonPath(at(inactiveId, "isActive")).value(false));
    }

    @Test
    void membersCount_countsOnlyActiveMembers() throws Exception {
        int id = insertCategory("CAD", "Cadete", 13, 17, true, null);
        insertMember(id, true);
        insertMember(id, true);
        insertMember(id, false);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath(at(id, "membersCount")).value(2));
    }

    @Test
    void currentPrice_isTheLatestPriceOfTheDefaultConceptThatAlreadyStarted() throws Exception {
        LocalDate today = LocalDate.now(ClockConfig.CLUB_ZONE);
        int id = insertCategory("CAD", "Cadete", 13, 17, true, null);
        int conceptId = insertMembershipConcept(id, true, null);
        insertPrice(conceptId, "7000.00", today.minusMonths(3));
        insertPrice(conceptId, "8500.00", today);
        insertPrice(conceptId, "9900.00", today.plusDays(1));
        // Un concepto de cuota que no es el por defecto no define el precio de la categoría.
        int otherId = insertMembershipConcept(id, false, "Cuota con descuento");
        insertPrice(otherId, "1.00", today.minusDays(1));

        int futureOnlyId = insertCategory("INF", "Infantil", 4, 12, true, null);
        insertPrice(insertMembershipConcept(futureOnlyId, true, null), "6000.00", today.plusDays(10));

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath(at(id, "currentPrice")).value(8500.0))
                .andExpect(jsonPath(at(futureOnlyId, "currentPrice")).value((Object) null));
    }

    @Test
    void list_canBeSeenByAnyUserWithASession() throws Exception {
        int id = insertCategory("CAD", "Cadete", 13, 17, true, null);
        Login staff = login("secretaria@test.com", "STAFF");
        Login member = login("socio@test.com", "MEMBER");

        mvc.perform(get(URL).session(staff.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(at(id, "name")).value("Cadete"));
        mvc.perform(get(URL).session(member.session()))
                .andExpect(status().isOk());
    }

    // ---- Alta ------------------------------------------------------------

    @Test
    void create_isActive_andCreatesItsDefaultMembershipConcept() throws Exception {
        MvcResult result = create(body(" JUV ", " Juvenil ", " Para los de 18 a 21 ", 18, 21, incomeId, true))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.code").value("JUV"))
                .andExpect(jsonPath("$.name").value("Juvenil"))
                .andExpect(jsonPath("$.description").value("Para los de 18 a 21"))
                .andExpect(jsonPath("$.minAge").value(18))
                .andExpect(jsonPath("$.maxAge").value(21))
                .andExpect(jsonPath("$.chargesEnrollment").value(true))
                .andExpect(jsonPath("$.incomeAccount.id").value(incomeId))
                .andExpect(jsonPath("$.incomeAccount.numberCode").value("9.1"))
                .andExpect(jsonPath("$.incomeAccount.name").value("Cuotas sociales"))
                .andExpect(jsonPath("$.currentPrice").value((Object) null))
                .andExpect(jsonPath("$.membersCount").value(0))
                .andExpect(jsonPath("$.isActive").value(true))
                .andReturn();

        int id = idOf(result);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo(URL + "/" + id);
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT is_active FROM member_categories WHERE id = ?", Boolean.class, id))
                .isTrue();
        Map<String, Object> concept = jdbc.queryForMap("""
                SELECT charge_type::text AS charge_type, is_default, is_active, name, code, income_account_id
                FROM billable_concepts WHERE member_category_id = ?
                """, id);
        assertThat(concept)
                .containsEntry("charge_type", "MEMBERSHIP")
                .containsEntry("is_default", true)
                .containsEntry("is_active", true);
    }

    @Test
    void create_withOnlyTheName_hasNoCodeAgesNorAccount() throws Exception {
        create(body("  ", "Grupo familiar", "   ", null, null, null, false))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value((Object) null))
                .andExpect(jsonPath("$.description").value((Object) null))
                .andExpect(jsonPath("$.minAge").value((Object) null))
                .andExpect(jsonPath("$.maxAge").value((Object) null))
                .andExpect(jsonPath("$.incomeAccount").value((Object) null))
                .andExpect(jsonPath("$.chargesEnrollment").value(false));
        // Dos sin código no chocan.
        create(body(null, "Honorario", null, null, null, null, false))
                .andExpect(status().isCreated());
    }

    @Test
    void create_withOnlyMinOrOnlyMax_isAccepted() throws Exception {
        create(body(null, "Vitalicio", null, 65, null, null, false))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.minAge").value(65))
                .andExpect(jsonPath("$.maxAge").value((Object) null));
        create(body(null, "Menores", null, null, 12, null, false))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.maxAge").value(12));
    }

    @Test
    void create_withoutName_isAValidationError() throws Exception {
        expectValidationError(create(body("X", "   ", null, null, null, null, false)), "name");
        expectValidationError(create("{}"), "name");
    }

    @Test
    void create_withTooLongTextsOrAgesOutOfRange_isAValidationError() throws Exception {
        expectValidationError(create(body("C".repeat(21), "N".repeat(61), null, -1, 121, null, false)),
                "code", "name", "minAge", "maxAge");
    }

    @Test
    void create_withUnknownAccount_isAValidationError() throws Exception {
        expectValidationError(create(body(null, "Juvenil", null, null, null, 999999, false)), "incomeAccountId");
    }

    @Test
    void create_withMinAgeGreaterThanMax_isRejected() throws Exception {
        create(body(null, "Juvenil", null, 20, 14, null, false))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_AGE_RANGE"))
                .andExpect(jsonPath("$.details").doesNotExist());
        create(body(null, "Exacto", null, 14, 14, null, false))
                .andExpect(status().isCreated());
    }

    @Test
    void create_withRangeOverlappingAnotherCategory_isAccepted() throws Exception {
        insertCategory("CAD", "Cadete", 13, 17, true, null);

        create(body("JUV", "Juvenil", null, 14, 20, null, false))
                .andExpect(status().isCreated());
    }

    @Test
    void create_withRepeatedCodeOrName_isRejected_ignoringCase_activeOrInactive() throws Exception {
        insertCategory("CAD", "Cadete", 13, 17, true, null);
        insertCategory("ADH", "Adherente", null, null, false, null);

        expectDuplicate(create(body("cad", "Otra", null, null, null, null, false)), "code");
        expectDuplicate(create(body("OTR", "cadete", null, null, null, null, false)), "name");
        expectDuplicate(create(body("CAD", "Cadete", null, null, null, null, false)), "code", "name");
        expectDuplicate(create(body("ADH", "ADHERENTE", null, null, null, null, false)), "code", "name");
    }

    @Test
    void create_withAnAccountThatCannotBeUsed_isRejectedWithTheReason() throws Exception {
        expectInvalidAccount(create(body(null, "Juvenil", null, null, null, inactiveIncomeId, false)), "INACTIVE");
        expectInvalidAccount(create(body(null, "Juvenil", null, null, null, titleIncomeId, false)), "NOT_POSTABLE");
        expectInvalidAccount(create(body(null, "Juvenil", null, null, null, assetId, false)), "NOT_INCOME");
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM member_categories WHERE name = 'Juvenil'",
                Integer.class)).isZero();
    }

    // ---- Edición ---------------------------------------------------------

    @Test
    void update_changesEveryField() throws Exception {
        int id = insertCategory("CAD", "Cadete", 13, 17, true, incomeId);

        update(id, body("CDT", "Cadetes", "Nueva descripción", 12, 18, otherIncomeId, true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.code").value("CDT"))
                .andExpect(jsonPath("$.name").value("Cadetes"))
                .andExpect(jsonPath("$.description").value("Nueva descripción"))
                .andExpect(jsonPath("$.minAge").value(12))
                .andExpect(jsonPath("$.maxAge").value(18))
                .andExpect(jsonPath("$.chargesEnrollment").value(true))
                .andExpect(jsonPath("$.incomeAccount.id").value(otherIncomeId))
                .andExpect(jsonPath("$.isActive").value(true));

        update(id, body(null, "Cadetes", null, null, null, null, false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value((Object) null))
                .andExpect(jsonPath("$.minAge").value((Object) null))
                .andExpect(jsonPath("$.incomeAccount").value((Object) null))
                .andExpect(jsonPath("$.chargesEnrollment").value(false));
    }

    @Test
    void update_keepingItsOwnCodeAndName_isNotADuplicate() throws Exception {
        int id = insertCategory("CAD", "Cadete", 13, 17, true, null);

        update(id, body("cad", "CADETE", null, 13, 17, null, false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("CADETE"));
    }

    @Test
    void update_withAnotherCategorysCodeOrName_isRejected() throws Exception {
        insertCategory("CAD", "Cadete", 13, 17, true, null);
        int id = insertCategory("INF", "Infantil", 4, 12, true, null);

        expectDuplicate(update(id, body("CAD", "Infantil", null, 4, 12, null, false)), "code");
        expectDuplicate(update(id, body("INF", "Cadete", null, 4, 12, null, false)), "name");
    }

    @Test
    void update_withInvalidRangeOrMissingName_isRejected() throws Exception {
        int id = insertCategory("CAD", "Cadete", 13, 17, true, null);

        update(id, body("CAD", "Cadete", null, 18, 17, null, false))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_AGE_RANGE"));
        expectValidationError(update(id, body("CAD", "", null, 13, 17, null, false)), "name");
    }

    @Test
    void update_withAnAccountThatStoppedBeingUsable_isRejectedWithTheReason() throws Exception {
        int id = insertCategory("CAD", "Cadete", 13, 17, true, incomeId);
        changeAccount("is_active = false");

        expectInvalidAccount(update(id, body("CAD", "Cadetes", null, 13, 17, incomeId, false)), "INACTIVE");

        changeAccount("is_active = true, account_type = 'EXPENSE'");
        expectInvalidAccount(update(id, body("CAD", "Cadetes", null, 13, 17, incomeId, false)), "NOT_INCOME");

        changeAccount("account_type = 'INCOME', is_postable = false");
        expectInvalidAccount(update(id, body("CAD", "Cadetes", null, 13, 17, incomeId, false)), "NOT_POSTABLE");
    }

    /** Cambia la cuenta de ingreso por SQL, como si otra persona la hubiera editado mientras tanto. */
    private void changeAccount(String assignments) {
        entityManager.flush();
        jdbc.update("UPDATE accounts SET " + assignments + " WHERE id = ?", incomeId);
        // La cuenta ya leída quedó en el contexto de persistencia del test: se descarta para releerla.
        entityManager.clear();
    }

    @Test
    void update_ofACategoryInUse_keepsItsMembersAndTheIssuedCharges() throws Exception {
        int id = insertCategory("CAD", "Cadete", 13, 17, true, incomeId);
        int conceptId = insertMembershipConcept(id, true, null);
        int memberId = insertMember(id, true);
        insertMember(id, true);
        long chargeId = insertCharge(memberId, conceptId, "Cadete - Marzo 2026", incomeId);

        update(id, body("CDT", "Cadetes", null, 30, 40, otherIncomeId, true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membersCount").value(2));

        entityManager.flush();
        // Los socios siguen en la categoría aunque su edad ya no entre en el rango.
        assertThat(jdbc.queryForObject("SELECT member_category_id FROM members WHERE id = ?", Integer.class,
                memberId)).isEqualTo(id);
        Map<String, Object> charge = jdbc.queryForMap(
                "SELECT description, income_account_id FROM charges WHERE id = ?", chargeId);
        assertThat(charge)
                .containsEntry("description", "Cadete - Marzo 2026")
                .containsEntry("income_account_id", incomeId);
        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath(at(id, "name")).value("Cadetes"))
                .andExpect(jsonPath(at(id, "code")).value("CDT"));
    }

    @Test
    void update_ofAnUnknownCategory_isNotFound() throws Exception {
        update(999999, body(null, "Cadete", null, null, null, null, false))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER_CATEGORY_NOT_FOUND"));
    }

    // ---- Permisos --------------------------------------------------------

    @Test
    void onlyTheAdministrator_canCreateOrEdit() throws Exception {
        int id = insertCategory("CAD", "Cadete", 13, 17, true, null);
        for (String role : new String[] {"STAFF", "ACCOUNTANT", "MEMBER"}) {
            Login other = login(role.toLowerCase() + "@test.com", role);
            expectForbidden(mvc.perform(mutation(post(URL), other)
                    .content(body(null, "Juvenil", null, null, null, null, false))));
            expectForbidden(mvc.perform(mutation(put(URL + "/" + id), other)
                    .content(body(null, "Cadetes", null, null, null, null, false))));
        }
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT name FROM member_categories WHERE id = ?", String.class, id))
                .isEqualTo("Cadete");
    }

    @Test
    void withoutSession_everyEndpointIsUnauthenticated() throws Exception {
        Cookie xsrf = admin.xsrf();
        expectUnauthenticated(mvc.perform(get(URL)));
        expectUnauthenticated(mvc.perform(withXsrf(post(URL), xsrf).content("{}")));
        expectUnauthenticated(mvc.perform(withXsrf(put(URL + "/1"), xsrf).content("{}")));
    }

    // ---- Ayudas ----------------------------------------------------------

    /** Ruta JSON a un campo de la categoría con ese id dentro del listado. */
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
        return mvc.perform(mutation(post(URL), admin).content(json));
    }

    private ResultActions update(int id, String json) throws Exception {
        return mvc.perform(mutation(put(URL + "/" + id), admin).content(json));
    }

    private static String body(String code, String name, String description, Integer minAge, Integer maxAge,
                               Integer incomeAccountId, boolean chargesEnrollment) {
        return """
                {"code": %s, "name": %s, "description": %s, "minAge": %s, "maxAge": %s,
                 "incomeAccountId": %s, "chargesEnrollment": %s}
                """.formatted(text(code), text(name), text(description), minAge, maxAge, incomeAccountId,
                chargesEnrollment);
    }

    private static String text(String value) {
        return value == null ? "null" : "\"" + value + "\"";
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

    private void expectDuplicate(ResultActions result, String... fields) throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DUPLICATED_VALUE"))
                .andExpect(jsonPath("$.title").isString())
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder((Object[]) fields)));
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

    private int insertCategory(String code, String name, Integer minAge, Integer maxAge, boolean active,
                               Integer incomeAccountId) {
        return jdbc.queryForObject("""
                INSERT INTO member_categories (code, name, min_age, max_age, is_active, income_account_id)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """, Integer.class, code, name, minAge, maxAge, active, incomeAccountId);
    }

    private int insertMembershipConcept(int categoryId, boolean isDefault, String name) {
        return jdbc.queryForObject("""
                INSERT INTO billable_concepts (charge_type, member_category_id, is_default, name)
                VALUES ('MEMBERSHIP', ?, ?, ?) RETURNING id
                """, Integer.class, categoryId, isDefault, name);
    }

    private void insertPrice(int conceptId, String amount, LocalDate validFrom) {
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, ?, ?)",
                conceptId, new BigDecimal(amount), Date.valueOf(validFrom));
    }

    private int insertPerson() {
        return jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Socio', ?) RETURNING id",
                Integer.class, "Prueba " + (++people));
    }

    private int insertMember(int categoryId, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, ?, ?, ?::member_status, DATE '2024-01-10', ?) RETURNING id
                """, Integer.class, insertPerson(), "T-" + people, categoryId,
                active ? "ACTIVE" : "INACTIVE", active ? null : Date.valueOf("2025-06-30"));
    }

    private long insertCharge(int memberId, int conceptId, String description, int incomeAccountId) {
        Integer periodId = jdbc.queryForObject("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (2099, 3, DATE '2099-03-10') RETURNING id
                """, Integer.class);
        Integer personId = jdbc.queryForObject("SELECT person_id FROM members WHERE id = ?", Integer.class,
                memberId);
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id)
                VALUES (?, ?, ?, 'MEMBERSHIP', ?, ?, 8500.00, ?) RETURNING id
                """, Long.class, periodId, memberId, personId, conceptId, description, incomeAccountId);
    }
}
