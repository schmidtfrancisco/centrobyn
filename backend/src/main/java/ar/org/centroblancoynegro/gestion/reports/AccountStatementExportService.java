package ar.org.centroblancoynegro.gestion.reports;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.export.ExportText;
import ar.org.centroblancoynegro.gestion.export.ExportedFile;
import ar.org.centroblancoynegro.gestion.export.ReportPdf;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.AppliedFilter;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.Column;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.RowStyle;
import ar.org.centroblancoynegro.gestion.export.ReportWorkbook;
import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.AccountStatement;
import ar.org.centroblancoynegro.gestion.reports.AccountStatementDtos.StatementLine;
import ar.org.centroblancoynegro.gestion.reports.ReportExportSupport.Request;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Exporta a PDF o Excel el resumen de una o varias cuentas financieras (US-110 sobre
 * US-109): un resumen por cuenta, en el orden pedido, cada uno con su saldo inicial,
 * todas sus líneas con el saldo después de cada una, sus entradas y salidas y su
 * saldo final. En el PDF cada cuenta empieza en una página nueva; en el Excel va en
 * su propia hoja. No escribe nada.
 */
@Service
public class AccountStatementExportService {

    static final String FILE = "resumen-de-cuentas";
    private static final String TITLE = "Resumen de cuentas";
    static final String NO_MOVEMENTS = "No hubo movimientos en el período.";

    private final AccountStatementService statements;
    private final ReportExportSupport support;

    public AccountStatementExportService(AccountStatementService statements, ReportExportSupport support) {
        this.statements = statements;
        this.support = support;
    }

    /** @param financialAccountIds al menos una; las repetidas cuentan una vez, donde aparecen primero */
    public ExportedFile export(String format, String from, String to, List<Integer> financialAccountIds,
                               AuthenticatedUser user) {
        Set<Integer> ids = financialAccountIds == null ? new LinkedHashSet<>() : new LinkedHashSet<>(financialAccountIds);
        List<String> fields = new ArrayList<>();
        // Sin ninguna, o con un valor vacío entre comas ("1,,2"), que llega como null.
        if (ids.isEmpty() || ids.contains(null)) {
            fields.add("financialAccountIds");
        }
        Request request = support.request(format, from, to, fields);

        List<AccountStatement> accounts = statements.fullStatements(List.copyOf(ids), request.period().from(),
                request.period().to());

        String name = ReportExportSupport.fileName(FILE, request);
        byte[] content = switch (request.format()) {
            case XLSX -> excel(accounts);
            case PDF -> pdf(support.heading(name, TITLE, user, null, List.of(
                    ReportExportSupport.period(request.period()),
                    new AppliedFilter("Cuentas", String.join(", ",
                            accounts.stream().map(account -> account.financialAccount().name()).toList())))),
                    accounts);
        };
        return new ExportedFile(name, request.format().contentType(), content);
    }

    private static String openingLabel(AccountStatement account) {
        return "Saldo al " + ExportText.date(account.from().minusDays(1));
    }

    private static String closingLabel(AccountStatement account) {
        return "Saldo al " + ExportText.date(account.to());
    }

    private static byte[] excel(List<AccountStatement> accounts) {
        List<String> headers = List.of("Fecha", "Detalle", "Otra cuenta", "Comprobante", "Entrada", "Salida",
                "Saldo");
        int[] widths = {12, 40, 28, 18, 14, 14, 14};
        try (ReportWorkbook workbook = new ReportWorkbook()) {
            for (AccountStatement account : accounts) {
                ReportWorkbook.Sheet sheet = workbook.sheet(account.financialAccount().name(), headers, widths);
                sheet.row().text(1, openingLabel(account)).number(6, account.openingBalance());
                for (StatementLine line : account.items()) {
                    sheet.row().date(0, line.date()).text(1, line.detail())
                            .text(2, line.counterpartAccount() == null ? null : line.counterpartAccount().name())
                            .code(3, line.reference()).number(4, line.amountIn()).number(5, line.amountOut())
                            .number(6, line.balance());
                }
                if (account.items().isEmpty()) {
                    sheet.row().text(1, NO_MOVEMENTS);
                }
                sheet.row().text(1, "Totales").number(4, account.totalIn()).number(5, account.totalOut());
                sheet.row().text(1, closingLabel(account)).number(6, account.closingBalance());
                sheet.finish();
            }
            return workbook.toBytes();
        }
    }

    private static byte[] pdf(ReportPdf.Heading heading, List<AccountStatement> accounts) {
        List<Column> columns = List.of(Column.fixed("Fecha", 68, true), Column.flexible("Detalle", 1),
                Column.fixed("Comprobante", 96, true), Column.fixed("Entrada", 78, true),
                Column.fixed("Salida", 78, true), Column.fixed("Saldo", 86, true));
        return ReportPdf.write(heading, false, pdf -> {
            for (AccountStatement account : accounts) {
                pdf.pageBreak();
                String title = account.financialAccount().name()
                        + (account.financialAccount().isActive() ? "" : " (inactiva)");
                pdf.table(title, true, columns);
                pdf.labelRow(RowStyle.STRONG, openingLabel(account),
                        List.of(ExportText.money(account.openingBalance())));
                for (StatementLine line : account.items()) {
                    pdf.row(RowStyle.PLAIN, Arrays.asList(date(line.date()), detail(line),
                            line.reference() == null ? "—" : line.reference(),
                            line.amountIn() == null ? null : ExportText.money(line.amountIn()),
                            line.amountOut() == null ? null : ExportText.money(line.amountOut()),
                            ExportText.money(line.balance())));
                }
                if (account.items().isEmpty()) {
                    pdf.noteRow(NO_MOVEMENTS);
                }
                pdf.labelRow(RowStyle.TOTAL, closingLabel(account),
                        List.of(ExportText.money(account.closingBalance())));
                pdf.totals(List.of(new AppliedFilter("Entradas", ExportText.money(account.totalIn())),
                        new AppliedFilter("Salidas", ExportText.money(account.totalOut()))));
            }
        });
    }

    private static String date(LocalDate date) {
        return ExportText.date(date);
    }

    /** Como en pantalla: la otra cuenta de una transferencia va a continuación del detalle. */
    private static String detail(StatementLine line) {
        if (line.counterpartAccount() == null) {
            return line.detail();
        }
        return line.detail() + (line.amountIn() != null ? " · desde " : " · a ") + line.counterpartAccount().name();
    }
}
