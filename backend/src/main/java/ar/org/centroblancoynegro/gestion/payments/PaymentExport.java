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
import ar.org.centroblancoynegro.gestion.export.ReportWorkbook;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.*;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
class PaymentExport {
    private static final List<String> HEADERS = List.of("Recibo", "Fecha", "A nombre de", "Socios cubiertos",
            "Medio de pago", "Cuenta", "Estado", "Anulación", "Coincidencia", "Total");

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
        List<AppliedFilter> filters = List.of(
                new AppliedFilter("Desde", date(filter.from())),
                new AppliedFilter("Hasta", date(filter.to())),
                new AppliedFilter("Buscar", Objects.toString(filter.search(), "—")),
                new AppliedFilter("Medios de pago", choices(filter.paymentMethodIds(),
                        payments.methodNames(filter.paymentMethodIds()))),
                new AppliedFilter("Cuentas", choices(filter.financialAccountIds(),
                        payments.accountNames(filter.financialAccountIds()))),
                new AppliedFilter("Estado", filter.status() == null ? "Todos" : filter.status().label));
        Heading heading = new Heading(name, settings.find().clubName(), "Cobros", now,
                user.getLastName() + ", " + user.getFirstName(), ExportText.count(items.size()) + " cobros", filters);
        byte[] bytes = switch (format) {
            case PDF -> pdf(heading, items, totals);
            case XLSX -> excel(heading, items, totals);
        };
        return new ExportedFile(name, format.contentType(), bytes);
    }

    private static byte[] excel(Heading heading, List<Item> items, Totals totals) {
        try (ReportWorkbook workbook = new ReportWorkbook()) {
            ReportWorkbook.Sheet rows = workbook.sheet("Cobros", HEADERS,
                    new int[]{15, 13, 32, 38, 22, 25, 12, 44, 25, 16});
            for (Item item : items) {
                rows.row().code(0, item.receiptNumber()).date(1, item.paidOn()).text(2, payer(item))
                        .text(3, members(item)).text(4, item.paymentMethod().name())
                        .text(5, item.financialAccount().name()).text(6, item.status().label)
                        .text(7, cancellation(item)).text(8, matchedBy(item)).number(9, item.total());
            }
            rows.finish();

            ReportWorkbook.Sheet summary = workbook.sheet("Filtros y totales",
                    List.of("Concepto", "Detalle", "Importe"), new int[]{25, 65, 18});
            summary.row().text(0, "Club").text(1, heading.clubName());
            summary.row().text(0, "Fecha de emisión").date(1, heading.generatedAt().toLocalDate());
            for (AppliedFilter filter : heading.filters()) {
                summary.row().text(0, filter.label()).text(1, filter.value());
            }
            summary.row().text(0, "Total cobrado").number(2, totals.amount());
            for (Breakdown method : totals.byPaymentMethod()) {
                summary.row().text(0, "Medio de pago").text(1, method.name()).number(2, method.amount());
            }
            for (Breakdown account : totals.byFinancialAccount()) {
                summary.row().text(0, "Cuenta").text(1, account.name()).number(2, account.amount());
            }
            summary.finish();
            return workbook.toBytes();
        }
    }

    private static byte[] pdf(Heading heading, List<Item> items, Totals totals) {
        List<Column> columns = List.of(Column.fixed(HEADERS.get(0), 65, false),
                Column.fixed(HEADERS.get(1), 60, false), Column.flexible(HEADERS.get(2), 1),
                Column.flexible(HEADERS.get(3), 1.3f), Column.flexible(HEADERS.get(4), 0.8f),
                Column.flexible(HEADERS.get(5), 0.9f), Column.fixed(HEADERS.get(6), 52, false),
                Column.flexible(HEADERS.get(7), 1.4f), Column.flexible(HEADERS.get(8), 0.8f),
                Column.fixed(HEADERS.get(9), 75, true));
        return ReportPdf.write(heading, true, pdf -> {
            pdf.table(null, false, columns);
            for (Item item : items) {
                pdf.row(RowStyle.PLAIN, List.of(item.receiptNumber(), date(item.paidOn()), payer(item),
                        members(item), item.paymentMethod().name(), item.financialAccount().name(),
                        item.status().label, cancellation(item), matchedBy(item), ExportText.money(item.total())));
            }
            pdf.table("Totales", false, List.of(Column.fixed("Agrupación", 110, false),
                    Column.flexible("Detalle", 1), Column.fixed("Importe", 100, true)));
            for (Breakdown method : totals.byPaymentMethod()) {
                pdf.row(RowStyle.PLAIN, List.of("Medio de pago", method.name(), ExportText.money(method.amount())));
            }
            for (Breakdown account : totals.byFinancialAccount()) {
                pdf.row(RowStyle.PLAIN, List.of("Cuenta", account.name(), ExportText.money(account.amount())));
            }
            pdf.labelRow(RowStyle.TOTAL, "Total cobrado", List.of(ExportText.money(totals.amount())));
        });
    }

    private static String date(LocalDate value) {
        return value == null ? "—" : ExportText.date(value);
    }

    private static String choices(List<Integer> ids, List<String> names) {
        if (ids.isEmpty()) {
            return "Todos";
        }
        return names.isEmpty() ? ids.toString() : String.join(", ", names);
    }

    private static String payer(Item item) {
        return item.payer() == null ? "—" : item.payer().name();
    }

    private static String members(Item item) {
        return item.members().stream().map(member -> member.name() + " · Nº " + member.memberNumber())
                .collect(Collectors.joining(", "));
    }

    private static String cancellation(Item item) {
        Cancellation cancellation = item.cancellation();
        if (cancellation == null) {
            return "";
        }
        return Stream.of(date(cancellation.cancelledOn()), cancellation.reason(),
                        cancellation.cancelledBy() == null ? null : cancellation.cancelledBy().name())
                .filter(Objects::nonNull).collect(Collectors.joining(" · "));
    }

    private static String matchedBy(Item item) {
        return item.matchedBy() == null ? "" : switch (item.matchedBy()) {
            case PAYER -> "A su nombre";
            case CHARGES -> "Cubre sus cargos";
            case BOTH -> "A su nombre y cubre sus cargos";
        };
    }
}
