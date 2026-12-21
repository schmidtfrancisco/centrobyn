package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.export.ExportText;
import ar.org.centroblancoynegro.gestion.export.ExportedFile;
import ar.org.centroblancoynegro.gestion.export.ReportPdf;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.AppliedFilter;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.Column;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.RowStyle;
import ar.org.centroblancoynegro.gestion.export.ReportWorkbook;
import ar.org.centroblancoynegro.gestion.reports.IncomeDetailDtos.IncomeLine;
import ar.org.centroblancoynegro.gestion.reports.IncomeDetailRepository.Filter;
import ar.org.centroblancoynegro.gestion.reports.ReportExportSupport.Request;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Exporta a PDF o Excel los ingresos detallados (US-110 sobre US-108): todas las
 * líneas que cumplen lo elegido, no solo las de una página, en el mismo orden y sin
 * el socio, y al final el total. No escribe nada.
 */
@Service
public class IncomeDetailExportService {

    static final String FILE = "ingresos-detallados";
    private static final String TITLE = "Ingresos detallados";

    private final IncomeDetailRepository lines;
    private final ReportExportSupport support;

    public IncomeDetailExportService(IncomeDetailRepository lines, ReportExportSupport support) {
        this.lines = lines;
        this.support = support;
    }

    /** Sin transacción a propósito: las líneas salen de una sola consulta, y el total se suma de ellas. */
    public ExportedFile export(String format, String from, String to, List<Integer> accountIds,
                               List<Integer> financialAccountIds, AuthenticatedUser user) {
        Set<Integer> accounts = distinct(accountIds);
        Set<Integer> financialAccounts = distinct(financialAccountIds);
        List<String> fields = new ArrayList<>();
        // Un valor vacío entre comas ("1,,2") llega como null.
        if (accounts.contains(null)) {
            fields.add("accountIds");
        }
        if (financialAccounts.contains(null)) {
            fields.add("financialAccountIds");
        }
        Request request = support.request(format, from, to, fields);

        List<IncomeLine> items = lines.findAll(new Filter(request.period().from(), request.period().to(),
                accounts, financialAccounts));
        if (items.isEmpty()) {
            throw ReportExportSupport.nothingToExport();
        }
        BigDecimal total = items.stream().map(IncomeLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);

        String name = ReportExportSupport.fileName(FILE, request);
        byte[] content = switch (request.format()) {
            case XLSX -> excel(items, total);
            case PDF -> pdf(support.heading(name, TITLE, user,
                    ExportText.count(items.size()) + (items.size() == 1 ? " línea" : " líneas"), List.of(
                            ReportExportSupport.period(request.period()),
                            new AppliedFilter("Cuentas", ReportExportSupport.chosen(
                                    ReportExportSupport.accountLabels(support.planAccounts(accounts)))),
                            new AppliedFilter("Cuentas financieras", ReportExportSupport.chosen(
                                    support.financialAccountNames(financialAccounts))))),
                    items, total);
        };
        return new ExportedFile(name, request.format().contentType(), content);
    }

    private static Set<Integer> distinct(List<Integer> ids) {
        return ids == null ? new LinkedHashSet<>() : new LinkedHashSet<>(ids);
    }

    private static byte[] excel(List<IncomeLine> items, BigDecimal total) {
        try (ReportWorkbook workbook = new ReportWorkbook()) {
            ReportWorkbook.Sheet sheet = workbook.sheet("Ingresos detallados",
                    List.of("Fecha", "Concepto", "Cuenta", "Nombre de la cuenta", "Cuenta financiera", "Recibo",
                            "Importe"),
                    new int[]{12, 40, 16, 34, 28, 14, 14});
            for (IncomeLine line : items) {
                sheet.row().date(0, line.date()).text(1, line.concept()).code(2, line.account().numberCode())
                        .text(3, line.account().name()).text(4, line.financialAccount().name())
                        .code(5, line.receiptNumber()).number(6, line.amount());
            }
            sheet.row().text(1, "Total").number(6, total);
            sheet.finish();
            return workbook.toBytes();
        }
    }

    private static byte[] pdf(ReportPdf.Heading heading, List<IncomeLine> items, BigDecimal total) {
        List<Column> columns = List.of(Column.fixed("Fecha", 76, true), Column.flexible("Concepto", 1),
                Column.flexible("Cuenta", 1.35f), Column.fixed("Cuenta financiera", 190, false),
                Column.fixed("Recibo", 64, true), Column.fixed("Importe", 84, true));
        return ReportPdf.write(heading, true, pdf -> {
            pdf.table(null, false, columns);
            for (IncomeLine line : items) {
                pdf.row(RowStyle.PLAIN, List.of(ExportText.date(line.date()), line.concept(),
                        line.account().numberCode() + "  " + line.account().name(), line.financialAccount().name(),
                        line.receiptNumber() == null ? "" : line.receiptNumber(), ExportText.money(line.amount())));
            }
            pdf.labelRow(RowStyle.TOTAL, "Total", List.of(ExportText.money(total)));
        });
    }
}
