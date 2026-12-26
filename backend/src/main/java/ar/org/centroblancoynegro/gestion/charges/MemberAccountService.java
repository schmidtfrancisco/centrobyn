package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository;
import ar.org.centroblancoynegro.gestion.members.MemberRepository;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class MemberAccountService {

    private final MemberChargeQueryRepository charges;
    private final MemberRepository members;
    private final ClubSettingsRepository settings;
    private final Clock clock;

    public MemberAccountService(MemberChargeQueryRepository charges, MemberRepository members,
                                ClubSettingsRepository settings, Clock clock) {
        this.charges = charges;
        this.members = members;
        this.settings = settings;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AccountStatus statusForMember(int memberId) {
        if (!members.existsById(memberId)) {
            throw new ApiException(ApiProblem.of(404, "El socio no existe", "MEMBER_NOT_FOUND"));
        }
        return statuses(Set.of(memberId)).get(memberId);
    }

    @Transactional(readOnly = true)
    public Map<Integer, AccountStatus> statuses(Set<Integer> memberIds) {
        if (memberIds.isEmpty()) {
            return Map.of();
        }

        int gracePeriodDays = settings.find().gracePeriodDays();
        LocalDate today = LocalDate.now(clock);
        var overdueDates = charges.oldestOverdueDates(memberIds, today);
        return memberIds.stream().collect(Collectors.toUnmodifiableMap(
                id -> id,
                id -> classify(overdueDates.get(id), today, gracePeriodDays)));
    }

    private static AccountStatus classify(LocalDate oldestDueDate, LocalDate today, int gracePeriodDays) {
        if (oldestDueDate == null) {
            return new AccountStatus(Status.UP_TO_DATE, 0, null, gracePeriodDays);
        }
        long daysOverdue = ChronoUnit.DAYS.between(oldestDueDate, today);
        Status status = daysOverdue <= gracePeriodDays ? Status.GRACE : Status.DELINQUENT;
        return new AccountStatus(status, daysOverdue, oldestDueDate, gracePeriodDays);
    }

    public enum Status {
        UP_TO_DATE, GRACE, DELINQUENT
    }

    public record AccountStatus(Status status, long daysOverdue, LocalDate oldestDueDate, int gracePeriodDays) {
    }
}
