package ar.org.centroblancoynegro.gestion.payments;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.export.ExportFormat;
import ar.org.centroblancoynegro.gestion.export.ExportedFile;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Detail;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Item;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryDtos.Page;
import ar.org.centroblancoynegro.gestion.payments.PaymentQueryRepository.Summary;
import ar.org.centroblancoynegro.gestion.payments.PaymentSearch.Params;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PaymentQueryService {
    private final PaymentQueryRepository payments;
    private final PaymentExport export;
    private final Clock clock;

    PaymentQueryService(PaymentQueryRepository payments, PaymentExport export, Clock clock) {
        this.payments = payments;
        this.export = export;
        this.clock = clock;
    }

    public Page list(Params params) {
        PaymentSearch filter = params.validate(clock, new ArrayList<>());
        Summary summary = payments.summarize(filter);
        return new Page(payments.find(filter, true), filter.page(), filter.size(), summary.count(), summary.totals());
    }

    public Detail detail(long id) {
        Detail detail = payments.detail(id);
        if (detail == null) {
            throw new ApiException(ApiProblem.of(404, "No se encontró el cobro", "PAYMENT_NOT_FOUND"));
        }
        return detail;
    }

    public ExportedFile export(Params params, String format, AuthenticatedUser user) {
        Optional<ExportFormat> requested = ExportFormat.fromParam(format);
        List<String> fields = new ArrayList<>();
        if (requested.isEmpty()) {
            fields.add("format");
        }
        PaymentSearch filter = params.validate(clock, fields);
        List<Item> items = payments.find(filter, false);
        if (items.isEmpty()) {
            throw new ApiException(ApiProblem.of(409, "No hay cobros para exportar", "NOTHING_TO_EXPORT"));
        }
        return export.render(requested.orElseThrow(), filter, user, items, payments.summarize(filter).totals());
    }
}
