package ar.org.centroblancoynegro.gestion.collections;

import jakarta.servlet.http.Cookie;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-103: listar y exportar los cobros de un grupo. Corre contra la base de
 * tests; cada test se deshace al terminar. El reloj está fijo en las 23:30 del
 * 31/07/2093 en Argentina, que en UTC ya es agosto.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CollectionIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final Instant NOW = Instant.parse("2093-08-01T02:30:00Z");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    Clock clock;

    private int accountId;
    private int cashId;
    private int methodId;
    private int categoryId;
    private int volleyId;
    private int swimmingId;
    private int volley;
    private int swimming;
    private int volleyFee;
    private int swimmingFee;
    private int villalba;
    private int costa;
    private int gomez;
    private int alvarez;
    private int nextNumber = 930000;
    private int nextReceipt = 1;
    private MockHttpSession staff;

    @BeforeEach
    void setUp() throws Exception {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneId.of("UTC"));
        when(clock.withZone(any())).thenAnswer(call -> Clock.fixed(NOW, call.getArgument(0)));
        accountId = insert("SELECT id FROM accounts WHERE is_postable ORDER BY id LIMIT 1");
        cashId = insert("""
                INSERT INTO financial_accounts (name, account_type, account_id) VALUES ('Caja US-103', 'CASH', ?)
                RETURNING id
                """, accountId);
        methodId = insert("INSERT INTO payment_methods (code, name) VALUES ('US103', 'Medio US-103') RETURNING id");
        categoryId = insert("INSERT INTO member_categories (name) VALUES ('Activo US-103') RETURNING id");
        volleyId = discipline("Vóley US-103");
        swimmingId = discipline("Natación US-103");
        volley = group(volleyId, "Sub-14 masculino");
        swimming = group(swimmingId, "Pre-competitivo");
        volleyFee = concept("ACTIVITY", null, null, volley, true);
        swimmingFee = concept("ACTIVITY", null, null, swimming, true);
        villalba = teacher("Mariano", "Villalba");
        costa = teacher("Hernán", "Costa");
        assign(volley, villalba, "HEAD");
        assign(swimming, villalba, "ASSISTANT");
        assign(swimming, costa, "HEAD");
        gomez = member("Thiago", "Gómez");
        alvarez = member("Ana", "Álvarez");
        staff = login("STAFF");
    }

    // ---- Formato -------------------------------------------------------------

    @Test
    void ofTeacher_listsEachGroupWithItsTotal() throws Exception {
        long charge = charge(gomez, volleyFee, 7, "11500.50");
        pay("2093-07-10", charge);
        long other = charge(alvarez, swimmingFee, 7, "8000");
        pay("2093-07-11", other);

        ofTeacher(villalba, null, null).andExpect(status().isOk()).andExpect(content().json("""
                {
                  "month": "2093-07", "totalAmount": 19500.50,
                  "teacherGroups": [
                    { "id": %1$d, "name": "Sub-14 masculino",
                      "discipline": { "id": %2$d, "name": "Vóley US-103" }, "role": "HEAD" },
                    { "id": %3$d, "name": "Pre-competitivo",
                      "discipline": { "id": %4$d, "name": "Natación US-103" }, "role": "ASSISTANT" }
                  ],
                  "groups": [
                    { "group": { "id": %1$d, "name": "Sub-14 masculino",
                                 "discipline": { "id": %2$d, "name": "Vóley US-103" } },
                      "role": "HEAD", "count": 1, "totalAmount": 11500.50,
                      "items": [ { "chargeId": %5$d, "paidOn": "2093-07-10", "amount": 11500.50,
                                   "period": { "year": 2093, "month": 7 },
                                   "member": { "id": %6$d, "firstName": "Thiago", "lastName": "Gómez" } } ] },
                    { "group": { "id": %3$d, "name": "Pre-competitivo",
                                 "discipline": { "id": %4$d, "name": "Natación US-103" } },
                      "role": "ASSISTANT", "count": 1, "totalAmount": 8000.00,
                      "items": [ { "chargeId": %7$d, "paidOn": "2093-07-11", "amount": 8000.00,
                                   "period": { "year": 2093, "month": 7 },
                                   "member": { "id": %8$d, "firstName": "Ana", "lastName": "Álvarez" } } ] }
                  ]
                }
                """.formatted(volley, volleyId, swimming, swimmingId, charge, gomez, other, alvarez),
                JsonCompareMode.STRICT));
    }

    @Test
    void ofGroup_listsChargesAndTodaysTeachers() throws Exception {
        long charge = charge(gomez, swimmingFee, 7, "8000");
        pay("2093-07-10", charge);

        ofGroup(swimming, "2093-07").andExpect(status().isOk()).andExpect(content().json("""
                {
                  "month": "2093-07",
                  "group": { "id": %d, "name": "Pre-competitivo",
                             "discipline": { "id": %d, "name": "Natación US-103" } },
                  "teachers": [
                    { "id": %d, "firstName": "Hernán", "lastName": "Costa", "role": "HEAD" },
                    { "id": %d, "firstName": "Mariano", "lastName": "Villalba", "role": "ASSISTANT" }
                  ],
                  "count": 1, "totalAmount": 8000.00,
                  "items": [ { "chargeId": %d, "paidOn": "2093-07-10", "amount": 8000.00,
                               "period": { "year": 2093, "month": 7 },
                               "member": { "id": %d, "firstName": "Thiago", "lastName": "Gómez" } } ]
                }
                """.formatted(swimming, swimmingId, costa, villalba, charge, gomez), JsonCompareMode.STRICT));
    }

    @Test
    void withoutCharges_isEmptyWithZeroTotal() throws Exception {
        ofTeacher(villalba, null, String.valueOf(volley))
                .andExpect(jsonPath("$.groups", hasSize(1)))
                .andExpect(jsonPath("$.groups[0].count").value(0))
                .andExpect(jsonPath("$.groups[0].totalAmount").value(0))
                .andExpect(jsonPath("$.groups[0].items", empty()));
        // A las 23:30 del 31 en Argentina, el mes en curso todavía es julio.
        ofGroup(volley, null)
                .andExpect(jsonPath("$.month").value("2093-07"))
                .andExpect(jsonPath("$.count").value(0))
                .andExpect(jsonPath("$.totalAmount").value(0))
                .andExpect(jsonPath("$.items", empty()));
    }

    // ---- Qué entra -------------------------------------------------------------

    /** Una cuota de marzo pagada en julio es de julio, con marzo como mes abonado. */
    @Test
    void chargeBelongsToTheMonthItWasPaid() throws Exception {
        pay("2093-07-10", charge(gomez, volleyFee, 3, "11500"));

        ofGroup(volley, "2093-03").andExpect(jsonPath("$.items", empty()));
        ofGroup(volley, "2093-07")
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].period.month").value(3));
    }

    @Test
    void monthEdges() throws Exception {
        pay("2093-06-30", charge(gomez, volleyFee, 5, "1"));
        pay("2093-07-01", charge(gomez, volleyFee, 6, "2"));
        pay("2093-07-31", charge(gomez, volleyFee, 7, "4"));
        pay("2093-08-01", charge(gomez, volleyFee, 8, "8"));

        ofGroup(volley, "2093-07").andExpect(jsonPath("$.items[*].amount", contains(2.0, 4.0)));
        ofGroup(volley, "2093-08").andExpect(jsonPath("$.items[*].amount", contains(8.0)));
    }

    @Test
    void mixedReceipt_onlyTheChargeOfTheGroup() throws Exception {
        int membership = concept("MEMBERSHIP", null, categoryId, null, true);
        long volleyCharge = charge(gomez, volleyFee, 7, "11500");
        pay("2093-07-10", charge(gomez, membership, 7, "9000"), volleyCharge, charge(gomez, swimmingFee, 7, "8000"));

        ofGroup(volley, "2093-07")
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].chargeId").value(volleyCharge))
                .andExpect(jsonPath("$.totalAmount").value(11500.0));
    }

    @Test
    void otherFeesOfTheGroup_areListed() throws Exception {
        pay("2093-07-10", charge(gomez, concept("ACTIVITY", "Media cuota", null, volley, false), 7, "5000"));
        pay("2093-07-11", charge(alvarez, concept("ACTIVITY", "Socio pleno", categoryId, volley, false), 7, "0"),
                charge(alvarez, volleyFee, 6, "100"));

        ofGroup(volley, "2093-07").andExpect(jsonPath("$.count").value(3));
    }

    /** Pendiente, anulado y con el pago anulado después de haberlo visto. */
    @Test
    void onlyActivePayments() throws Exception {
        charge(gomez, volleyFee, 5, "1");
        long cancelled = charge(gomez, volleyFee, 6, "2");
        jdbc.update("UPDATE charges SET status = 'CANCELLED', cancelled_on = DATE '2093-07-02' WHERE id = ?",
                cancelled);
        int payment = pay("2093-07-10", charge(gomez, volleyFee, 7, "4"));
        ofGroup(volley, "2093-07").andExpect(jsonPath("$.count").value(1));

        jdbc.update("UPDATE payments SET status = 'CANCELLED', cancelled_on = DATE '2093-07-20' WHERE id = ?",
                payment);
        ofGroup(volley, "2093-07").andExpect(jsonPath("$.count").value(0));
        ofTeacher(villalba, "2093-07", null).andExpect(jsonPath("$.totalAmount").value(0));
    }

    @Test
    void sortedByPaymentDateAndLastName() throws Exception {
        int zarate = member("Ana", "Zárate");
        pay("2093-07-10", charge(zarate, volleyFee, 7, "1"));
        pay("2093-07-10", charge(gomez, volleyFee, 7, "2"));
        pay("2093-07-10", charge(alvarez, volleyFee, 7, "3"));
        pay("2093-07-02", charge(zarate, volleyFee, 6, "4"));

        ofGroup(volley, "2093-07").andExpect(
                jsonPath("$.items[*].member.lastName", contains("Zárate", "Álvarez", "Gómez", "Zárate")));
    }

    // ---- Mes y grupos ----------------------------------------------------------

    @Test
    void chosenGroups_onlyThose_butAllAreOffered() throws Exception {
        pay("2093-07-10", charge(gomez, volleyFee, 7, "1"), charge(gomez, swimmingFee, 7, "2"));

        ofTeacher(villalba, "2093-07", String.valueOf(swimming))
                .andExpect(jsonPath("$.groups[*].group.id", contains(swimming)))
                .andExpect(jsonPath("$.teacherGroups[*].id", contains(volley, swimming)))
                .andExpect(jsonPath("$.totalAmount").value(2.0));
        ofTeacher(villalba, "2093-07", swimming + "," + volley)
                .andExpect(jsonPath("$.groups[*].group.id", contains(volley, swimming)));
    }

    /** El grupo que dejó de dar no se puede pedir desde el profesor, pero sí desde el grupo. */
    @Test
    void groupNoLongerTaught_onlyFromTheGroup() throws Exception {
        pay("2093-07-10", charge(gomez, volleyFee, 7, "1"));
        jdbc.update("DELETE FROM group_teachers WHERE discipline_group_id = ?", volley);

        invalid("/api/teachers/" + villalba + "/collections?groupIds=" + volley, "groupIds");
        ofGroup(volley, "2093-07")
                .andExpect(jsonPath("$.teachers", empty()))
                .andExpect(jsonPath("$.count").value(1));
    }

    @Test
    void teacherWithoutGroups_isEmpty_andHasNothingToExport() throws Exception {
        int ruiz = teacher("Vanina", "Ruiz");
        ofTeacher(ruiz, null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(0))
                .andExpect(jsonPath("$.teacherGroups", empty()))
                .andExpect(jsonPath("$.groups", empty()));
        invalid("/api/teachers/" + ruiz + "/collections/export", "groupIds");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2093-13", "2093-00", "2093-7", "07-2093", "2093-07-01", "julio", ""})
    void invalidMonth(String month) throws Exception {
        for (String suffix : List.of("", "/export")) {
            invalid("/api/teachers/" + villalba + "/collections" + suffix + "?month=" + month, "month");
            invalid("/api/discipline-groups/" + volley + "/collections" + suffix + "?month=" + month, "month");
        }
    }

    @Test
    void invalidGroups() throws Exception {
        String url = "/api/teachers/" + villalba + "/collections";
        invalid(url + "?groupIds=abc", "groupIds");
        invalid(url + "?groupIds=" + volley + ",," + swimming, "groupIds");
        invalid(url + "?groupIds=" + volley + "," + Integer.MAX_VALUE, "groupIds");
        invalid(url + "?month=x&groupIds=" + Integer.MAX_VALUE, "month", "groupIds");
    }

    @ParameterizedTest
    @CsvSource({"teachers, TEACHER_NOT_FOUND", "discipline-groups, GROUP_NOT_FOUND"})
    void unknown_isNotFound(String path, String code) throws Exception {
        for (String suffix : List.of("", "/export")) {
            mvc.perform(get("/api/" + path + "/2147483647/collections" + suffix).session(staff))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.code").value(code))
                    .andExpect(jsonPath("$.details").doesNotExist());
        }
    }

    // ---- Excel -------------------------------------------------------------------

    @Test
    void export_ofTeacher_hasASheetPerGroupWithOnlyThatTeacher() throws Exception {
        pay("2093-07-10", charge(gomez, volleyFee, 6, "11500.50"));
        pay("2093-07-12", charge(alvarez, volleyFee, 8, "100"));

        try (XSSFWorkbook workbook = excel("/api/teachers/" + villalba + "/collections/export?month=2093-07",
                "cobros-2093-07.xlsx")) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(2);
            XSSFSheet sheet = workbook.getSheet("Sub-14 masculino");
            assertThat(IntStream.range(0, sheet.getRow(0).getLastCellNum())
                    .mapToObj(i -> sheet.getRow(0).getCell(i).getStringCellValue()))
                    .containsExactly("Socio", "Fecha de pago", "Mes abonado", "Importe");
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Gómez, Thiago");
            Cell paidOn = sheet.getRow(1).getCell(1);
            assertThat(DateUtil.isCellDateFormatted(paidOn)).isTrue();
            assertThat(paidOn.getLocalDateTimeCellValue().toLocalDate()).isEqualTo(LocalDate.of(2093, 7, 10));
            assertThat(sheet.getRow(1).getCell(2).getStringCellValue()).isEqualTo("06/2093");
            assertThat(sheet.getRow(1).getCell(3).getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(sheet.getRow(1).getCell(3).getNumericCellValue()).isEqualTo(11500.50);
            assertThat(sheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("Álvarez, Ana");
            assertThat(sheet.getRow(3).getCell(0).getStringCellValue()).isEqualTo("Total");
            assertThat(sheet.getRow(3).getCell(3).getNumericCellValue()).isEqualTo(11600.50);
            assertThat(detail(sheet, 1)).isEqualTo("Sub-14 masculino (Vóley US-103)");
            assertThat(detail(sheet, 2)).isEqualTo("Villalba, Mariano (titular)");
            assertThat(detail(sheet, 3)).isEqualTo("Julio 2093");
            assertThat(sheet.getRow(4).getCell(6).getNumericCellValue()).isEqualTo(2);

            XSSFSheet empty = workbook.getSheet("Pre-competitivo");
            assertThat(empty.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Total");
            assertThat(empty.getRow(1).getCell(3).getNumericCellValue()).isZero();
            assertThat(detail(empty, 2)).isEqualTo("Villalba, Mariano (ayudante)");
        }
    }

    @Test
    void export_onlyChosenGroups() throws Exception {
        try (XSSFWorkbook workbook = excel("/api/teachers/" + villalba + "/collections/export?groupIds=" + swimming,
                "cobros-2093-07.xlsx")) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(1);
            assertThat(workbook.getSheetName(0)).isEqualTo("Pre-competitivo");
        }
    }

    @Test
    void export_ofGroup_namesItsTeachersOrNone() throws Exception {
        String url = "/api/discipline-groups/" + swimming + "/collections/export?month=2093-01";
        try (XSSFWorkbook workbook = excel(url, "cobros-2093-01.xlsx")) {
            assertThat(detail(workbook.getSheetAt(0), 2))
                    .isEqualTo("Costa, Hernán (titular) · Villalba, Mariano (ayudante)");
        }
        jdbc.update("DELETE FROM group_teachers WHERE discipline_group_id = ?", swimming);
        try (XSSFWorkbook workbook = excel(url, "cobros-2093-01.xlsx")) {
            assertThat(detail(workbook.getSheetAt(0), 2)).isEqualTo("Sin profesor asignado");
        }
    }

    /** Nombres repetidos entre disciplinas, largos o con signos que Excel no acepta. */
    @Test
    void export_sheetNames_areValidAndUnique() throws Exception {
        int ruiz = teacher("Vanina", "Ruiz");
        assign(group(volleyId, "Escuela 1/2"), ruiz, "HEAD");
        assign(group(swimmingId, "ESCUELA 1/2"), ruiz, "ASSISTANT");
        assign(group(swimmingId, "Un nombre de grupo que pasa los treinta y uno A"), ruiz, "ASSISTANT");
        assign(group(swimmingId, "Un nombre de grupo que pasa los treinta y uno B"), ruiz, "ASSISTANT");

        try (XSSFWorkbook workbook = excel("/api/teachers/" + ruiz + "/collections/export", "cobros-2093-07.xlsx")) {
            assertThat(IntStream.range(0, 4).mapToObj(workbook::getSheetName)).containsExactly(
                    "Escuela 1 2", "ESCUELA 1 2 (2)",
                    "Un nombre de grupo que pasa los", "Un nombre de grupo que pasa (2)");
        }
    }

    @Test
    void consulting_changesNothing() throws Exception {
        pay("2093-07-10", charge(gomez, volleyFee, 7, "1"));
        String charges = "SELECT c::text FROM charges c ORDER BY id";
        String payments = "SELECT p::text FROM payments p ORDER BY id";
        List<String> chargesBefore = jdbc.queryForList(charges, String.class);
        List<String> paymentsBefore = jdbc.queryForList(payments, String.class);

        ofTeacher(villalba, null, null).andExpect(status().isOk());
        excel("/api/discipline-groups/" + volley + "/collections/export", "cobros-2093-07.xlsx").close();

        assertThat(jdbc.queryForList(charges, String.class)).isEqualTo(chargesBefore);
        assertThat(jdbc.queryForList(payments, String.class)).isEqualTo(paymentsBefore);
    }

    // ---- Permisos ------------------------------------------------------------------

    private List<String> urls() {
        return List.of("/api/teachers/" + villalba + "/collections",
                "/api/teachers/" + villalba + "/collections/export",
                "/api/discipline-groups/" + volley + "/collections",
                "/api/discipline-groups/" + volley + "/collections/export");
    }

    @Test
    void admin_canSeeAndExport() throws Exception {
        MockHttpSession admin = login("ADMIN");
        for (String url : urls()) {
            mvc.perform(get(url).session(admin)).andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "ACCOUNTANT", "COLLECTOR"})
    void otherRoles_areForbidden(String role) throws Exception {
        MockHttpSession session = login(role);
        for (String url : urls()) {
            mvc.perform(get(url).session(session))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        for (String url : urls()) {
            mvc.perform(get(url))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }

    // ---- Ayudas --------------------------------------------------------------------

    private ResultActions ofTeacher(int id, String month, String groupIds) throws Exception {
        var request = get("/api/teachers/" + id + "/collections").session(staff);
        if (month != null) {
            request.param("month", month);
        }
        if (groupIds != null) {
            request.param("groupIds", groupIds);
        }
        return mvc.perform(request);
    }

    private ResultActions ofGroup(int id, String month) throws Exception {
        var request = get("/api/discipline-groups/" + id + "/collections").session(staff);
        return mvc.perform(month == null ? request : request.param("month", month));
    }

    private void invalid(String url, String... fields) throws Exception {
        mvc.perform(get(url).session(staff))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", contains(fields)));
    }

    private XSSFWorkbook excel(String url, String name) throws Exception {
        return new XSSFWorkbook(new ByteArrayInputStream(mvc.perform(get(url).session(staff))
                .andExpect(status().isOk())
                .andExpect(content().contentType(XLSX))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"" + name + "\""))
                .andReturn().getResponse().getContentAsByteArray()));
    }

    /** Lo que dice al costado de la tabla: el grupo, el profesor o el mes. */
    private static String detail(XSSFSheet sheet, int row) {
        return sheet.getRow(row).getCell(6).getStringCellValue();
    }

    private int insert(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int person(String firstName, String lastName) {
        return insert("INSERT INTO people (first_name, last_name) VALUES (?, ?) RETURNING id", firstName, lastName);
    }

    private int teacher(String firstName, String lastName) {
        return insert("INSERT INTO teachers (person_id) VALUES (?) RETURNING id", person(firstName, lastName));
    }

    private void assign(int groupId, int teacherId, String role) {
        jdbc.update("""
                INSERT INTO group_teachers (discipline_group_id, teacher_id, role) VALUES (?, ?, ?::teacher_role)
                """, groupId, teacherId, role);
    }

    private int member(String firstName, String lastName) {
        return insert("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on)
                VALUES (?, ?, ?, 'ACTIVE', DATE '2020-01-01') RETURNING id
                """, person(firstName, lastName), ++nextNumber, categoryId);
    }

    private int discipline(String name) {
        return insert("INSERT INTO disciplines (name, icon) VALUES (?, 'tabler:swimming') RETURNING id", name);
    }

    private int group(int disciplineId, String name) {
        return insert("INSERT INTO discipline_groups (discipline_id, name) VALUES (?, ?) RETURNING id",
                disciplineId, name);
    }

    private int concept(String type, String name, Integer categoryId, Integer groupId, boolean isDefault) {
        return insert("""
                INSERT INTO billable_concepts (name, charge_type, member_category_id, discipline_group_id, is_default)
                VALUES (?, ?::charge_type, ?, ?, ?) RETURNING id
                """, name, type, categoryId, groupId, isDefault);
    }

    private int period(int month) {
        jdbc.update("""
                INSERT INTO billing_periods (year, month, due_date) VALUES (2093, ?, make_date(2093, ?, 10))
                ON CONFLICT DO NOTHING
                """, month, month);
        return insert("SELECT id FROM billing_periods WHERE year = 2093 AND month = ?", month);
    }

    /** Pendiente; los de actividad, con una inscripción propia ya terminada. */
    private long charge(int memberId, int conceptId, int month, String amount) {
        Map<String, Object> concept = jdbc.queryForMap(
                "SELECT charge_type::text AS type, discipline_group_id FROM billable_concepts WHERE id = ?", conceptId);
        Integer enrollmentId = concept.get("type").equals("ACTIVITY") ? insert("""
                INSERT INTO enrollments (member_id, discipline_group_id, enrolled_on, ended_on)
                VALUES (?, ?, DATE '2093-01-01', DATE '2093-01-02') RETURNING id
                """, memberId, concept.get("discipline_group_id")) : null;
        return jdbc.queryForObject("""
                INSERT INTO charges (billing_period_id, member_id, billed_to_person_id, charge_type, enrollment_id,
                                     concept_id, description, amount, income_account_id)
                VALUES (?, ?, (SELECT person_id FROM members WHERE id = ?), ?::charge_type, ?, ?, 'Cargo US-103',
                        ?::numeric, ?)
                RETURNING id
                """, Long.class, period(month), memberId, memberId, concept.get("type"), enrollmentId, conceptId,
                amount, accountId);
    }

    /** Un solo recibo con todos los cargos. */
    private int pay(String paidOn, long... charges) {
        int payment = insert("""
                INSERT INTO payments (receipt_number, payment_method_id, financial_account_id, paid_on, total_amount)
                VALUES (?, ?, ?, ?, 1) RETURNING id
                """, "US103-" + nextReceipt++, methodId, cashId, Date.valueOf(paidOn));
        for (long charge : charges) {
            jdbc.update("UPDATE charges SET status = 'PAID', payment_id = ? WHERE id = ?", payment, charge);
        }
        return payment;
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us103." + role.toLowerCase() + "@test.com";
        int userId = insert("INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                person("Usuario", role), email, passwordEncoder.encode(PASSWORD));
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
