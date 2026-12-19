package ar.org.centroblancoynegro.gestion.members;

import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-11: exportar el listado de socios. Corre contra la base de tests; cada
 * test se deshace al terminar. El reloj está fijo en las 23:30 del 17/09/2026
 * en Argentina, que en UTC ya es el día siguiente.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberExportIntegrationTests {

    private static final String PASSWORD = "Prueba2026";
    private static final String URL = "/api/members/export";
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final Instant NOW = Instant.parse("2026-09-18T02:30:00Z");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    Clock clock;

    private int categoryId;
    private int nextNumber = 900001;
    private MockHttpSession session;

    @BeforeEach
    void setUp() throws Exception {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneId.of("UTC"));
        when(clock.withZone(any())).thenAnswer(call -> Clock.fixed(NOW, call.getArgument(0)));
        categoryId = insertCategory("Cat. exportación");
        session = login("STAFF");
    }

    // ---- Excel --------------------------------------------------------------------

    @Test
    void excel_hasHeadersAndRealTypes() throws Exception {
        insertMember("María Ñata", "Zzgüemes", "DNI", "07482309", "maria@correo.com", "0351 472-3310", null);

        try (XSSFWorkbook workbook = excel(inCategory("xlsx"))) {
            XSSFSheet sheet = workbook.getSheetAt(0);
            assertThat(texts(sheet.getRow(0))).containsExactly("N° de socio", "Apellido y nombre", "DNI",
                    "Categoría", "Estado", "Fecha de alta", "Correo", "Teléfono");
            Row row = sheet.getRow(1);
            assertThat(row.getCell(0).getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(row.getCell(0).getNumericCellValue()).isEqualTo(900001);
            assertThat(row.getCell(1).getStringCellValue()).isEqualTo("Zzgüemes, María Ñata");
            assertThat(row.getCell(2).getStringCellValue()).isEqualTo("07482309");
            assertThat(row.getCell(3).getStringCellValue()).isEqualTo("Cat. exportación");
            assertThat(row.getCell(4).getStringCellValue()).isEqualTo("Activo");
            assertThat(DateUtil.isCellDateFormatted(row.getCell(5))).isTrue();
            assertThat(row.getCell(5).getLocalDateTimeCellValue().toLocalDate())
                    .isEqualTo(LocalDate.of(2016, 4, 3));
            assertThat(row.getCell(6).getStringCellValue()).isEqualTo("maria@correo.com");
            assertThat(row.getCell(7).getStringCellValue()).isEqualTo("0351 472-3310");
            assertThat(sheet.getLastRowNum()).isEqualTo(1);
        }
    }

    @Test
    void excel_missingData_isABlankCell() throws Exception {
        insertMember("Ana", "Zzsosa", null, null, null, "", null);

        try (XSSFWorkbook workbook = excel(inCategory("xlsx"))) {
            Row row = workbook.getSheetAt(0).getRow(1);
            for (int column : new int[]{2, 6, 7}) {
                assertThat(row.getCell(column).getCellType()).isEqualTo(CellType.BLANK);
            }
        }
    }

    /** Un documento que no es DNI se aclara, igual que en pantalla. */
    @Test
    void otherDocumentTypes_areNamed() throws Exception {
        insertMember("Ana", "Zzsosa", "PASSPORT", "AB123", null, null, null);

        try (XSSFWorkbook workbook = excel(inCategory("xlsx"))) {
            assertThat(workbook.getSheetAt(0).getRow(1).getCell(2).getStringCellValue())
                    .isEqualTo("Pasaporte AB123");
        }
        assertThat(pdfText(inCategory("pdf"))).contains("Pasaporte AB123");
    }

    // ---- Filtros y orden ------------------------------------------------------------

    @Test
    void export_respectsFiltersAndOrder() throws Exception {
        insertMember("Ana", "Zzuno", "DNI", "90000001", null, null, LocalDate.of(2026, 1, 10));
        insertMember("Ana", "Zzdos", "DNI", "90000002", null, null, LocalDate.of(2026, 1, 10));
        insertMember("Ana", "Zzactiva", "DNI", "90000003", null, null, null);
        insertMember("Juan", "Zzotro", "DNI", "90000004", null, null, LocalDate.of(2026, 1, 10));

        MockHttpServletRequestBuilder request = inCategory("xlsx").param("search", "ana")
                .param("status", "INACTIVE").param("sort", "memberNumber").param("direction", "desc");
        assertThat(names(request)).containsExactly("Zzdos, Ana", "Zzuno, Ana");
    }

    @Test
    void export_byDefault_onlyActiveByName() throws Exception {
        insertMember("B", "Zzpérez", null, null, null, null, null);
        insertMember("A", "Zzalvarez", null, null, null, null, null);
        insertMember("C", "Zzbaja", null, null, null, null, LocalDate.of(2026, 1, 10));

        assertThat(names(inCategory("xlsx"))).containsExactly("Zzalvarez, A", "Zzpérez, B");
    }

    @Test
    void export_all_hasOneRowPerMemberOfTheClub() throws Exception {
        for (int i = 0; i < 130; i++) {
            insertMember("Socio", "Zz%03d".formatted(i), null, null, null, null,
                    i % 2 == 0 ? null : LocalDate.of(2026, 1, 10));
        }
        Integer total = jdbc.queryForObject("SELECT count(*) FROM members", Integer.class);

        assertThat(names(get(URL).param("format", "xlsx").param("status", "ALL"))).hasSize(total);
    }

    // ---- PDF ------------------------------------------------------------------------

    @Test
    void pdf_hasClubNameLogoDateFiltersAndPageNumbers() throws Exception {
        jdbc.update("UPDATE club_settings SET club_name = 'Club Ñandú' WHERE id = 1");
        for (int i = 0; i < 60; i++) {
            insertMember("Núñez", "Zz%02d".formatted(i), "DNI", "900000%02d".formatted(i), null, null, null);
        }

        try (PDDocument pdf = pdf(inCategory("pdf").param("search", "zz"))) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(3);
            String first = text(pdf, 1);
            assertThat(first).contains("Club Ñandú", "Generado el 17/09/2026, 23:30 · STAFF, Usuario", "60 socios",
                    "Búsqueda: «zz»", "Estado: Activo", "Categoría: Cat. exportación",
                    "Orden: Apellido y nombre (A → Z)", "Página 1 de 3", "socios-2026-09-17.pdf");
            assertThat(pdf.getPage(0).getResources().getXObjectNames()).isNotEmpty();
            for (int page = 1; page <= 3; page++) {
                assertThat(text(pdf, page)).contains("Club Ñandú", "APELLIDO Y NOMBRE",
                        "Página " + page + " de 3");
            }
            String all = new PDFTextStripper().getText(pdf);
            for (int i = 0; i < 60; i++) {
                assertThat(all).contains("Zz%02d, Núñez".formatted(i), "90.000.0%02d".formatted(i));
            }
        }
    }

    @Test
    void pdf_hasTheMemberData() throws Exception {
        insertMember("María", "Zzgüemes", "DNI", "17482309", "maria@correo.com", "351 472-3310",
                LocalDate.of(2026, 1, 10));
        insertMember("Ana", "Zzsosa", null, null, null, null, null);

        String text = pdfText(inCategory("pdf").param("status", "ALL"));
        assertThat(text).contains("Estado: Todos",
                "900001 Zzgüemes, María 17.482.309", "Inactivo 03/04/2016 maria@correo.com 351 472-3310");
        assertThat(text).doesNotContain("null", "—");
    }

    /** Textos largos o con caracteres que la tipografía no tiene no rompen el archivo. */
    @Test
    void pdf_survivesLongAndUnsupportedText() throws Exception {
        insertMember("Ana 😀\t日本", "Zz" + "x".repeat(58), "DNI", "1", "a".repeat(110) + "@b.com", null, null);
        insertMember("Jose\u0301", "Zzłódź", "DNI", "2", null, null, null);

        String text = pdfText(inCategory("pdf").param("search", "zz"));
        assertThat(text).contains("Zzłódź, José");
        mvc.perform(inCategory("pdf").param("search", "zz " + "z ".repeat(400)).session(session))
                .andExpect(status().isOk());
    }

    // ---- Respuesta ------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"pdf, application/pdf", "xlsx, " + XLSX})
    void export_isAnAttachmentNamedWithTodayInArgentina(String format, String type) throws Exception {
        insertMember("Ana", "Zzsosa", null, null, null, null, null);

        mvc.perform(inCategory(format).session(session))
                .andExpect(status().isOk())
                .andExpect(content().contentType(type))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"socios-2026-09-17." + format + "\""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"pdf", "xlsx"})
    void export_withoutResults_isConflict(String format) throws Exception {
        mvc.perform(inCategory(format).session(session))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("NOTHING_TO_EXPORT"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @ParameterizedTest
    @CsvSource({
            "format, csv",
            "format, PDF",
            "status, DELETED",
            "sort, lastName",
            "direction, up",
            "categoryId, abc",
            "categoryId, 2147483647"
    })
    void export_invalidParameter_isValidationError(String name, String value) throws Exception {
        MockHttpServletRequestBuilder request = get(URL).param(name, value);
        if (!name.equals("format")) {
            request.param("format", "pdf");
        }
        mvc.perform(request.session(session))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details.fields", contains(name)));
    }

    @Test
    void export_withoutFormat_andBadStatus_reportsBoth() throws Exception {
        mvc.perform(get(URL).param("status", "X").session(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.fields", contains("format", "status")));
    }

    @Test
    void export_admin_canExport() throws Exception {
        insertMember("Ana", "Zzsosa", null, null, null, null, null);

        mvc.perform(inCategory("pdf").session(login("ADMIN"))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "ACCOUNTANT", "COLLECTOR"})
    void export_otherRoles_areForbidden(String role) throws Exception {
        mvc.perform(get(URL).param("format", "pdf").session(login(role)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void export_withoutSession_isUnauthenticated() throws Exception {
        mvc.perform(get(URL).param("format", "pdf"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ---- Lectura de los archivos ------------------------------------------------------

    private byte[] download(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
    }

    private XSSFWorkbook excel(MockHttpServletRequestBuilder request) throws Exception {
        return new XSSFWorkbook(new ByteArrayInputStream(download(request)));
    }

    private List<String> names(MockHttpServletRequestBuilder request) throws Exception {
        try (XSSFWorkbook workbook = excel(request)) {
            List<String> names = new ArrayList<>();
            XSSFSheet sheet = workbook.getSheetAt(0);
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                names.add(sheet.getRow(i).getCell(1).getStringCellValue());
            }
            return names;
        }
    }

    private static List<String> texts(Row row) {
        List<String> texts = new ArrayList<>();
        row.forEach(cell -> texts.add(cell.getStringCellValue()));
        return texts;
    }

    private PDDocument pdf(MockHttpServletRequestBuilder request) throws Exception {
        return Loader.loadPDF(download(request));
    }

    private String pdfText(MockHttpServletRequestBuilder request) throws Exception {
        try (PDDocument pdf = pdf(request)) {
            return new PDFTextStripper().getText(pdf);
        }
    }

    private static String text(PDDocument pdf, int page) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        return stripper.getText(pdf);
    }

    // ---- Datos de prueba --------------------------------------------------------------

    private MockHttpServletRequestBuilder inCategory(String format) {
        return get(URL).param("format", format).param("categoryId", String.valueOf(categoryId));
    }

    private int insertCategory(String name) {
        return jdbc.queryForObject("INSERT INTO member_categories (name) VALUES (?) RETURNING id",
                Integer.class, name);
    }

    private void insertMember(String firstName, String lastName, String documentType, String document,
                              String email, String phone, LocalDate leftOn) {
        Integer personId = jdbc.queryForObject("""
                INSERT INTO people (first_name, last_name, document_type, document_number, email, phone)
                VALUES (?, ?, ?::document_type, ?, ?, ?) RETURNING id
                """, Integer.class, firstName, lastName, documentType, document, email, phone);
        jdbc.update("""
                INSERT INTO members (person_id, member_number, member_category_id, status, joined_on, left_on)
                VALUES (?, ?, ?, ?::member_status, DATE '2016-04-03', ?)
                """, personId, nextNumber++, categoryId, leftOn == null ? "ACTIVE" : "INACTIVE", leftOn);
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "exportar." + role.toLowerCase() + "@test.com";
        Integer personId = jdbc.queryForObject(
                "INSERT INTO people (first_name, last_name) VALUES ('Usuario', ?) RETURNING id", Integer.class, role);
        Integer userId = jdbc.queryForObject(
                "INSERT INTO users (person_id, email, password_hash) VALUES (?, ?, ?) RETURNING id",
                Integer.class, personId, email, passwordEncoder.encode(PASSWORD));
        jdbc.update("INSERT INTO user_roles (user_id, role) VALUES (?, ?::user_role)", userId, role);

        Cookie xsrf = mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .cookie(xsrf)
                        .header("X-XSRF-TOKEN", xsrf.getValue())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", email)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
