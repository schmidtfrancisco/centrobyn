package ar.org.centroblancoynegro.gestion.clubsettings;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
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
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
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
 * US-99: editar la configuración del club. Corre contra la base de tests; cada
 * test se deshace al terminar. Antes de cada test la configuración vuelve a los
 * valores de instalación (y se crea si falta), y se da por hecho que la base de tests no tiene
 * grupos, pagos ni ingresos con recibo propios.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ClubSettingsIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/club-settings";
    private static final String CONCEPTS_URL = "/api/billable-concepts";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JsonMapper jsonMapper;

    private record Login(MockHttpSession session, Cookie xsrf) {
    }

    private Login admin;
    private int sequence;

    @BeforeEach
    void setUp() throws Exception {
        // La fila la crea la migración al instalar; si la base de tests no la tiene, se crea acá (se deshace igual).
        jdbc.update("INSERT INTO club_settings (id, club_name) VALUES (1, 'Centro Blanco y Negro') "
                + "ON CONFLICT (id) DO NOTHING");
        jdbc.update("""
                UPDATE club_settings
                SET club_name = 'Centro Blanco y Negro', grace_period_days = 10, payment_due_day = 10,
                    morosity_prolonged = 60, special_price_default_category = NULL, enrollment_concept_id = NULL,
                    last_desk_receipt_number = 0, last_collector_receipt_number = 0, last_income_receipt_number = 0
                WHERE id = 1
                """);
        admin = login("admin@test.com", "ADMIN");
    }

    // ---- Ver -------------------------------------------------------------

    @Test
    void get_freshlyInstalled_showsDefaultsWithoutCategoryNorConcept() throws Exception {
        mvc.perform(get(URL).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clubName").value("Centro Blanco y Negro"))
                .andExpect(jsonPath("$.gracePeriodDays").value(10))
                .andExpect(jsonPath("$.paymentDueDay").value(10))
                .andExpect(jsonPath("$.morosityProlongedDays").value(60))
                .andExpect(jsonPath("$.fullMemberCategory").value((Object) null))
                .andExpect(jsonPath("$.enrollmentConcept").value((Object) null))
                .andExpect(jsonPath("$.hasGroups").value(false))
                .andExpect(jsonPath("$.receiptBooks.desk.nextNumber").value(1))
                .andExpect(jsonPath("$.receiptBooks.desk.locked").value(false))
                .andExpect(jsonPath("$.receiptBooks.collector.nextNumber").value(1))
                .andExpect(jsonPath("$.receiptBooks.collector.locked").value(false))
                .andExpect(jsonPath("$.receiptBooks.income.nextNumber").value(1))
                .andExpect(jsonPath("$.receiptBooks.income.locked").value(false));
    }

    @Test
    void get_showsCategoryAndConcept_withCurrentPriceAndAccount() throws Exception {
        int category = insertCategory("Zq Pleno", true);
        int concept = insertOtherConcept("Zq Inscripción", true, insertIncomeAccount(true, true));
        LocalDate today = LocalDate.now(ClockConfig.CLUB_ZONE);
        insertPrice(concept, "9000.00", today.minusYears(2));
        insertPrice(concept, "15000.50", today.minusDays(1));
        insertPrice(concept, "20000.00", today.plusYears(1));
        configure(category, concept);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullMemberCategory.id").value(category))
                .andExpect(jsonPath("$.fullMemberCategory.name").value("Zq Pleno"))
                .andExpect(jsonPath("$.fullMemberCategory.isActive").value(true))
                .andExpect(jsonPath("$.enrollmentConcept.id").value(concept))
                .andExpect(jsonPath("$.enrollmentConcept.name").value("Zq Inscripción"))
                .andExpect(jsonPath("$.enrollmentConcept.isActive").value(true))
                .andExpect(jsonPath("$.enrollmentConcept.hasIncomeAccount").value(true))
                .andExpect(jsonPath("$.enrollmentConcept.currentPrice").value(15000.50));
    }

    @Test
    void get_conceptWithoutPriceNorAccount_isReportedSo() throws Exception {
        int concept = insertOtherConcept("Zq Inscripción", true, null);
        insertPrice(concept, "20000.00", LocalDate.now(ClockConfig.CLUB_ZONE).plusDays(1));
        configure(null, concept);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrollmentConcept.hasIncomeAccount").value(false))
                .andExpect(jsonPath("$.enrollmentConcept.currentPrice").value((Object) null));
    }

    @Test
    void get_conceptWithInactiveAccount_hasNoUsableAccount() throws Exception {
        configure(null, insertOtherConcept("Zq Inscripción", true, insertIncomeAccount(false, true)));

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath("$.enrollmentConcept.hasIncomeAccount").value(false));
    }

    @Test
    void get_deactivatedCategoryAndConcept_areShownAsInactive() throws Exception {
        configure(insertCategory("Zq Pleno", false), insertOtherConcept("Zq Inscripción", false, null));

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath("$.fullMemberCategory.isActive").value(false))
                .andExpect(jsonPath("$.enrollmentConcept.isActive").value(false));
    }

    @Test
    void get_anInactiveGroupCountsAsGroup() throws Exception {
        insertGroup(false);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath("$.hasGroups").value(true));
    }

    @Test
    void get_nextNumberIsTheOneAfterTheLastIssued() throws Exception {
        jdbc.update("""
                UPDATE club_settings SET last_desk_receipt_number = 1520, last_collector_receipt_number = 340,
                       last_income_receipt_number = 7 WHERE id = 1
                """);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath("$.receiptBooks.desk.nextNumber").value(1521))
                .andExpect(jsonPath("$.receiptBooks.collector.nextNumber").value(341))
                .andExpect(jsonPath("$.receiptBooks.income.nextNumber").value(8));
    }

    @Test
    void get_deskPayment_evenCancelled_locksOnlyTheDeskBook() throws Exception {
        insertPayment("ZQ-1", true);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath("$.receiptBooks.desk.locked").value(true))
                .andExpect(jsonPath("$.receiptBooks.collector.locked").value(false))
                .andExpect(jsonPath("$.receiptBooks.income.locked").value(false));
    }

    @Test
    void get_collectorPayment_locksOnlyTheCollectorBook() throws Exception {
        insertCollectorPayment("ZQ-C1");

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath("$.receiptBooks.desk.locked").value(false))
                .andExpect(jsonPath("$.receiptBooks.collector.locked").value(true))
                .andExpect(jsonPath("$.receiptBooks.income.locked").value(false));
    }

    @Test
    void get_incomeWithReceipt_locksOnlyTheIncomeBook_expensesDoNot() throws Exception {
        insertCashTransaction("EXPENSE", null);

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath("$.receiptBooks.income.locked").value(false));

        insertCashTransaction("INCOME", "ZQ-I1");

        mvc.perform(get(URL).session(admin.session()))
                .andExpect(jsonPath("$.receiptBooks.desk.locked").value(false))
                .andExpect(jsonPath("$.receiptBooks.collector.locked").value(false))
                .andExpect(jsonPath("$.receiptBooks.income.locked").value(true));
    }

    // ---- Guardar ---------------------------------------------------------

    @Test
    void save_validValues_areStored_andReturned() throws Exception {
        int category = insertCategory("Zq Pleno", true);
        int concept = insertOtherConcept("Zq Inscripción", true, null);

        save(body("  Club Blanco y Negro  ", 15, 5, 90, category, concept, 1521, 1, 300))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clubName").value("Club Blanco y Negro"))
                .andExpect(jsonPath("$.gracePeriodDays").value(15))
                .andExpect(jsonPath("$.paymentDueDay").value(5))
                .andExpect(jsonPath("$.morosityProlongedDays").value(90))
                .andExpect(jsonPath("$.fullMemberCategory.id").value(category))
                .andExpect(jsonPath("$.enrollmentConcept.id").value(concept))
                .andExpect(jsonPath("$.receiptBooks.desk.nextNumber").value(1521))
                .andExpect(jsonPath("$.receiptBooks.collector.nextNumber").value(1))
                .andExpect(jsonPath("$.receiptBooks.income.nextNumber").value(300));

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM club_settings WHERE id = 1");
        assertThat(row.get("club_name")).isEqualTo("Club Blanco y Negro");
        assertThat(((Number) row.get("grace_period_days")).intValue()).isEqualTo(15);
        assertThat(((Number) row.get("payment_due_day")).intValue()).isEqualTo(5);
        assertThat(((Number) row.get("morosity_prolonged")).intValue()).isEqualTo(90);
        assertThat(row.get("special_price_default_category")).isEqualTo(category);
        assertThat(row.get("enrollment_concept_id")).isEqualTo(concept);
        // Se guarda el último emitido: el anterior al primero que se pidió.
        assertThat(row.get("last_desk_receipt_number")).isEqualTo(1520L);
        assertThat(row.get("last_collector_receipt_number")).isEqualTo(0L);
        assertThat(row.get("last_income_receipt_number")).isEqualTo(299L);
    }

    @Test
    void save_withoutFirstNumbers_leavesTheBooksAsTheyWere() throws Exception {
        jdbc.update("UPDATE club_settings SET last_desk_receipt_number = 1520 WHERE id = 1");

        save(body("Centro Blanco y Negro", 10, 10, 60, null, null, null, null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptBooks.desk.nextNumber").value(1521));
    }

    @Test
    void save_withoutReceiptBooks_leavesTheBooksAsTheyWere() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("clubName", "Centro Blanco y Negro");
        body.put("gracePeriodDays", 10);
        body.put("paymentDueDay", 10);
        body.put("morosityProlongedDays", 60);

        save(jsonMapper.writeValueAsString(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptBooks.desk.nextNumber").value(1));
    }

    @Test
    void save_blankClubName_isRejected() throws Exception {
        expectInvalid(save(body("   ", 10, 10, 60, null, null, null, null, null)), "clubName");
        expectInvalid(save(body(null, 10, 10, 60, null, null, null, null, null)), "clubName");
        expectInvalid(save(body("x".repeat(121), 10, 10, 60, null, null, null, null, null)), "clubName");
    }

    @Test
    void save_gracePeriodOutOfRange_isRejected() throws Exception {
        for (Integer grace : new Integer[]{-1, 91, null}) {
            expectInvalid(save(body("Club", grace, 10, 120, null, null, null, null, null)), "gracePeriodDays");
        }
        save(body("Club", 0, 10, 1, null, null, null, null, null)).andExpect(status().isOk());
        save(body("Club", 90, 10, 91, null, null, null, null, null)).andExpect(status().isOk());
    }

    @Test
    void save_dueDayOutOfRange_isRejected() throws Exception {
        for (Integer day : new Integer[]{0, 29, 31, null}) {
            expectInvalid(save(body("Club", 10, day, 60, null, null, null, null, null)), "paymentDueDay");
        }
        save(body("Club", 10, 1, 60, null, null, null, null, null)).andExpect(status().isOk());
        save(body("Club", 10, 28, 60, null, null, null, null, null)).andExpect(status().isOk());
    }

    @Test
    void save_morosityNotGreaterThanGrace_isRejected() throws Exception {
        expectInvalid(save(body("Club", 10, 10, 10, null, null, null, null, null)), "morosityProlongedDays");
        expectInvalid(save(body("Club", 10, 10, 8, null, null, null, null, null)), "morosityProlongedDays");
        expectInvalid(save(body("Club", 10, 10, null, null, null, null, null, null)), "morosityProlongedDays");
        save(body("Club", 10, 10, 11, null, null, null, null, null)).andExpect(status().isOk());
    }

    @Test
    void save_reportsEveryInvalidField() throws Exception {
        save(body("", 120, 31, 0, null, null, 0, null, -3))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder("clubName", "gracePeriodDays",
                        "paymentDueDay", "morosityProlongedDays", "receiptBooks.desk.firstNumber",
                        "receiptBooks.income.firstNumber")));
    }

    @Test
    void save_aNumberThatIsNotOne_isRejected() throws Exception {
        save("""
                {"clubName": "Club", "gracePeriodDays": "diez", "paymentDueDay": 10, "morosityProlongedDays": 60}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields[0]").value("gracePeriodDays"));
    }

    // ---- Categoría de socio pleno ------------------------------------------

    @Test
    void category_cannotBeEmptiedOnceConfigured() throws Exception {
        configure(insertCategory("Zq Pleno", true), null);

        expectInvalid(save(body("Club", 10, 10, 60, null, null, null, null, null)), "fullMemberCategoryId");
    }

    @Test
    void category_thatDoesNotExist_isRejected() throws Exception {
        expectInvalid(save(body("Club", 10, 10, 60, 999_999, null, null, null, null)), "fullMemberCategoryId");
    }

    @Test
    void category_canBeChangedForAnotherActiveOne() throws Exception {
        configure(insertCategory("Zq Pleno", true), null);
        int other = insertCategory("Zq Activo", true);

        save(body("Club", 10, 10, 60, other, null, null, null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullMemberCategory.id").value(other));
    }

    @Test
    void category_inactive_isRejected_onlyWhenItChanges() throws Exception {
        int inactive = insertCategory("Zq Inactiva", false);

        save(body("Club", 10, 10, 60, inactive, null, null, null, null))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("CATEGORY_INACTIVE"))
                .andExpect(jsonPath("$.details").doesNotExist());

        // Ya configurada y desactivada después: guardar otros cambios no la valida.
        configure(inactive, null);
        save(body("Club nuevo", 10, 10, 60, inactive, null, null, null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullMemberCategory.isActive").value(false));
    }

    @Test
    void category_isLockedOnceThereAreGroups_activeOrNot() throws Exception {
        int category = insertCategory("Zq Pleno", true);
        configure(category, null);
        insertGroup(false);
        int other = insertCategory("Zq Otra", true);

        save(body("Club", 10, 10, 60, other, null, null, null, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FULL_MEMBER_CATEGORY_LOCKED"));

        // Sin cambiarla, el resto se guarda igual.
        save(body("Club", 12, 10, 60, category, null, null, null, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasGroups").value(true));
        assertThat(jdbc.queryForObject("SELECT special_price_default_category FROM club_settings", Integer.class))
                .isEqualTo(category);
    }

    // ---- Concepto de inscripción -------------------------------------------

    @Test
    void concept_cannotBeEmptiedOnceConfigured() throws Exception {
        configure(null, insertOtherConcept("Zq Inscripción", true, null));

        expectInvalid(save(body("Club", 10, 10, 60, null, null, null, null, null)), "enrollmentConceptId");
    }

    @Test
    void concept_thatIsNotSporadic_isRejected() throws Exception {
        int category = insertCategory("Zq Pleno", true);
        int membership = jdbc.queryForObject("""
                INSERT INTO billable_concepts (charge_type, member_category_id, is_default)
                VALUES ('MEMBERSHIP', ?, true) RETURNING id
                """, Integer.class, category);

        save(body("Club", 10, 10, 60, null, membership, null, null, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ENROLLMENT_CONCEPT"))
                .andExpect(jsonPath("$.details.reason").value("NOT_OTHER"));
    }

    @Test
    void concept_inactive_isRejected_onlyWhenItChanges() throws Exception {
        int inactive = insertOtherConcept("Zq Inactivo", false, null);

        save(body("Club", 10, 10, 60, null, inactive, null, null, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ENROLLMENT_CONCEPT"))
                .andExpect(jsonPath("$.details.reason").value("INACTIVE"));

        configure(null, inactive);
        save(body("Club nuevo", 10, 10, 60, null, inactive, null, null, null))
                .andExpect(status().isOk());
    }

    @Test
    void concept_change_keepsTheConceptOfChargesAlreadyIssued() throws Exception {
        int account = insertIncomeAccount(true, true);
        int old = insertOtherConcept("Zq Inscripción", true, account);
        configure(null, old);
        long charge = insertCharge(old, account, insertPeriod(LocalDate.of(2099, 3, 10)));
        int newer = insertOtherConcept("Zq Inscripción 2027", true, account);

        save(body("Club", 10, 10, 60, null, newer, null, null, null)).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT concept_id FROM charges WHERE id = ?", Integer.class, charge))
                .isEqualTo(old);
    }

    @Test
    void dueDay_change_keepsTheDueDateOfExistingPeriods() throws Exception {
        int period = insertPeriod(LocalDate.of(2099, 3, 10));

        save(body("Club", 10, 20, 60, null, null, null, null, null)).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT due_date FROM billing_periods WHERE id = ?", LocalDate.class,
                period)).isEqualTo(LocalDate.of(2099, 3, 10));
    }

    // ---- Talonarios ------------------------------------------------------

    @Test
    void receiptBook_firstNumberBelowOne_isRejected() throws Exception {
        expectInvalid(save(body("Club", 10, 10, 60, null, null, null, 0, null)),
                "receiptBooks.collector.firstNumber");
    }

    @Test
    void receiptBook_withIssuedReceipts_cannotBeChanged_eachBookSeparately() throws Exception {
        insertPayment("ZQ-1", true);

        save(body("Club", 10, 10, 60, null, null, 500, null, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECEIPT_BOOK_LOCKED"))
                .andExpect(jsonPath("$.details.book").value("DESK"));
        assertThat(jdbc.queryForObject("SELECT last_desk_receipt_number FROM club_settings", Long.class))
                .isZero();

        // Los otros talonarios siguen editables, y mandar el próximo número tal cual no es un cambio.
        save(body("Club", 10, 10, 60, null, null, 1, 200, 300))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptBooks.desk.nextNumber").value(1))
                .andExpect(jsonPath("$.receiptBooks.desk.locked").value(true))
                .andExpect(jsonPath("$.receiptBooks.collector.nextNumber").value(200))
                .andExpect(jsonPath("$.receiptBooks.collector.locked").value(false))
                .andExpect(jsonPath("$.receiptBooks.income.nextNumber").value(300));
    }

    @Test
    void receiptBook_collectorAndIncome_lockedBooksNameThemselves() throws Exception {
        insertCollectorPayment("ZQ-C1");
        insertCashTransaction("INCOME", "ZQ-I1");

        save(body("Club", 10, 10, 60, null, null, null, 50, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.book").value("COLLECTOR"));
        save(body("Club", 10, 10, 60, null, null, null, null, 50))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.book").value("INCOME"));
    }

    // ---- Conceptos esporádicos -------------------------------------------

    @Test
    void concepts_listsOnlySporadicOnes_activeFirst_withCurrentPrice() throws Exception {
        int active = insertOtherConcept("Zq Carnet", true, null);
        insertPrice(active, "2500.00", LocalDate.now(ClockConfig.CLUB_ZONE).minusDays(3));
        int inactive = insertOtherConcept("Zq Antiguo", false, null);
        int category = insertCategory("Zq Pleno", true);
        jdbc.update("""
                INSERT INTO billable_concepts (charge_type, member_category_id, is_default)
                VALUES ('MEMBERSHIP', ?, true)
                """, category);
        Login staff = login("secretaria@test.com", "STAFF");

        MvcResult result = mvc.perform(get(CONCEPTS_URL).param("type", "OTHER").session(staff.session()))
                .andExpect(status().isOk())
                .andReturn();

        var items = jsonMapper.readTree(result.getResponse().getContentAsString());
        long others = jdbc.queryForObject("SELECT count(*) FROM billable_concepts WHERE charge_type = 'OTHER'",
                Long.class);
        assertThat(items.size()).isEqualTo((int) others);
        var carnet = findById(items, active);
        assertThat(carnet.get("code").asString()).isEqualTo("ZQ" + active);
        assertThat(carnet.get("name").asString()).isEqualTo("Zq Carnet");
        assertThat(carnet.get("isActive").asBoolean()).isTrue();
        assertThat(carnet.get("currentPrice").decimalValue()).isEqualByComparingTo("2500");
        var antiguo = findById(items, inactive);
        assertThat(antiguo.get("isActive").asBoolean()).isFalse();
        assertThat(antiguo.get("currentPrice").isNull()).isTrue();
        // Activos primero.
        boolean seenInactive = false;
        for (var item : items) {
            if (!item.get("isActive").asBoolean()) {
                seenInactive = true;
            } else {
                assertThat(seenInactive).isFalse();
            }
        }
    }

    @Test
    void concepts_withoutTypeOrAnotherType_isRejected() throws Exception {
        expectInvalid(mvc.perform(get(CONCEPTS_URL).session(admin.session())), "type");
        expectInvalid(mvc.perform(get(CONCEPTS_URL).param("type", "MEMBERSHIP").session(admin.session())), "type");
    }

    // ---- Permisos --------------------------------------------------------

    @Test
    void withoutSession_everyEndpointAnswersUnauthenticated() throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");

        expectUnauthenticated(mvc.perform(get(URL)));
        expectUnauthenticated(mvc.perform(withXsrf(put(URL), xsrf)
                .content(body("Club", 10, 10, 60, null, null, null, null, null))));
        expectUnauthenticated(mvc.perform(get(CONCEPTS_URL).param("type", "OTHER")));
    }

    @Test
    void onlyTheAdministrator_seesOrSavesTheSettings() throws Exception {
        for (String role : new String[]{"STAFF", "ACCOUNTANT", "GATEKEEPER", "COLLECTOR"}) {
            Login other = login(role.toLowerCase() + "@test.com", role);

            expectForbidden(mvc.perform(get(URL).session(other.session())));
            expectForbidden(mvc.perform(withXsrf(put(URL), other.xsrf()).session(other.session())
                    .content(body("Club", 10, 10, 60, null, null, null, null, null))));
            mvc.perform(get(CONCEPTS_URL).param("type", "OTHER").session(other.session()))
                    .andExpect(status().isOk());
        }
        assertThat(jdbc.queryForObject("SELECT club_name FROM club_settings", String.class))
                .isEqualTo("Centro Blanco y Negro");
    }

    // ---- Ayudas ----------------------------------------------------------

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
                .andReturn();
        Cookie xsrf = Arrays.stream(result.getResponse().getCookies())
                .filter(c -> c.getName().equals("XSRF-TOKEN") && !c.getValue().isEmpty())
                .reduce((first, second) -> second)
                .orElseThrow();
        return new Login((MockHttpSession) result.getRequest().getSession(false), xsrf);
    }

    private MockHttpServletRequestBuilder withXsrf(MockHttpServletRequestBuilder request, Cookie xsrf) {
        return request.cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue()).contentType(MediaType.APPLICATION_JSON);
    }

    private ResultActions save(String json) throws Exception {
        return mvc.perform(withXsrf(put(URL), admin.xsrf()).session(admin.session()).content(json));
    }

    private String body(String clubName, Integer grace, Integer dueDay, Integer morosity, Integer categoryId,
                        Integer conceptId, Integer deskFirst, Integer collectorFirst, Integer incomeFirst)
            throws Exception {
        Map<String, Object> books = new LinkedHashMap<>();
        books.put("desk", book(deskFirst));
        books.put("collector", book(collectorFirst));
        books.put("income", book(incomeFirst));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("clubName", clubName);
        body.put("gracePeriodDays", grace);
        body.put("paymentDueDay", dueDay);
        body.put("morosityProlongedDays", morosity);
        body.put("fullMemberCategoryId", categoryId);
        body.put("enrollmentConceptId", conceptId);
        body.put("receiptBooks", books);
        return jsonMapper.writeValueAsString(body);
    }

    private static Map<String, Object> book(Integer firstNumber) {
        Map<String, Object> book = new LinkedHashMap<>();
        book.put("firstNumber", firstNumber);
        return book;
    }

    private static tools.jackson.databind.JsonNode findById(tools.jackson.databind.JsonNode items, int id) {
        for (var item : items) {
            if (item.get("id").asInt() == id) {
                return item;
            }
        }
        throw new AssertionError("No está el concepto " + id);
    }

    private void expectInvalid(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", containsInAnyOrder(field)));
    }

    private void expectUnauthenticated(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private void expectForbidden(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private void configure(Integer categoryId, Integer conceptId) {
        jdbc.update("UPDATE club_settings SET special_price_default_category = ?, enrollment_concept_id = ? WHERE id = 1",
                categoryId, conceptId);
    }

    private int insertCategory(String name, boolean active) {
        return jdbc.queryForObject("INSERT INTO member_categories (name, is_active) VALUES (?, ?) RETURNING id",
                Integer.class, name, active);
    }

    private int insertIncomeAccount(boolean active, boolean postable) {
        sequence++;
        return jdbc.queryForObject("""
                INSERT INTO accounts (number_code, name, account_type, is_postable, is_active)
                VALUES (?, ?, 'INCOME'::account_type, ?, ?) RETURNING id
                """, Integer.class, "9.7." + sequence, "Ingreso de prueba " + sequence, postable, active);
    }

    /** Con código {@code ZQ<id>}, para que no choque con los del catálogo. */
    private int insertOtherConcept(String name, boolean active, Integer accountId) {
        sequence++;
        int id = jdbc.queryForObject("""
                INSERT INTO billable_concepts (code, name, charge_type, income_account_id, is_active)
                VALUES (?, ?, 'OTHER', ?, ?) RETURNING id
                """, Integer.class, "ZQTMP" + sequence, name, accountId, active);
        jdbc.update("UPDATE billable_concepts SET code = ? WHERE id = ?", "ZQ" + id, id);
        return id;
    }

    private void insertPrice(int conceptId, String amount, LocalDate validFrom) {
        jdbc.update("INSERT INTO concept_prices (concept_id, amount, valid_from) VALUES (?, ?, ?)",
                conceptId, new BigDecimal(amount), validFrom);
    }

    private void insertGroup(boolean active) {
        int discipline = jdbc.queryForObject("INSERT INTO disciplines (name, icon) VALUES ('Zq Vóley', 'lucide:trophy') RETURNING id",
                Integer.class);
        jdbc.update("INSERT INTO discipline_groups (discipline_id, name, is_active) VALUES (?, 'Zq Femenino', ?)",
                discipline, active);
    }

    private int insertPeriod(LocalDate dueDate) {
        return jdbc.queryForObject("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (?, ?, ?) RETURNING id
                """, Integer.class, dueDate.getYear(), dueDate.getMonthValue(), dueDate);
    }

    private int insertMember() {
        sequence++;
        int person = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Socio', ?) RETURNING id", Integer.class,
                "Zq" + sequence);
        int category = insertCategory("Zq Categoría " + sequence, true);
        return jdbc.queryForObject("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE'::member_status, DATE '2026-01-10') RETURNING id
                """, Integer.class, person, 900_000 + sequence, category);
    }

    private long insertCharge(int conceptId, int accountId, int periodId) {
        int member = insertMember();
        int person = jdbc.queryForObject("SELECT person_id FROM members WHERE id = ?", Integer.class, member);
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, concept_id,
                                     description, amount, income_account_id)
                VALUES (?, ?, ?, 'OTHER', ?, 'Inscripción', 15000, ?) RETURNING id
                """, Long.class, periodId, member, person, conceptId, accountId);
    }

    private int insertFinancialAccount() {
        sequence++;
        int asset = jdbc.queryForObject("""
                INSERT INTO accounts (number_code, name, account_type, is_postable, is_active)
                VALUES (?, 'Caja de prueba', 'ASSET'::account_type, true, true) RETURNING id
                """, Integer.class, "9.8." + sequence);
        return jdbc.queryForObject("""
                INSERT INTO financial_accounts (name, account_type, account_id)
                VALUES (?, 'CASH'::financial_account_type, ?) RETURNING id
                """, Integer.class, "Caja de prueba " + sequence, asset);
    }

    private int insertPaymentMethod() {
        sequence++;
        return jdbc.queryForObject("INSERT INTO payment_methods (name) VALUES (?) RETURNING id", Integer.class,
                "Medio de prueba " + sequence);
    }

    private long insertPayment(String receipt, boolean cancelled) {
        return jdbc.queryForObject("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount,
                                      status, cancelled_on)
                VALUES (?, ?, ?, DATE '2026-03-10', 1000, ?::record_status, ?) RETURNING id
                """, Long.class, receipt, insertPaymentMethod(), insertFinancialAccount(),
                cancelled ? "CANCELLED" : "ACTIVE", cancelled ? LocalDate.of(2026, 3, 11) : null);
    }

    private void insertCollectorPayment(String receipt) {
        long payment = insertPayment(receipt, false);
        int person = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Cobrador', 'Zq') RETURNING id", Integer.class);
        int collector = jdbc.queryForObject(
                "INSERT INTO collectors (person_id, financial_account_id) VALUES (?, ?) RETURNING id", Integer.class,
                person, insertFinancialAccount());
        jdbc.update("""
                INSERT INTO collection_assignments (collector_id, member_id, billing_period_id, result, visited_on,
                                                    payment_id)
                VALUES (?, ?, ?, 'COLLECTED'::visit_result, DATE '2026-03-10', ?)
                """, collector, insertMember(), insertPeriod(LocalDate.of(2099, 4, 10)), payment);
    }

    private void insertCashTransaction(String direction, String receipt) {
        jdbc.update("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id, payment_method_id,
                                               transaction_date, description, total_amount, receipt_number)
                VALUES (?::transaction_direction, ?, ?, ?, DATE '2026-03-10', 'Prueba', 1500, ?)
                """, direction, insertIncomeAccount(true, true), insertFinancialAccount(), insertPaymentMethod(),
                receipt);
    }
}
