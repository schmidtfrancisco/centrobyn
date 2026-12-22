package ar.org.centroblancoynegro.gestion.billingperiods;

import ar.org.centroblancoynegro.gestion.billableconcepts.ChargeType;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.ConceptLine;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.MissingConcept;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.MissingGuardian;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.PendingReclassification;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.Preview;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.Result;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.Summary;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationRepository.BillableCharge;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationRepository.BillingMember;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationRepository.Candidate;
import ar.org.centroblancoynegro.gestion.charges.ChargeDescriptions;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueRepository;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueRepository.NewCharge;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.members.MemberRegistrationService;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Collator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Generación mensual de cargos (US-44) y su previa (US-43). Las dos parten de
 * la misma consulta y del mismo análisis de faltantes, para que la previa no
 * muestre algo distinto de lo que después se emite.
 */
@Service
public class BillingGenerationService {

    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("es-AR"));

    private final BillingPeriodRepository periods;
    private final BillingGenerationRepository billing;
    private final ChargeIssueRepository charges;
    private final Clock clock;

    BillingGenerationService(BillingPeriodRepository periods, BillingGenerationRepository billing,
                             ChargeIssueRepository charges, Clock clock) {
        this.periods = periods;
        this.billing = billing;
        this.charges = charges;
        this.clock = clock.withZone(ClockConfig.CLUB_ZONE);
    }

    /** Calcula, no reserva: no emite cargos ni marca el período. */
    @Transactional(readOnly = true)
    public Preview preview(int year, int month) {
        LocalDate today = LocalDate.now(clock);
        checkRange(today, year, month);
        BillingPeriodResponse period = periods.find(year, month).orElseThrow(BillingGenerationService::notFound);

        Analysis analysis = analyze(billing.findCandidates(period, today), today);
        List<BillableCharge> issuable = analysis.billable().stream()
                .filter(row -> row.charge().amount() != null && row.charge().accountId() != null
                        && billedTo(row.member(), today) != null)
                .map(Candidate::charge)
                .toList();
        long zeroPrice = analysis.candidates().stream()
                .filter(row -> row.charge() != null && row.charge().amount() != null
                        && row.charge().amount().signum() == 0)
                .count();
        boolean ready = !analysis.hasMissing() && period.status() == BillingPeriodStatus.OPEN;

        return new Preview(period, summary(issuable, ChargeType.MEMBERSHIP), summary(issuable, ChargeType.ACTIVITY),
                conceptLines(issuable), zeroPrice, billing.countIssued(period.id()),
                analysis.missingPrice(), analysis.missingAccount(), analysis.minorsWithoutGuardian(),
                analysis.pendingReclassification(), ready);
    }

    @Transactional
    public Result generate(int year, int month) {
        LocalDate today = LocalDate.now(clock);
        checkRange(today, year, month);
        BillingPeriodResponse period = periods.findForUpdate(year, month).orElseThrow(BillingGenerationService::notFound);
        if (period.status() == BillingPeriodStatus.GENERATED) {
            throw new ApiException(new ApiProblem(409, "El período ya se generó", "PERIOD_ALREADY_GENERATED",
                    Map.of("generatedAt", period.generatedAt())));
        }

        Analysis analysis = analyze(billing.findCandidates(period, today), today);
        if (analysis.hasMissing()) {
            throw new ApiException(new ApiProblem(409, "Faltan datos para facturar", "MISSING_BILLING_DATA",
                    Map.of("missingPrice", analysis.missingPrice(), "missingAccount", analysis.missingAccount(),
                            "minorsWithoutGuardian", analysis.minorsWithoutGuardian(),
                            "pendingReclassification", analysis.pendingReclassification())));
        }

        BigDecimal total = BigDecimal.ZERO;
        YearMonth target = YearMonth.of(year, month);
        for (Candidate row : analysis.billable()) {
            BillableCharge charge = row.charge();
            BillingMember member = row.member();
            charges.insert(new NewCharge(period.id(), member.id(), billedTo(member, today), charge.type(),
                    charge.enrollmentId(), charge.conceptId(), ChargeDescriptions.of(charge.conceptName(), target),
                    charge.amount(), charge.accountId(), null));
            total = total.add(charge.amount());
        }

        return new Result(periods.markGenerated(period.id(), OffsetDateTime.now(clock)),
                analysis.billable().size(), total);
    }

    private static void checkRange(LocalDate today, int year, int month) {
        YearMonth current = YearMonth.from(today);
        YearMonth next = current.plusMonths(1);
        if (!matches(current, year, month) && !matches(next, year, month)) {
            throw new ApiException(ApiProblem.of(409,
                    "Solo se pueden generar el mes en curso y el siguiente. Los meses anteriores se emiten socio por socio.",
                    "PERIOD_OUT_OF_RANGE"));
        }
    }

    private static ApiException notFound() {
        return new ApiException(ApiProblem.of(404, "El año todavía no está abierto", "PERIOD_NOT_FOUND"));
    }

    private static boolean matches(YearMonth period, int year, int month) {
        return period.getYear() == year && period.getMonthValue() == month;
    }

    private static Integer billedTo(BillingMember member, LocalDate today) {
        return MemberRegistrationService.isMinor(member.birthDate(), today)
                ? member.guardianId() : Integer.valueOf(member.personId());
    }

    /**
     * Los cargos que se emitirían (todos menos los de precio cero; los que no
     * tienen precio quedan, para señalarlos) y lo que impide emitirlos.
     */
    private static Analysis analyze(List<Candidate> candidates, LocalDate today) {
        List<Candidate> billable = candidates.stream()
                .filter(row -> row.charge() != null && (row.charge().amount() == null
                        || row.charge().amount().signum() > 0))
                .toList();
        var missingPrice = missingConcepts(billable, charge -> charge.amount() == null);
        var missingAccount = missingConcepts(billable, charge -> charge.accountId() == null);
        var minors = billable.stream().map(Candidate::member).distinct()
                .filter(member -> billedTo(member, today) == null)
                .map(member -> new MissingGuardian(member.id(), member.number(), member.name()))
                .toList();
        var pending = candidates.stream().map(Candidate::member).distinct()
                .filter(member -> !member.categoryOverridden() && member.birthDate() != null)
                .map(member -> pendingReclassification(member, today))
                .flatMap(Optional::stream)
                .toList();
        return new Analysis(candidates, billable, missingPrice, missingAccount, minors, pending);
    }

    private static List<MissingConcept> missingConcepts(List<Candidate> candidates, Predicate<BillableCharge> missing) {
        return candidates.stream().map(Candidate::charge).filter(missing)
                .collect(Collectors.groupingBy(charge -> new MissingConcept(charge.conceptId(), charge.conceptName(), 0),
                        LinkedHashMap::new, Collectors.counting()))
                .entrySet().stream()
                .map(entry -> new MissingConcept(entry.getKey().conceptId(), entry.getKey().conceptName(), entry.getValue()))
                .toList();
    }

    private static Optional<PendingReclassification> pendingReclassification(BillingMember member, LocalDate today) {
        int age = Period.between(member.birthDate(), today).getYears();
        if ((member.minAge() != null && age < member.minAge()) || (member.maxAge() != null && age > member.maxAge())) {
            return Optional.of(new PendingReclassification(
                    member.id(), member.number(), member.name(), member.category(), age));
        }
        return Optional.empty();
    }

    private static Summary summary(List<BillableCharge> issuable, ChargeType type) {
        List<BillableCharge> ofType = issuable.stream().filter(charge -> charge.type() == type).toList();
        return new Summary(ofType.size(), sum(ofType));
    }

    /** Primero las cuotas societarias y después las actividades, cada parte por nombre. */
    private static List<ConceptLine> conceptLines(List<BillableCharge> issuable) {
        return issuable.stream()
                .collect(Collectors.groupingBy(BillableCharge::conceptId, LinkedHashMap::new, Collectors.toList()))
                .values().stream()
                .map(group -> {
                    BillableCharge first = group.getFirst();
                    return new ConceptLine(first.conceptId(), first.conceptName(), first.type(), group.size(),
                            first.amount(), sum(group));
                })
                .sorted(Comparator.comparing((ConceptLine line) -> line.chargeType() != ChargeType.MEMBERSHIP)
                        .thenComparing(ConceptLine::conceptName, COLLATOR)
                        .thenComparing(ConceptLine::conceptId))
                .toList();
    }

    private static BigDecimal sum(List<BillableCharge> charges) {
        return charges.stream().map(BillableCharge::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private record Analysis(List<Candidate> candidates, List<Candidate> billable, List<MissingConcept> missingPrice,
                            List<MissingConcept> missingAccount, List<MissingGuardian> minorsWithoutGuardian,
                            List<PendingReclassification> pendingReclassification) {

        boolean hasMissing() {
            return !missingPrice.isEmpty() || !missingAccount.isEmpty() || !minorsWithoutGuardian.isEmpty()
                    || !pendingReclassification.isEmpty();
        }
    }
}
