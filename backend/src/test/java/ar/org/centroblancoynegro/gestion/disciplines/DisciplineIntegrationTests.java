package ar.org.centroblancoynegro.gestion.disciplines;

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
import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-17: administrar el catálogo de disciplinas. Corre contra la base de
 * tests; cada test se deshace al terminar. Las cuentas del plan de prueba usan
 * números 9.x.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DisciplineIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/disciplines";
    private static final String ICON = "tabler:play-handball";
    private static final String COLOR = "#0F766E";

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

    @BeforeEach
    void setUp() throws Exception {
        admin = login("admin@test.com", "ADMIN");

        int rootId = insertAccount(null, "9", "Cuentas de prueba", "INCOME", false, true);
        incomeId = insertAccount(rootId, "9.1", "Ingresos por fútbol", "INCOME", true, true);
        otherIncomeId = insertAccount(rootId, "9.2", "Otras actividades", "INCOME", true, true);
        inactiveIncomeId = insertAccount(rootId, "9.3", "Ingreso inactivo", "INCOME", true, false);
        titleIncomeId = insertAccount(rootId, "9.4", "Ingreso título", "INCOME", false, true);
        assetId = insertAccount(rootId, "9.5", "Caja de prueba", "ASSET", true, true);
    }

    // ---- Listado ---------------------------------------------------------

    @Test
    void list_returnsEveryDisciplineWithItsData_includingInactiveOnes() throws Exception {
        int id = insertDiscipline("FUT", "Fútbol", "12000.50", incomeId, true);
        jdbc.update("UPDATE disciplines SET description = 'Infantiles' WHERE id = ?", id);
        int inactiveId = insertDiscipline(null, "Tenis", null, null, false);
        insertGroup(id, "Sub-14", incomeId, true);
        insertGroup(id, "Veteranos", incomeId, false);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(at(id, "code")).value("FUT"))
                .andExpect(jsonPath(at(id, "name")).value("Fútbol"))
                .andExpect(jsonPath(at(id, "description")).value("Infantiles"))
                .andExpect(jsonPath(at(id, "icon")).value(ICON))
                .andExpect(jsonPath(at(id, "colorHex")).value(COLOR))
                .andExpect(jsonPath(at(id, "isActive")).value(true))
                .andExpect(jsonPath(at(id, "suggestedFeeAmount")).value(12000.5))
                .andExpect(jsonPath(at(id, "incomeAccount.id")).value(incomeId))
                .andExpect(jsonPath(at(id, "incomeAccount.numberCode")).value("9.1"))
                .andExpect(jsonPath(at(id, "incomeAccount.name")).value("Ingresos por fútbol"))
                .andExpect(jsonPath(at(id, "groupsCount")).value(2))
                .andExpect(jsonPath(at(inactiveId, "code")).value((Object) null))
                .andExpect(jsonPath(at(inactiveId, "description")).value((Object) null))
                .andExpect(jsonPath(at(inactiveId, "isActive")).value(false))
                .andExpect(jsonPath(at(inactiveId, "suggestedFeeAmount")).value((Object) null))
                .andExpect(jsonPath(at(inactiveId, "incomeAccount")).value((Object) null))
                .andExpect(jsonPath(at(inactiveId, "groupsCount")).value(0));
    }

    @Test
    void list_isSortedByName_ignoringAccents() throws Exception {
        insertDiscipline(null, "Zumba", null, null, true);
        insertDiscipline(null, "Básquet", null, null, true);
        insertDiscipline(null, "Ajedrez", null, null, false);
        insertDiscipline(null, "Bochas", null, null, true);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath("$[*].name", contains("Ajedrez", "Básquet", "Bochas", "Zumba")));
    }

    @Test
    void list_canBeSeenByAnyUserWithASession() throws Exception {
        int id = insertDiscipline("FUT", "Fútbol", null, null, true);
        for (String role : new String[] {"STAFF", "MEMBER"}) {
            mvc.perform(get(URL).session(login(role.toLowerCase() + "@test.com", role).session()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(at(id, "name")).value("Fútbol"));
        }
    }

    // ---- Alta ------------------------------------------------------------

    @Test
    void create_isActive_andReturnsItsData() throws Exception {
        MvcResult result = create(body(" HAND ", " Handball ", " Mixto ", ICON, COLOR, "8500.50", incomeId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.code").value("HAND"))
                .andExpect(jsonPath("$.name").value("Handball"))
                .andExpect(jsonPath("$.description").value("Mixto"))
                .andExpect(jsonPath("$.icon").value(ICON))
                .andExpect(jsonPath("$.colorHex").value(COLOR))
                .andExpect(jsonPath("$.isActive").value(true))
                .andExpect(jsonPath("$.suggestedFeeAmount").value(8500.5))
                .andExpect(jsonPath("$.incomeAccount.id").value(incomeId))
                .andExpect(jsonPath("$.incomeAccount.numberCode").value("9.1"))
                .andExpect(jsonPath("$.groupsCount").value(0))
                .andReturn();

        int id = idOf(result);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo(URL + "/" + id);
        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath(at(id, "isActive")).value(true));
    }

    @Test
    void create_withOnlyTheRequiredData_leavesTheRestAsNull() throws Exception {
        MvcResult result = create(body("  ", "Handball", "   ", ICON, COLOR, null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value((Object) null))
                .andExpect(jsonPath("$.description").value((Object) null))
                .andExpect(jsonPath("$.suggestedFeeAmount").value((Object) null))
                .andExpect(jsonPath("$.incomeAccount").value((Object) null))
                .andReturn();
        assertThat(storedFee(idOf(result))).isNull();
        // Dos sin código no chocan.
        create(body(null, "Rugby", null, ICON, COLOR, null, null)).andExpect(status().isCreated());
    }

    @Test
    void create_withFeeZero_isNotTheSameAsWithoutFee() throws Exception {
        MvcResult result = create(body(null, "Ajedrez", null, ICON, COLOR, "0", null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.suggestedFeeAmount").value(0.0))
                .andReturn();
        assertThat(storedFee(idOf(result))).isEqualByComparingTo("0");
    }

    @Test
    void create_withoutNameIconOrColor_isAValidationError() throws Exception {
        expectValidationError(create("{}"), "name", "icon", "colorHex");
        expectValidationError(create(body(null, "   ", null, ICON, COLOR, null, null)), "name");
    }

    @Test
    void create_withInvalidData_isAValidationError() throws Exception {
        expectValidationError(create(body("C".repeat(21), "N".repeat(61), null, "lucide:pencil", "verde", "-0.01",
                999999)), "code", "name", "icon", "colorHex", "suggestedFeeAmount", "incomeAccountId");
        expectValidationError(create(body(null, "Rugby", null, ICON, "#FFF", null, null)), "colorHex");
        expectValidationError(create(body(null, "Rugby", null, ICON, COLOR, "10.005", null)), "suggestedFeeAmount");
        expectValidationError(create(body(null, "Rugby", null, ICON, COLOR, "10000000000", null)),
                "suggestedFeeAmount");
    }

    @Test
    void theClosedListOfIcons_has99_andEveryOneFitsInTheColumn() {
        assertThat(DisciplineIcons.KEYS).hasSize(99).allMatch(key -> key.length() <= 40);
    }

    @Test
    void create_withRepeatedCodeOrName_saysWhichOne_andWhoHasIt() throws Exception {
        int futbol = insertDiscipline("FUT", "Fútbol", null, null, true);
        int tenis = insertDiscipline("TEN", "Tenis", null, null, false);

        expectDuplicate(create(body("fut", "Otra", null, ICON, COLOR, null, null)), futbol, "Fútbol", "code");
        expectDuplicate(create(body("OTR", "tenis", null, ICON, COLOR, null, null)), tenis, "Tenis", "name");
        expectDuplicate(create(body("FUT", "FÚTBOL", null, ICON, COLOR, null, null)), futbol, "Fútbol",
                "code", "name");
        // Cada uno lo tiene una distinta: se informa la que tiene el código.
        expectDuplicate(create(body("TEN", "Fútbol", null, ICON, COLOR, null, null)), tenis, "Tenis",
                "code", "name");
    }

    @Test
    void create_withAnAccountThatCannotBeUsed_isRejectedWithTheReason() throws Exception {
        expectInvalidAccount(create(body(null, "Rugby", null, ICON, COLOR, null, inactiveIncomeId)), "INACTIVE");
        expectInvalidAccount(create(body(null, "Rugby", null, ICON, COLOR, null, titleIncomeId)), "NOT_POSTABLE");
        expectInvalidAccount(create(body(null, "Rugby", null, ICON, COLOR, null, assetId)), "NOT_INCOME");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM disciplines WHERE name = 'Rugby'", Integer.class))
                .isZero();
    }

    // ---- Edición ---------------------------------------------------------

    @Test
    void update_changesEveryField_andKeepsItsState() throws Exception {
        int id = insertDiscipline("FUT", "Fútbol", "12000", incomeId, false);

        update(id, body("FTB", "Fútbol 11", "Nueva", "lucide:goal", "#15803D", "13500", otherIncomeId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.code").value("FTB"))
                .andExpect(jsonPath("$.name").value("Fútbol 11"))
                .andExpect(jsonPath("$.description").value("Nueva"))
                .andExpect(jsonPath("$.icon").value("lucide:goal"))
                .andExpect(jsonPath("$.colorHex").value("#15803D"))
                .andExpect(jsonPath("$.suggestedFeeAmount").value(13500.0))
                .andExpect(jsonPath("$.incomeAccount.id").value(otherIncomeId))
                .andExpect(jsonPath("$.isActive").value(false));

        update(id, body(null, "Fútbol 11", null, ICON, COLOR, null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value((Object) null))
                .andExpect(jsonPath("$.suggestedFeeAmount").value((Object) null))
                .andExpect(jsonPath("$.incomeAccount").value((Object) null));
    }

    @Test
    void update_doesNotTouchItsGroups() throws Exception {
        int id = insertDiscipline("FUT", "Fútbol", "12000", incomeId, true);
        int groupId = insertGroup(id, "Sub-14", incomeId, true);
        insertGroup(id, "Veteranos", incomeId, false);
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM discipline_groups WHERE id = ?", groupId);

        update(id, body("FUT", "Fútbol 11", "Otra", ICON, COLOR, "99000", otherIncomeId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupsCount").value(2));

        assertThat(jdbc.queryForMap("SELECT * FROM discipline_groups WHERE id = ?", groupId)).isEqualTo(before);
    }

    @Test
    void update_keepingItsOwnCodeAndName_isNotADuplicate() throws Exception {
        int id = insertDiscipline("FUT", "Fútbol", null, null, true);

        update(id, body("fut", "FÚTBOL", null, ICON, COLOR, null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("FÚTBOL"));
    }

    @Test
    void update_withInvalidOrRepeatedData_isRejected() throws Exception {
        int futbol = insertDiscipline("FUT", "Fútbol", null, null, true);
        int id = insertDiscipline("TEN", "Tenis", null, null, true);

        expectDuplicate(update(id, body("FUT", "Tenis", null, ICON, COLOR, null, null)), futbol, "Fútbol", "code");
        expectDuplicate(update(id, body("TEN", "Fútbol", null, ICON, COLOR, null, null)), futbol, "Fútbol", "name");
        expectValidationError(update(id, body("TEN", "Tenis", null, ICON, COLOR, "-1", null)), "suggestedFeeAmount");
        expectValidationError(update(id, body("TEN", "", null, null, null, null, null)), "name", "icon", "colorHex");
    }

    @Test
    void update_withAnAccountThatStoppedBeingUsable_isRejectedWithTheReason() throws Exception {
        int id = insertDiscipline("FUT", "Fútbol", null, incomeId, true);
        String request = body("FUT", "Fútbol", null, ICON, COLOR, null, incomeId);

        changeAccount("is_active = false");
        expectInvalidAccount(update(id, request), "INACTIVE");
        changeAccount("is_active = true, is_postable = false");
        expectInvalidAccount(update(id, request), "NOT_POSTABLE");
        changeAccount("is_postable = true, account_type = 'EXPENSE'");
        expectInvalidAccount(update(id, request), "NOT_INCOME");
    }

    /** Cambia la cuenta de ingreso por SQL, como si otra persona la hubiera editado mientras tanto. */
    private void changeAccount(String assignments) {
        entityManager.flush();
        jdbc.update("UPDATE accounts SET " + assignments + " WHERE id = ?", incomeId);
        // La cuenta ya leída quedó en el contexto de persistencia del test: se descarta para releerla.
        entityManager.clear();
    }

    @Test
    void update_ofAnUnknownDiscipline_isNotFound() throws Exception {
        update(999999, body(null, "Rugby", null, ICON, COLOR, null, null))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("DISCIPLINE_NOT_FOUND"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    // ---- Permisos --------------------------------------------------------

    @Test
    void onlyTheAdministrator_canCreateOrEdit() throws Exception {
        int id = insertDiscipline("FUT", "Fútbol", null, null, true);
        String request = body(null, "Rugby", null, ICON, COLOR, null, null);
        for (String role : new String[] {"STAFF", "ACCOUNTANT", "MEMBER"}) {
            Login other = login(role.toLowerCase() + "@test.com", role);
            expectForbidden(mvc.perform(mutation(post(URL), other).content(request)));
            expectForbidden(mvc.perform(mutation(put(URL + "/" + id), other).content(request)));
        }
        assertThat(jdbc.queryForList("SELECT name FROM disciplines", String.class)).containsExactly("Fútbol");
    }

    @Test
    void withoutSession_everyEndpointIsUnauthenticated() throws Exception {
        Cookie xsrf = admin.xsrf();
        expectUnauthenticated(mvc.perform(get(URL)));
        expectUnauthenticated(mvc.perform(withXsrf(post(URL), xsrf).content("{}")));
        expectUnauthenticated(mvc.perform(withXsrf(put(URL + "/1"), xsrf).content("{}")));
    }

    // ---- Ayudas ----------------------------------------------------------

    /** Ruta JSON a un campo de la disciplina con ese id dentro del listado. */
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

    private static String body(String code, String name, String description, String icon, String colorHex,
                               String fee, Integer incomeAccountId) {
        return """
                {"code": %s, "name": %s, "description": %s, "icon": %s, "colorHex": %s,
                 "suggestedFeeAmount": %s, "incomeAccountId": %s}
                """.formatted(text(code), text(name), text(description), text(icon), text(colorHex), fee,
                incomeAccountId);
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

    private void expectDuplicate(ResultActions result, int ownerId, String ownerName, String... fields)
            throws Exception {
        result.andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DUPLICATE_VALUE"))
                .andExpect(jsonPath("$.details.fields", contains((Object[]) fields)))
                .andExpect(jsonPath("$.details.discipline.id").value(ownerId))
                .andExpect(jsonPath("$.details.discipline.name").value(ownerName));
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

    private int insertDiscipline(String code, String name, String fee, Integer incomeAccountId, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO disciplines (code, name, suggested_fee_amount, default_income_account_id, is_active,
                                         icon, color_hex)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Integer.class, code, name, fee == null ? null : new BigDecimal(fee), incomeAccountId, active,
                ICON, COLOR);
    }

    private int insertGroup(int disciplineId, String name, Integer incomeAccountId, boolean active) {
        return jdbc.queryForObject("""
                INSERT INTO discipline_groups (discipline_id, name, income_account_id, is_active)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Integer.class, disciplineId, name, incomeAccountId, active);
    }

    private BigDecimal storedFee(int id) {
        return jdbc.queryForObject("SELECT suggested_fee_amount FROM disciplines WHERE id = ?", BigDecimal.class, id);
    }
}
