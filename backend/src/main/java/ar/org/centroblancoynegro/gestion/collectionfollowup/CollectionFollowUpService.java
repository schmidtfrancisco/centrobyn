package ar.org.centroblancoynegro.gestion.collectionfollowup;

import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.CollectorReference;
import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.CollectorSummary;
import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.FollowUpResponse;
import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpDtos.VisitsResponse;
import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpRepository.SummaryRow;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountActivityRepository;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Seguimiento de las carteras de los cobradores (US-83): cómo le fue a cada uno en
 * un mes y el resultado de cada visita. No escribe nada. Lo sin rendir es el saldo
 * de hoy de la cuenta del cobrador, con el mismo cálculo que el listado de cuentas
 * financieras (US-67), no la suma de sus visitas cobradas.
 */
@Service
public class CollectionFollowUpService {

    /** {@code AAAA-MM}. */
    private static final Pattern MONTH = Pattern.compile("\\d{4}-(0[1-9]|1[0-2])");

    private final CollectionFollowUpRepository followUp;
    private final FinancialAccountActivityRepository accounts;
    private final Clock clock;

    public CollectionFollowUpService(CollectionFollowUpRepository followUp,
                                     FinancialAccountActivityRepository accounts, Clock clock) {
        this.followUp = followUp;
        this.accounts = accounts;
        this.clock = clock;
    }

    /** Los que tuvieron cartera en el mes, activos o no, por nombre. */
    @Transactional(readOnly = true)
    public FollowUpResponse summaries(String month) {
        YearMonth parsed = parse(month).orElseThrow(() ->
                new ApiException(ApiExceptionHandler.validationError(List.of("month"))));
        List<SummaryRow> rows = followUp.findSummaries(parsed);
        Map<Integer, BigDecimal> balances = accounts.balances(
                rows.stream().map(SummaryRow::financialAccountId).distinct().toList());
        List<CollectorSummary> collectors = rows.stream().map(row -> new CollectorSummary(
                new CollectorReference(row.id(), CollectionFollowUpRepository.name(row.firstName(), row.lastName()),
                        row.isActive()),
                row.assigned(), row.pending(), row.collected(), row.collectedAmount(), row.alreadyPaid(),
                row.willPayLater(), row.notHome(), row.refused(), row.moved(),
                balances.getOrDefault(row.financialAccountId(), BigDecimal.ZERO.setScale(2)))).toList();
        return new FollowUpResponse(parsed.toString(), collectors);
    }

    /**
     * @param collectorId {@code null}: de todos los cobradores
     * @param results     separados por coma, con los valores de {@link VisitResult}; {@code null} o vacío, todos
     * @param search      nombre, apellido o número de socio
     */
    @Transactional(readOnly = true)
    public VisitsResponse visits(String month, Integer collectorId, String results, String search) {
        List<String> fields = new ArrayList<>();
        Optional<YearMonth> parsed = parse(month);
        if (parsed.isEmpty()) {
            fields.add("month");
        }
        Optional<Set<VisitResult>> parsedResults = parseResults(results);
        if (parsedResults.isEmpty()) {
            fields.add("results");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        if (collectorId != null && !followUp.collectorExists(collectorId)) {
            throw new ApiException(ApiProblem.of(404, "El cobrador no existe", "COLLECTOR_NOT_FOUND"));
        }
        return new VisitsResponse(parsed.orElseThrow().toString(),
                followUp.findVisits(parsed.orElseThrow(), collectorId, parsedResults.orElseThrow(), search));
    }

    /** Vacío si no es un mes; sin valor, el mes en curso en la zona del club. */
    private Optional<YearMonth> parse(String month) {
        if (month == null) {
            return Optional.of(YearMonth.now(clock.withZone(ClockConfig.CLUB_ZONE)));
        }
        return MONTH.matcher(month).matches() ? Optional.of(YearMonth.parse(month)) : Optional.empty();
    }

    /** Vacío si alguno no es un resultado; sin valor, ninguno elegido (todos). */
    private static Optional<Set<VisitResult>> parseResults(String results) {
        Set<VisitResult> parsed = EnumSet.noneOf(VisitResult.class);
        if (results == null || results.isBlank()) {
            return Optional.of(parsed);
        }
        List<String> names = Arrays.stream(results.split(",", -1)).map(String::strip).toList();
        for (String name : names) {
            try {
                parsed.add(VisitResult.valueOf(name));
            } catch (IllegalArgumentException unknown) {
                return Optional.empty();
            }
        }
        return Optional.of(parsed);
    }
}
