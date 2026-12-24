package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Status;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

record PaymentSearch(LocalDate from, LocalDate to, String search, List<Integer> paymentMethodIds,
                     List<Integer> financialAccountIds, Status status, int page, int size) {

    record Params(String from, String to, String search, List<Integer> paymentMethodIds,
                  List<Integer> financialAccountIds, Status status, Integer page, Integer size) {

        PaymentSearch validate(Clock clock, List<String> fields) {
            LocalDate start = date(from, "from", fields);
            LocalDate end = date(to, "to", fields);
            if (from == null && to == null) {
                YearMonth month = YearMonth.now(clock.withZone(ClockConfig.CLUB_ZONE));
                start = month.atDay(1);
                end = month.atEndOfMonth();
            }
            if (start != null && end != null && start.isAfter(end)) {
                fields.add("from");
                fields.add("to");
            }
            List<Integer> methods = ids(paymentMethodIds, "paymentMethodIds", fields);
            List<Integer> accounts = ids(financialAccountIds, "financialAccountIds", fields);
            int pageNumber = page == null ? 0 : page;
            int pageSize = size == null ? 25 : size;
            if (pageNumber < 0) {
                fields.add("page");
            }
            if (pageSize != 25 && pageSize != 50 && pageSize != 100) {
                fields.add("size");
            }
            if (!fields.isEmpty()) {
                throw new ApiException(ApiExceptionHandler.validationError(fields));
            }
            return new PaymentSearch(start, end, search == null || search.isBlank() ? null : search.strip(),
                    methods, accounts, status, pageNumber, pageSize);
        }

        private static LocalDate date(String value, String field, List<String> fields) {
            if (value == null) {
                return null;
            }
            try {
                if (value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") && !value.startsWith("0000")) {
                    return LocalDate.parse(value);
                }
            } catch (DateTimeParseException ignored) {
                // Se informa el parámetro inválido junto con el resto.
            }
            fields.add(field);
            return null;
        }

        private static List<Integer> ids(List<Integer> values, String field, List<String> fields) {
            if (values == null) {
                return List.of();
            }
            if (values.stream().anyMatch(id -> id == null || id <= 0)) {
                fields.add(field);
            }
            return values.stream().distinct().toList();
        }
    }
}
