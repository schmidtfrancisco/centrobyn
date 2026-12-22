package ar.org.centroblancoynegro.gestion.billingperiods;

import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.MissingConcept;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.MissingGuardian;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.PendingReclassification;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingGenerationDtos.Result;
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
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Service
public class BillingGenerationService {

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

    @Transactional
    public Result generate(int year, int month) {
        LocalDate today = LocalDate.now(clock);
        YearMonth current = YearMonth.from(today);
        YearMonth next = current.plusMonths(1);
        if (!matches(current, year, month) && !matches(next, year, month)) {
            throw new ApiException(ApiProblem.of(409,
                    "Solo se pueden generar el mes en curso y el siguiente. Los meses anteriores se emiten socio por socio.",
                    "PERIOD_OUT_OF_RANGE"));
        }
        BillingPeriodResponse period = periods.findForUpdate(year, month).orElseThrow(() ->
                new ApiException(ApiProblem.of(404, "El año todavía no está abierto", "PERIOD_NOT_FOUND")));
        if (period.status() == BillingPeriodStatus.GENERATED) {
            throw new ApiException(new ApiProblem(409, "El período ya se generó", "PERIOD_ALREADY_GENERATED",
                    Map.of("generatedAt", period.generatedAt())));
        }

        List<Candidate> candidates = billing.findCandidates(period, today);
        List<Candidate> billable = candidates.stream()
                .filter(row -> row.charge() != null && (row.charge().amount() == null
                        || row.charge().amount().signum() > 0))
                .toList();
        checkMissing(candidates, billable, today);

        BigDecimal total = BigDecimal.ZERO;
        YearMonth target = YearMonth.of(year, month);
        for (Candidate row : billable) {
            BillableCharge charge = row.charge();
            BillingMember member = row.member();
            charges.insert(new NewCharge(period.id(), member.id(), billedTo(member, today), charge.type(),
                    charge.enrollmentId(), charge.conceptId(), ChargeDescriptions.of(charge.conceptName(), target),
                    charge.amount(), charge.accountId(), null));
            total = total.add(charge.amount());
        }

        return new Result(periods.markGenerated(period.id(), OffsetDateTime.now(clock)), billable.size(), total);
    }

    private static boolean matches(YearMonth period, int year, int month) {
        return period.getYear() == year && period.getMonthValue() == month;
    }

    private static Integer billedTo(BillingMember member, LocalDate today) {
        return MemberRegistrationService.isMinor(member.birthDate(), today)
                ? member.guardianId() : Integer.valueOf(member.personId());
    }

    private static void checkMissing(List<Candidate> candidates, List<Candidate> billable, LocalDate today) {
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
        if (!missingPrice.isEmpty() || !missingAccount.isEmpty() || !minors.isEmpty() || !pending.isEmpty()) {
            throw new ApiException(new ApiProblem(409, "Faltan datos para facturar", "MISSING_BILLING_DATA",
                    Map.of("missingPrice", missingPrice, "missingAccount", missingAccount,
                            "minorsWithoutGuardian", minors, "pendingReclassification", pending)));
        }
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
}
