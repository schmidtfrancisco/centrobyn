package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.export.ExportFormat;
import ar.org.centroblancoynegro.gestion.export.ExportedFile;
import ar.org.centroblancoynegro.gestion.export.ExportText;
import ar.org.centroblancoynegro.gestion.export.ReportPdf;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.AppliedFilter;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.Column;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.Heading;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.RowStyle;
import ar.org.centroblancoynegro.gestion.export.ReportPdf.SummaryGroup;
import ar.org.centroblancoynegro.gestion.export.ReportWorkbook;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Breakdown;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Item;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Member;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Status;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Totals;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Component
class PaymentExport {
    private static final List<String> HEADERS = List.of("N° de recibo", "Fecha", "A nombre de", "Socios cubiertos",
            "Medio", "Cuenta", "Estado", "Total");
    private static final DateTimeFormatter EMISSION = DateTimeFormatter.ofPattern("'Emitido el' dd/MM/uuuu, HH:mm");

    private final PaymentQueryRepository payments;
    private final ClubSettingsRepository settings;
    private final Clock clock;

    PaymentExport(PaymentQueryRepository payments, ClubSettingsRepository settings, Clock clock) {
        this.payments = payments;
        this.settings = settings;
        this.clock = clock;
    }

    ExportedFile render(ExportFormat format, PaymentSearch filter, AuthenticatedUser user,
                        List<Item> items, Totals totals) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(ClockConfig.CLUB_ZONE));
        String name = "cobros-" + now.toLocalDate() + "." + format.extension();
        long cancelled = items.stream().filter(item -> item.status() == Status.CANCELLED).count();
        String summary = ExportText.count(items.size()) + (items.size() == 1 ? " cobro" : " cobros");
        if (cancelled > 0) {
            summary += " · " + ExportText.count(cancelled) + (cancelled == 1 ? " anulado" : " anulados");
        }
        Heading heading = new Heading(name, settings.find().clubName(), "Cobros", now,
                user.getLastName() + ", " + user.getFirstName(), summary, appliedFilters(filter));
        byte[] bytes = switch (format) {
            case PDF -> pdf(heading, items, totals);
            case XLSX -> excel(heading, items, totals);
        };
        return new ExportedFile(name, format.contentType(), bytes);
    }

    private List<AppliedFilter> appliedFilters(PaymentSearch filter) {
        List<AppliedFilter> filters = new ArrayList<>();
        if (filter.from() != null) {
            filters.add(new AppliedFilter("Desde", ExportText.date(filter.from())));
        }
        if (filter.to() != null) {
            filters.add(new AppliedFilter("Hasta", ExportText.date(filter.to())));
        }
        if (filter.search() != null) {
            filters.add(new AppliedFilter("Buscar", filter.search()));
        }
        if (!filter.paymentMethodIds().isEmpty()) {
            filters.add(new AppliedFilter("Medio", String.join(", ", payments.methodNames(filter.paymentMethodIds()))));
        }
        if (!filter.financialAccountIds().isEmpty()) {
            filters.add(new AppliedFilter("Cuenta", String.join(", ", payments.accountNames(filter.financialAccountIds()))));
        }
        if (filter.status() != null) {
            filters.add(new AppliedFilter("Estado", filter.status().label));
        }
        return filters;
    }

    private static byte[] excel(Heading heading, List<Item> items, Totals totals) {
        String filters = heading.filters().stream().map(filter -> filter.label() + " " + filter.value())
                .collect(Collectors.joining(" · "));
        try (ReportWorkbook workbook = new ReportWorkbook()) {
            ReportWorkbook.Sheet sheet = workbook.sheet("Cobros", HEADERS,
                    new int[]{16, 14, 24, 39, 22, 24, 15, 17}, List.of(
                            heading.clubName(), heading.title(),
                            heading.generatedAt().format(EMISSION) + " · " + heading.generatedBy(),
                            filters, "")).alignHeadersRight(1, 7);
            for (Item item : items) {
                sheet.row().code(0, item.receiptNumber()).date(1, item.paidOn()).text(2, payer(item))
                        .text(3, members(item)).text(4, item.paymentMethod().name())
                        .text(5, item.financialAccount().name()).text(6, item.status().label).number(7, item.total());
            }
            sheet.row();
            sheet.row().strongText(6, "Total cobrado").strongNumber(7, totals.amount());
            excelBreakdown(sheet, "Por medio", totals.byPaymentMethod());
            excelBreakdown(sheet, "Por cuenta", totals.byFinancialAccount());
            sheet.finish();
            return workbook.toBytes();
        }
    }

    private static void excelBreakdown(ReportWorkbook.Sheet sheet, String title, List<Breakdown> values) {
        if (values.isEmpty()) {
            return;
        }
        sheet.row();
        sheet.row().strongText(6, title);
        for (Breakdown value : values) {
            sheet.row().text(6, value.name()).number(7, value.amount());
        }
    }

    private static byte[] pdf(Heading heading, List<Item> items, Totals totals) {
        List<Column> columns = List.of(Column.fixed(HEADERS.get(0), 76, false),
                Column.fixed(HEADERS.get(1), 76, true), Column.fixed(HEADERS.get(2), 150, false),
                Column.flexible(HEADERS.get(3), 1), Column.fixed(HEADERS.get(4), 92, false),
                Column.fixed(HEADERS.get(5), 96, false), Column.fixed(HEADERS.get(6), 72, false),
                Column.fixed(HEADERS.get(7), 92, true));
        return ReportPdf.write(heading, true, heading.generatedAt().format(EMISSION), pdf -> {
            pdf.table(null, false, columns);
            for (Item item : items) {
                List<String> cells = List.of(item.receiptNumber(), ExportText.date(item.paidOn()), payer(item),
                        members(item), item.paymentMethod().name(), item.financialAccount().name(),
                        item.status().label, ExportText.money(item.total()));
                if (item.status() == Status.CANCELLED) {
                    pdf.row(RowStyle.MUTED, cells, 6);
                } else {
                    pdf.row(RowStyle.PLAIN, cells);
                }
            }
            List<SummaryGroup> groups = new ArrayList<>();
            pdfBreakdown(groups, "Por medio", totals.byPaymentMethod());
            pdfBreakdown(groups, "Por cuenta", totals.byFinancialAccount());
            pdf.rightSummary("Total cobrado", ExportText.money(totals.amount()), groups, "Los cobros anulados no suman.");
        });
    }

    private static void pdfBreakdown(List<SummaryGroup> groups, String title, List<Breakdown> values) {
        if (!values.isEmpty()) {
            groups.add(new SummaryGroup(title, values.stream()
                    .map(value -> new AppliedFilter(value.name(), ExportText.money(value.amount()))).toList()));
        }
    }

    private static String payer(Item item) {
        return item.payer() == null ? "Sin pagador" : item.payer().name();
    }

    private static String members(Item item) {
        return item.members().stream().map(Member::name).collect(Collectors.joining("; "));
    }
}
