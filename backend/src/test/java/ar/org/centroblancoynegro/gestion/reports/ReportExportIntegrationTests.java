package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Cell;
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
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * US-110: exportar a PDF y Excel los reportes contables. El reloj está fijo en el
 * 31/03/2094 a las 23:30 de Argentina, cuando en UTC ya es abril: sin fechas, el
 * período es marzo de 2094. Cada test se deshace al terminar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(ReportExportIntegrationTests.FixedClock.class)
class ReportExportIntegrationTests {

    static final ZonedDateTime NOW = ZonedDateTime.of(2094, 3, 31, 23, 30, 0, 0, ClockConfig.CLUB_ZONE);

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW.toInstant(), ClockConfig.CLUB_ZONE);
        }
    }

    private static final String PASSWORD = "Prueba2026";
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String INCOME_EXPENSE = IncomeExpenseController.PATH + "/export";
    private static final String INCOME_DETAIL = IncomeDetailController.PATH + "/export";
    private static final String STATEMENT = AccountStatementController.PATH + "/export";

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
    private MockHttpSession accountant;

    @BeforeEach
    void setUp() throws Exception {
        fees = account("9.9.1", "Cuotas de señoras US-110", "INCOME");
        sports = account("9.9.10", "Fútbol US-110", "INCOME");
        wages = account("9.10.1", "Sueldos US-110", "EXPENSE");
        cash = financialAccount("Caja ñandú US-110");
        bank = financialAccount("Banco/Provincia: cta*cte US-110");
        method = insert("INSERT INTO payment_methods (code, name) VALUES ('US110', 'Medio US-110') RETURNING id");
        accountant = login("ACCOUNTANT");
    }

    // ---- Ingresos y egresos por cuenta ---------------------------------------------

    @Test
    void incomeExpense_excel_hasResourcesExpensesAndTheResult() throws Exception {
        income(sports, cash, "2094-03-02", "Fútbol", "200", null);
        income(fees, cash, "2094-03-01", "Cuotas", "1000.50", null);
        expense(cash, "2094-03-03", "Sueldos", "1500", null);

        try (XSSFWorkbook workbook = excel(INCOME_EXPENSE + "?format=xlsx")) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(1);
            XSSFSheet sheet = workbook.getSheetAt(0);
            assertThat(values(sheet)).containsExactly(
                    List.of("Cuenta", "Descripción", "Importe"),
                    List.of("", "Recursos", ""),
                    List.of("9.9.1", "Cuotas de señoras US-110", 1000.5),
                    List.of("9.9.10", "Fútbol US-110", 200.0),
                    List.of("", "Total recursos", 1200.5),
                    List.of("", "Gastos", ""),
                    List.of("9.10.1", "Sueldos US-110", 1500.0),
                    List.of("", "Total gastos", 1500.0),
                    List.of("", "Resultado", -299.5));
            assertThat(sheet.getRow(2).getCell(0).getCellType()).isEqualTo(CellType.STRING);
        }
    }

    @Test
    void incomeExpense_pdf_hasTheHeadingTheBlocksAndTheResult() throws Exception {
        jdbc.update("UPDATE club_settings SET club_name = 'Club Ñandú' WHERE id = 1");
        income(fees, cash, "2094-03-01", "Cuotas", "1000.50", null);
        expense(cash, "2094-03-03", "Sueldos", "1500", null);
        jdbc.update("UPDATE accounts SET is_active = FALSE WHERE id = ?", wages);

        try (PDDocument pdf = pdf(INCOME_EXPENSE + "?format=pdf")) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
            assertThat(pdf.getPage(0).getResources().getXObjectNames()).isNotEmpty();
            String text = all(pdf);
            assertThat(text).contains("CLUB ÑANDÚ", "Ingresos y egresos por cuenta",
                    "Generado el 31/03/2094 23:30 · ACCOUNTANT, Usuario",
                    "Período: 01/03/2094 – 31/03/2094", "Cuentas: todas",
                    "RECURSOS", "9.9.1 Cuotas de señoras US-110 $1.000,50", "Total recursos $1.000,50",
                    "GASTOS", "9.10.1 Sueldos US-110 (inactiva) $1.500", "Total gastos $1.500",
                    "Resultado del período -$499,50",
                    "ingresos-y-egresos_2094-03-01_2094-03-31.pdf", "Página 1 de 1");
            assertThat(text).doesNotContain("null");
        }
    }

    /** Con solo una cuenta de gastos elegida, la pantalla no muestra los recursos: el archivo tampoco. */
    @Test
    void incomeExpense_respectsTheChosenAccountsAndPeriod() throws Exception {
        income(fees, cash, "2094-02-10", "Cuotas", "100", null);
        expense(cash, "2094-02-11", "Sueldos", "40", null);
        expense(cash, "2094-03-11", "Sueldos de marzo", "999", null);

        String query = "?format=xlsx&from=2094-02-01&to=2094-02-28&accountIds=" + wages;
        try (XSSFWorkbook workbook = excel(INCOME_EXPENSE + query)) {
            assertThat(values(workbook.getSheetAt(0))).containsExactly(
                    List.of("Cuenta", "Descripción", "Importe"),
                    List.of("", "Gastos", ""),
                    List.of("9.10.1", "Sueldos US-110", 40.0),
                    List.of("", "Total gastos", 40.0),
                    List.of("", "Resultado", -40.0));
        }
        String text = pdfText(INCOME_EXPENSE + "?format=pdf&from=2094-02-01&to=2094-02-28&accountIds=" + wages);
        assertThat(text).contains("Período: 01/02/2094 – 28/02/2094", "Cuentas: 9.10.1 Sueldos US-110",
                "Resultado del período -$40");
        assertThat(text).doesNotContain("RECURSOS");
    }

    /** Elegida una cuenta de recursos sin movimientos, la pantalla muestra el bloque vacío. */
    @Test
    void incomeExpense_aChosenBlockWithoutAccounts_isStillThere() throws Exception {
        expense(cash, "2094-03-11", "Sueldos", "40", null);

        String text = pdfText(INCOME_EXPENSE + "?format=pdf&accountIds=" + fees + "," + wages);
        assertThat(text).contains("RECURSOS", "No hay recursos en este período.", "Total recursos $0",
                "Total gastos $40");
    }

    // ---- Ingresos detallados ---------------------------------------------------------

    /** 30 líneas: más que una página de la pantalla. */
    @Test
    void incomeDetail_excel_hasEveryLine_inTheReportOrder_withTheTotal() throws Exception {
        for (int i = 1; i <= 30; i++) {
            income(i % 2 == 0 ? fees : sports, i % 3 == 0 ? bank : cash, "2094-03-%02d".formatted(i),
                    "Ingreso " + i, "10", "%06d".formatted(4500 + i));
        }
        income(fees, cash, "2094-03-31", "Sin recibo", "5.25", null);

        try (XSSFWorkbook workbook = excel(INCOME_DETAIL + "?format=xlsx")) {
            XSSFSheet sheet = workbook.getSheetAt(0);
            assertThat(texts(sheet.getRow(0))).containsExactly("Fecha", "Concepto", "Cuenta", "Nombre de la cuenta",
                    "Cuenta financiera", "Recibo", "Importe");
            assertThat(sheet.getLastRowNum()).isEqualTo(32);

            Row first = sheet.getRow(1);
            assertThat(DateUtil.isCellDateFormatted(first.getCell(0))).isTrue();
            assertThat(first.getCell(0).getLocalDateTimeCellValue().toLocalDate()).isEqualTo(LocalDate.of(2094, 3, 1));
            assertThat(first.getCell(1).getStringCellValue()).isEqualTo("Ingreso 1");
            assertThat(first.getCell(2).getStringCellValue()).isEqualTo("9.9.10");
            assertThat(first.getCell(3).getStringCellValue()).isEqualTo("Fútbol US-110");
            assertThat(first.getCell(4).getStringCellValue()).isEqualTo("Caja ñandú US-110");
            assertThat(first.getCell(5).getCellType()).isEqualTo(CellType.STRING);
            assertThat(first.getCell(5).getStringCellValue()).isEqualTo("004501");
            assertThat(first.getCell(6).getNumericCellValue()).isEqualTo(10.0);

            List<String> concepts = new ArrayList<>();
            for (int i = 1; i <= 31; i++) {
                concepts.add(sheet.getRow(i).getCell(1).getStringCellValue());
            }
            assertThat(concepts.subList(0, 3)).containsExactly("Ingreso 1", "Ingreso 2", "Ingreso 3");
            assertThat(concepts.subList(29, 31)).containsExactly("Ingreso 30", "Sin recibo");

            Row withoutReceipt = sheet.getRow(31);
            assertThat(withoutReceipt.getCell(5).getCellType()).isEqualTo(CellType.BLANK);
            assertThat(values(sheet).get(32)).containsExactly("", "Total", "", "", "", "", 305.25);
        }
    }

    @Test
    void incomeDetail_pdf_hasEveryLine_withoutTheMember_andTheTotal() throws Exception {
        for (int i = 1; i <= 60; i++) {
            income(fees, cash, "2094-03-%02d".formatted(i % 28 + 1), "Línea " + i, "1", "%06d".formatted(i));
        }

        try (PDDocument pdf = pdf(INCOME_DETAIL + "?format=pdf&financialAccountIds=" + cash)) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            String first = text(pdf, 1);
            assertThat(first).contains("Ingresos detallados", "60 líneas", "Período: 01/03/2094 – 31/03/2094",
                    "Cuentas: todas", "Cuentas financieras: Caja ñandú US-110", "FECHA", "CONCEPTO", "RECIBO");
            int pages = pdf.getNumberOfPages();
            String last = text(pdf, pages);
            assertThat(last).contains("FECHA", "Total $60", "Página " + pages + " de " + pages,
                    "ingresos-detallados_2094-03-01_2094-03-31.pdf");
            String all = all(pdf);
            for (int i = 1; i <= 60; i++) {
                assertThat(all).contains("Línea " + i + " ");
            }
            assertThat(all).doesNotContain("Socio", "null");
        }
    }

    @Test
    void incomeDetail_respectsTheFilters() throws Exception {
        income(fees, cash, "2094-03-01", "En la caja", "1", "A1");
        income(fees, bank, "2094-03-01", "En el banco", "2", "A2");
        income(sports, bank, "2094-03-01", "Otra cuenta", "3", "A3");

        try (XSSFWorkbook workbook = excel(INCOME_DETAIL + "?format=xlsx&accountIds=" + fees
                + "&financialAccountIds=" + bank)) {
            List<List<Object>> rows = values(workbook.getSheetAt(0));
            assertThat(rows).hasSize(3);
            assertThat(rows.get(1).get(1)).isEqualTo("En el banco");
            assertThat(rows.get(2)).containsExactly("", "Total", "", "", "", "", 2.0);
        }
    }

    // ---- Resumen de cuentas ---------------------------------------------------------

    @Test
    void statement_excel_hasOneSheetPerAccount_inTheOrderAsked() throws Exception {
        statementData();
        int empty = financialAccount("Caja vacía US-110");
        opening(empty, "50", "2094-01-01");

        try (XSSFWorkbook workbook = excel(STATEMENT + "?format=xlsx&financialAccountIds="
                + cash + "," + bank + "," + empty)) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(3);
            assertThat(workbook.getSheetName(0)).isEqualTo("Caja ñandú US-110");
            // Sin "/", ":" ni "*", y de hasta 31 caracteres.
            assertThat(workbook.getSheetName(1)).isEqualTo("Banco Provincia cta cte US-110");
            assertThat(workbook.getSheetName(2)).isEqualTo("Caja vacía US-110");

            XSSFSheet sheet = workbook.getSheetAt(0);
            assertThat(values(sheet)).containsExactly(
                    List.of("Fecha", "Detalle", "Otra cuenta", "Comprobante", "Entrada", "Salida", "Saldo"),
                    List.of("", "Saldo al 28/02/2094", "", "", "", "", 100.0),
                    List.of(LocalDate.of(2094, 3, 5), "Cuota de señora", "", "004522", 1000.0, "", 1100.0),
                    List.of(LocalDate.of(2094, 3, 10), "Depósito", "Banco/Provincia: cta*cte US-110", "", "", 300.0,
                            800.0),
                    List.of(LocalDate.of(2094, 3, 20), "Luz eléctrica", "", "B 0001-00000123", "", 2000.0, -1200.0),
                    List.of("", "Totales", "", "", 1000.0, 2300.0, ""),
                    List.of("", "Saldo al 31/03/2094", "", "", "", "", -1200.0));
            assertThat(sheet.getRow(2).getCell(3).getCellType()).isEqualTo(CellType.STRING);
            assertThat(sheet.getRow(2).getCell(5).getCellType()).isEqualTo(CellType.BLANK);

            assertThat(values(workbook.getSheetAt(1))).containsExactly(
                    List.of("Fecha", "Detalle", "Otra cuenta", "Comprobante", "Entrada", "Salida", "Saldo"),
                    List.of("", "Saldo al 28/02/2094", "", "", "", "", 0.0),
                    List.of(LocalDate.of(2094, 3, 10), "Depósito", "Caja ñandú US-110", "", 300.0, "", 300.0),
                    List.of("", "Totales", "", "", 300.0, 0.0, ""),
                    List.of("", "Saldo al 31/03/2094", "", "", "", "", 300.0));

            assertThat(values(workbook.getSheetAt(2))).containsExactly(
                    List.of("Fecha", "Detalle", "Otra cuenta", "Comprobante", "Entrada", "Salida", "Saldo"),
                    List.of("", "Saldo al 28/02/2094", "", "", "", "", 50.0),
                    List.of("", "No hubo movimientos en el período.", "", "", "", "", ""),
                    List.of("", "Totales", "", "", 0.0, 0.0, ""),
                    List.of("", "Saldo al 31/03/2094", "", "", "", "", 50.0));
        }
    }

    @Test
    void statement_pdf_startsEachAccountOnANewPage() throws Exception {
        statementData();
        int empty = financialAccount("Caja vacía US-110");
        opening(empty, "50", "2094-01-01");
        jdbc.update("UPDATE financial_accounts SET is_active = FALSE WHERE id = ?", empty);

        try (PDDocument pdf = pdf(STATEMENT + "?format=pdf&financialAccountIds=" + cash + "," + empty)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            String first = text(pdf, 1);
            assertThat(first).contains("Resumen de cuentas", "Generado el 31/03/2094 23:30 · ACCOUNTANT, Usuario",
                    "Período: 01/03/2094 – 31/03/2094", "Cuentas: Caja ñandú US-110, Caja vacía US-110",
                    "Saldo al 28/02/2094 $100",
                    "05/03/2094 Cuota de señora 004522 $1.000 $1.100",
                    "10/03/2094 Depósito · a Banco/Provincia: cta*cte US-110 — $300 $800",
                    "20/03/2094 Luz eléctrica B 0001-00000123 $2.000 -$1.200",
                    "Saldo al 31/03/2094 -$1.200", "Entradas $1.000", "Salidas $2.300", "Página 1 de 2");
            assertThat(first).doesNotContain("Caja vacía US-110 (inactiva)");
            String second = text(pdf, 2);
            assertThat(second).contains("Caja vacía US-110 (inactiva)", "Saldo al 28/02/2094 $50",
                    "No hubo movimientos en el período.", "Saldo al 31/03/2094 $50", "Entradas $0", "Salidas $0",
                    "resumen-de-cuentas_2094-03-01_2094-03-31.pdf", "Página 2 de 2");
            assertThat(second).doesNotContain("Cuota de señora");
        }
    }

    /** Lo mismo en los dos formatos: cada saldo del Excel está en el PDF. */
    @Test
    void statement_bothFormats_haveTheSameBalances() throws Exception {
        statementData();
        String text = pdfText(STATEMENT + "?format=pdf&financialAccountIds=" + cash);
        try (XSSFWorkbook workbook = excel(STATEMENT + "?format=xlsx&financialAccountIds=" + cash)) {
            XSSFSheet sheet = workbook.getSheetAt(0);
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Cell balance = sheet.getRow(i).getCell(6);
                if (balance != null && balance.getCellType() == CellType.NUMERIC) {
                    assertThat(text).contains(money(balance.getNumericCellValue()));
                }
            }
        }
    }

    @Test
    void statement_aRepeatedAccount_isExportedOnce() throws Exception {
        statementData();

        try (XSSFWorkbook workbook = excel(STATEMENT + "?format=xlsx&financialAccountIds="
                + bank + "," + cash + "," + bank)) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(2);
            assertThat(workbook.getSheetName(0)).isEqualTo("Banco Provincia cta cte US-110");
        }
    }

    // ---- Respuesta -----------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            "pdf, application/pdf, ingresos-y-egresos, " + INCOME_EXPENSE,
            "xlsx, " + XLSX + ", ingresos-y-egresos, " + INCOME_EXPENSE,
            "pdf, application/pdf, ingresos-detallados, " + INCOME_DETAIL,
            "xlsx, " + XLSX + ", ingresos-detallados, " + INCOME_DETAIL,
            "pdf, application/pdf, resumen-de-cuentas, " + STATEMENT,
            "xlsx, " + XLSX + ", resumen-de-cuentas, " + STATEMENT
    })
    void export_isAnAttachmentNamedWithTheReportAndThePeriod(String format, String type, String name, String url)
            throws Exception {
        income(fees, cash, "2094-02-15", "Cuotas", "10", null);

        export(url + "?format=" + format + "&from=2094-02-01&to=2094-02-28&financialAccountIds=" + cash)
                .andExpect(status().isOk())
                .andExpect(content().contentType(type))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"" + name + "_2094-02-01_2094-02-28." + format + "\""));
    }

    @ParameterizedTest
    @CsvSource({
            "pdf, " + INCOME_EXPENSE,
            "xlsx, " + INCOME_EXPENSE,
            "pdf, " + INCOME_DETAIL,
            "xlsx, " + INCOME_DETAIL
    })
    void export_withoutLines_isNothingToExport(String format, String url) throws Exception {
        // Un gasto no es un ingreso: los ingresos detallados siguen vacíos.
        expense(cash, "2094-02-10", "Sueldos", "40", null);

        problem(export(url + "?format=" + format + (url.equals(INCOME_DETAIL) ? "&from=2094-02-01&to=2094-02-28"
                : "&from=2094-01-01&to=2094-01-31")), 409, "NOTHING_TO_EXPORT")
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            INCOME_EXPENSE + "?format=csv | format",
            INCOME_EXPENSE + "?format=PDF | format",
            INCOME_EXPENSE + " | format",
            INCOME_EXPENSE + "?format=pdf&from=2094-03-10&to=2094-03-01 | from,to",
            INCOME_EXPENSE + "?format=pdf&from=2094-02-30 | from",
            INCOME_EXPENSE + "?format=pdf&accountIds=1,,2 | accountIds",
            INCOME_DETAIL + "?format=doc&to=31/03/2094 | format,to",
            INCOME_DETAIL + "?format=xlsx&financialAccountIds=x | financialAccountIds",
            STATEMENT + "?format=pdf | financialAccountIds",
            STATEMENT + "?format=pdf&financialAccountIds= | financialAccountIds",
            STATEMENT + "?financialAccountIds=1&from=2094-03-02&to=2094-03-01 | format,from,to"
    })
    void export_invalidParameters_areValidationErrors(String url, String fields) throws Exception {
        problem(export(url), 400, "VALIDATION_ERROR")
                .andExpect(jsonPath("$.details.fields", contains(fields.split(","))));
    }

    @Test
    void statement_aMissingAccount_isNotFound() throws Exception {
        problem(export(STATEMENT + "?format=pdf&financialAccountIds=" + cash + ",2147483647"), 404,
                "FINANCIAL_ACCOUNT_NOT_FOUND");
    }

    // ---- Permisos y escritura ---------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "STAFF"})
    void otherAllowedRoles_canExport(String role) throws Exception {
        income(fees, cash, "2094-03-15", "Cuotas", "10", null);
        MockHttpSession session = login(role);

        for (String url : List.of(INCOME_EXPENSE, INCOME_DETAIL, STATEMENT)) {
            mvc.perform(get(URI.create(url + "?format=pdf&financialAccountIds=" + cash)).session(session))
                    .andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GATEKEEPER", "TEACHER", "MEMBER", "COLLECTOR"})
    void theOtherRoles_areForbidden(String role) throws Exception {
        MockHttpSession session = login(role);

        for (String url : List.of(INCOME_EXPENSE, INCOME_DETAIL, STATEMENT)) {
            problem(mvc.perform(get(URI.create(url + "?format=pdf&financialAccountIds=" + cash)).session(session)),
                    403, "FORBIDDEN");
        }
    }

    @Test
    void withoutSession_isUnauthenticated() throws Exception {
        for (String url : List.of(INCOME_EXPENSE, INCOME_DETAIL, STATEMENT)) {
            problem(mvc.perform(get(URI.create(url + "?format=pdf&financialAccountIds=" + cash))), 401,
                    "UNAUTHENTICATED");
        }
    }

    @Test
    void exporting_changesNothing() throws Exception {
        statementData();
        String before = snapshot();

        for (String url : List.of(INCOME_EXPENSE, INCOME_DETAIL, STATEMENT)) {
            for (String format : List.of("pdf", "xlsx")) {
                export(url + "?format=" + format + "&financialAccountIds=" + cash + "," + bank)
                        .andExpect(status().isOk());
            }
        }

        assertThat(snapshot()).isEqualTo(before);
    }

    // ---- Lectura de los archivos ------------------------------------------------------

    private ResultActions export(String url) throws Exception {
        return mvc.perform(get(URI.create(url)).session(accountant));
    }

    private byte[] download(String url) throws Exception {
        return export(url).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    }

    private XSSFWorkbook excel(String url) throws Exception {
        return new XSSFWorkbook(new ByteArrayInputStream(download(url)));
    }

    private PDDocument pdf(String url) throws Exception {
        return Loader.loadPDF(download(url));
    }

    private String pdfText(String url) throws Exception {
        try (PDDocument pdf = pdf(url)) {
            return all(pdf);
        }
    }

    /**
     * El texto, con los renglones y espacios juntados en un espacio: un dato largo
     * sigue en otro renglón de su celda.
     */
    private static String all(PDDocument pdf) throws IOException {
        return new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
    }

    private static String text(PDDocument pdf, int page) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        return stripper.getText(pdf).replaceAll("\\s+", " ");
    }

    /**
     * Cada fila, con tantos valores como encabezados: el texto, el número, la fecha o
     * {@code ""} si la celda está vacía.
     */
    private static List<List<Object>> values(XSSFSheet sheet) {
        int columns = sheet.getRow(0).getLastCellNum();
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            List<Object> values = new ArrayList<>();
            for (int c = 0; c < columns; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() == CellType.BLANK) {
                    values.add("");
                } else if (cell.getCellType() == CellType.STRING) {
                    values.add(cell.getStringCellValue());
                } else if (DateUtil.isCellDateFormatted(cell)) {
                    values.add(cell.getLocalDateTimeCellValue().toLocalDate());
                } else {
                    values.add(cell.getNumericCellValue());
                }
            }
            rows.add(values);
        }
        return rows;
    }

    private static List<String> texts(Row row) {
        List<String> texts = new ArrayList<>();
        row.forEach(cell -> texts.add(cell.getStringCellValue()));
        return texts;
    }

    /** Como en el PDF: {@code -$1.200}, {@code $1.200,50}. */
    private static String money(double value) {
        return ar.org.centroblancoynegro.gestion.export.ExportText.money(BigDecimal.valueOf(value));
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
                UNION ALL SELECT 'X' || id || status || amount FROM account_transfers
                UNION ALL SELECT 'F' || id || is_active || opening_balance FROM financial_accounts
                ORDER BY 1
                """, String.class).toString();
    }

    // ---- Datos de prueba --------------------------------------------------------------

    /**
     * La caja arranca con $100 el 01/01/2094; en marzo cobra $1.000, deposita $300 en el
     * banco y paga $2.000: termina en -$1.200.
     */
    private void statementData() {
        opening(cash, "100", "2094-01-01");
        income(fees, cash, "2094-03-05", "Cuota de señora", "1000", "004522");
        transfer(cash, bank, "2094-03-10", "Depósito", "300");
        expense(cash, "2094-03-20", "Luz eléctrica", "2000", "B 0001-00000123");
    }

    private MockHttpSession login(String role) throws Exception {
        String email = "us110." + role.toLowerCase() + "@test.com";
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

    private void opening(int financialAccountId, String amount, String date) {
        jdbc.update("UPDATE financial_accounts SET opening_balance = ?, opening_date = ? WHERE id = ?",
                new BigDecimal(amount), LocalDate.parse(date), financialAccountId);
    }

    private void income(int accountId, int financialAccountId, String date, String description, String amount,
                        String receiptNumber) {
        insert("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id, payment_method_id,
                                               transaction_date, description, total_amount, receipt_number)
                VALUES ('INCOME', ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, accountId, financialAccountId, method, LocalDate.parse(date), description,
                new BigDecimal(amount), receiptNumber);
    }

    private void expense(int financialAccountId, String date, String description, String amount,
                         String documentNumber) {
        insert("""
                INSERT INTO cash_transactions (direction, result_account_id, financial_account_id, payment_method_id,
                                               transaction_date, description, total_amount, document_number)
                VALUES ('EXPENSE', ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, wages, financialAccountId, method, LocalDate.parse(date), description,
                new BigDecimal(amount), documentNumber);
    }

    private void transfer(int fromId, int toId, String date, String description, String amount) {
        insert("""
                INSERT INTO account_transfers (from_financial_account_id, to_financial_account_id, transfer_date,
                                               amount, description)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, fromId, toId, LocalDate.parse(date), new BigDecimal(amount), description);
    }
}
