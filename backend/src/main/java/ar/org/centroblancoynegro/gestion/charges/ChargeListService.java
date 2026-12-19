package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.billingperiods.BillingPeriodRepository;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingPeriodResponse;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.ChargePage;
import ar.org.centroblancoynegro.gestion.charges.ChargeListDtos.GroupTotal;
import ar.org.centroblancoynegro.gestion.charges.ChargeListRepository.GroupRow;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Ver y buscar los cargos emitidos (US-45). Solo consulta: no emite, anula ni modifica ninguno. */
@Service
public class ChargeListService {

    public static final int DEFAULT_PAGE_SIZE = 50;
    private static final Set<Integer> PAGE_SIZES = Set.of(25, 50, 100);

    private final ChargeListRepository charges;
    private final BillingPeriodRepository periods;
    private final Clock clock;

    public ChargeListService(ChargeListRepository charges, BillingPeriodRepository periods, Clock clock) {
        this.charges = charges;
        this.periods = periods;
        this.clock = clock;
    }

    /**
     * Los cargos que cumplen todos los filtros. Sin períodos, los del mes actual en
     * la zona del club; si ese período todavía no existe, ninguno. {@code page}
     * empieza en 0; una página después de la última viene vacía, con sus totales.
     */
    @Transactional(readOnly = true)
    public ChargePage find(String search, List<Integer> periodIds, List<ChargeStatus> statuses,
                           List<Integer> conceptIds, Integer disciplineId, Integer categoryId, int page, int size) {
        List<String> fields = new ArrayList<>();
        Set<Integer> periodFilter = distinct(periodIds);
        Set<ChargeStatus> statusFilter = distinct(statuses);
        Set<Integer> conceptFilter = distinct(conceptIds);
        // Un valor vacío entre comas ("1,,2") llega como null.
        if (periodFilter.contains(null) || !charges.periodsExist(periodFilter)) {
            fields.add("periodIds");
        }
        if (statusFilter.contains(null)) {
            fields.add("statuses");
        }
        if (conceptFilter.contains(null) || !charges.conceptsExist(conceptFilter)) {
            fields.add("conceptIds");
        }
        if (disciplineId != null && !charges.disciplineExists(disciplineId)) {
            fields.add("disciplineId");
        }
        if (categoryId != null && !charges.categoryExists(categoryId)) {
            fields.add("categoryId");
        }
        if (page < 0) {
            fields.add("page");
        }
        if (!PAGE_SIZES.contains(size)) {
            fields.add("size");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        if (periodFilter.isEmpty()) {
            periodFilter = periods.findByMonths(List.of(YearMonth.now(clock))).stream()
                    .map(BillingPeriodResponse::id)
                    .collect(Collectors.toSet());
            if (periodFilter.isEmpty()) {
                return new ChargePage(List.of(), List.of(), page, size, 0, BigDecimal.ZERO);
            }
        }
        ChargeSearch criteria = new ChargeSearch(search, periodFilter, statusFilter, conceptFilter, disciplineId,
                categoryId);
        List<GroupRow> totals = charges.totals(criteria);
        return new ChargePage(
                charges.find(criteria, page, size),
                totals.stream().map(GroupRow::group).toList(),
                page,
                size,
                totals.stream().mapToLong(GroupRow::listed).sum(),
                totals.stream().map(GroupRow::group).map(GroupTotal::totalAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static <T> Set<T> distinct(List<T> values) {
        return values == null ? new LinkedHashSet<>() : new LinkedHashSet<>(values);
    }
}
