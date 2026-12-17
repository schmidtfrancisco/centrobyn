package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.BilledTo;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.ChargeHistoryPage;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.PendingCharge;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.PendingChargesResponse;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.SuggestedPayer;
import ar.org.centroblancoynegro.gestion.charges.MemberChargeQueryRepository.MemberRow;
import ar.org.centroblancoynegro.gestion.members.MemberRegistrationService;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Los cargos de un socio en su ficha (US-47): los pendientes, todos y sin
 * paginar, y el histórico de pagados y anulados, paginado. Solo consulta: no
 * emite, anula ni modifica ningún cargo. Un socio dado de baja se consulta igual.
 */
@Service
public class MemberChargeService {

    /** El histórico va de a 5 cargos por página. */
    public static final int HISTORY_PAGE_SIZE = 5;

    private final MemberChargeQueryRepository queries;
    private final Clock clock;

    public MemberChargeService(MemberChargeQueryRepository queries, Clock clock) {
        this.queries = queries;
        this.clock = clock;
    }

    /**
     * Si el socio es menor hoy (en la zona del club), se informa a su responsable
     * primario actual, a cuyo nombre quedan los cargos. Sin fecha de nacimiento
     * no se lo trata como menor, igual que en el resto del sistema.
     *
     * <p>El pagador sugerido depende de la edad a la fecha del pago, que puede no
     * ser hoy.
     *
     * @param paidOn {@code null}: hoy
     */
    @Transactional(readOnly = true)
    public PendingChargesResponse pending(Integer memberId, LocalDate paidOn) {
        MemberRow member = requireMember(memberId);
        List<PendingCharge> items = queries.pending(memberId);
        BigDecimal totalDue = items.stream()
                .map(PendingCharge::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDate today = LocalDate.now(clock);
        BilledTo guardian = queries.primaryGuardian(memberId).orElse(null);
        BilledTo billedTo = MemberRegistrationService.isMinor(member.birthDate(), today) ? guardian : null;
        return new PendingChargesResponse(items, totalDue, billedTo,
                suggestedPayer(member, guardian, paidOn == null ? today : paidOn));
    }

    private static SuggestedPayer suggestedPayer(MemberRow member, BilledTo guardian, LocalDate paidOn) {
        if (!MemberRegistrationService.isMinor(member.birthDate(), paidOn)) {
            return new SuggestedPayer(member.personId(), member.firstName(), member.lastName());
        }
        return guardian == null ? null
                : new SuggestedPayer(guardian.id(), guardian.firstName(), guardian.lastName());
    }

    /**
     * Sin {@code direction}, del período más reciente al más viejo ({@code desc});
     * con {@code asc}, al revés. A igual período, por id en el mismo sentido.
     * {@code page} empieza en 0; una página después de la última viene vacía.
     */
    @Transactional(readOnly = true)
    public ChargeHistoryPage history(Integer memberId, String direction, int page) {
        List<String> fields = new ArrayList<>();
        boolean ascending = "asc".equals(direction);
        if (direction != null && !direction.isBlank() && !ascending && !"desc".equals(direction)) {
            fields.add("direction");
        }
        if (page < 0) {
            fields.add("page");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        requireMember(memberId);
        return new ChargeHistoryPage(
                queries.history(memberId, ascending, page, HISTORY_PAGE_SIZE),
                page,
                HISTORY_PAGE_SIZE,
                queries.countHistory(memberId));
    }

    private MemberRow requireMember(Integer memberId) {
        return queries.member(memberId)
                .orElseThrow(() -> new ApiException(ApiProblem.of(404, "El socio no existe", "MEMBER_NOT_FOUND")));
    }
}
