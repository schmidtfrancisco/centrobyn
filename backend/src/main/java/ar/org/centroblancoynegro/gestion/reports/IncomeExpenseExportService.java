package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.export.ExportText;
import ar.org.centroblancoynegro.gestion.export.ExportedFile;
import ar.org.centroblancoynegro.gestion.export.ReportPdf;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.AppliedFilter;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.Column;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.RowStyle;
import ar.org.centroblancoynegro.gestion.export.ReportWorkbook;
import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseDtos.AccountAmount;
import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseDtos.IncomeExpenseReport;
import ar.org.centroblancoynegro.gestion.reports.ReportExportSupport.PlanAccount;
import ar.org.centroblancoynegro.gestion.reports.ReportExportSupport.Request;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Exporta a PDF o Excel los ingresos y egresos por cuenta (US-110 sobre US-107): lo
 * mismo que muestra la pantalla, con los recursos, los gastos y el resultado, sin
 * subtotales por rubro. No escribe nada.
 */
@Service
public class IncomeExpenseExportService {

    static final String FILE = "ingresos-y-egresos";
    private static final String TITLE = "Ingresos y egresos por cuenta";
    private static final List<String> HEADERS = List.of("Cuenta", "Descripción", "Importe");

    private final IncomeExpenseService reports;
    private final ReportExportSupport support;

    public IncomeExpenseExportService(IncomeExpenseService reports, ReportExportSupport support) {
        this.reports = reports;
        this.support = support;
    }

    /**
     * Un bloque de la pantalla.
     *
     * @param emptyNote lo que dice la pantalla cuando el bloque no tiene cuentas
     */
    private record Block(String title, String totalLabel, String emptyNote, List<AccountAmount> items,
                         BigDecimal total) {
    }

    /** Sin transacción a propósito: el reporte sale de una sola, y armar el archivo no retiene la conexión. */
    public ExportedFile export(String format, String from, String to, List<Integer> accountIds,
                               AuthenticatedUser user) {
        Set<Integer> accounts = accountIds == null ? new LinkedHashSet<>() : new LinkedHashSet<>(accountIds);
        List<String> fields = new ArrayList<>();
        // Un valor vacío entre comas ("1,,2") llega como null.
        if (accounts.contains(null)) {
            fields.add("accountIds");
        }
        Request request = support.request(format, from, to, fields);

        IncomeExpenseReport report = reports.report(from, to, List.copyOf(accounts));
        List<PlanAccount> chosen = support.planAccounts(accounts);
        List<Block> blocks = blocks(report, accounts, chosen);
        if (blocks.isEmpty()) {
            throw ReportExportSupport.nothingToExport();
        }

        String name = ReportExportSupport.fileName(FILE, request);
        byte[] content = switch (request.format()) {
            case XLSX -> excel(blocks, report);
            case PDF -> pdf(support.heading(name, TITLE, user, null, List.of(
                    ReportExportSupport.period(request.period()),
                    new AppliedFilter("Cuentas",
                            ReportExportSupport.chosen(ReportExportSupport.accountLabels(chosen))))), blocks, report);
        };
        return new ExportedFile(name, request.format().contentType(), content);
    }

    /**
     * Como en pantalla: sin ningún movimiento no hay bloques; con alguno, cada bloque
     * aparece si tiene cuentas o si entre las elegidas hay alguna de su tipo.
     */
    private static List<Block> blocks(IncomeExpenseReport report, Set<Integer> ids, List<PlanAccount> chosen) {
        List<Block> blocks = new ArrayList<>();
        if (report.income().isEmpty() && report.expenses().isEmpty()) {
            return blocks;
        }
        if (!report.income().isEmpty() || includes(ids, chosen, "INCOME")) {
            blocks.add(new Block("Recursos", "Total recursos", "No hay recursos en este período.",
                    report.income(), report.totalIncome()));
        }
        if (!report.expenses().isEmpty() || includes(ids, chosen, "EXPENSE")) {
            blocks.add(new Block("Gastos", "Total gastos", "No hay gastos en este período.",
                    report.expenses(), report.totalExpenses()));
        }
        return blocks;
    }

    private static boolean includes(Set<Integer> ids, List<PlanAccount> chosen, String type) {
        return ids.isEmpty() || chosen.stream().anyMatch(account -> type.equals(account.type()));
    }

    private static byte[] excel(List<Block> blocks, IncomeExpenseReport report) {
        try (ReportWorkbook workbook = new ReportWorkbook()) {
            ReportWorkbook.Sheet sheet = workbook.sheet("Ingresos y egresos", HEADERS, new int[]{16, 44, 16});
            for (Block block : blocks) {
                sheet.row().text(1, block.title());
                for (AccountAmount item : block.items()) {
                    sheet.row().code(0, item.account().numberCode()).text(1, item.account().name())
                            .number(2, item.amount());
                }
                sheet.row().text(1, block.totalLabel()).number(2, block.total());
            }
            sheet.row().text(1, "Resultado").number(2, report.result());
            sheet.finish();
            return workbook.toBytes();
        }
    }

    private static byte[] pdf(ReportPdf.Heading heading, List<Block> blocks, IncomeExpenseReport report) {
        List<Column> columns = List.of(Column.fixed(HEADERS.get(0), 110, false).inGray(),
                Column.flexible(HEADERS.get(1), 1), Column.fixed(HEADERS.get(2), 120, true));
        return ReportPdf.write(heading, false, pdf -> {
            for (Block block : blocks) {
                pdf.table(block.title(), false, columns);
                for (AccountAmount item : block.items()) {
                    String name = item.account().name() + (item.account().isActive() ? "" : " (inactiva)");
                    pdf.row(RowStyle.PLAIN, List.of(item.account().numberCode(), name,
                            ExportText.money(item.amount())));
                }
                if (block.items().isEmpty()) {
                    pdf.noteRow(block.emptyNote());
                }
                pdf.labelRow(RowStyle.TOTAL, block.totalLabel(), List.of(ExportText.money(block.total())));
            }
            pdf.result("Resultado del período", ExportText.money(report.result()));
        });
    }
}
