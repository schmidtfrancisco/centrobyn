package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.ConceptResponse;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptQueryRepository;
import ar.org.centroblancoynegro.gestion.billableconcepts.ChargeType;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingPeriodRepository;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingPeriodResponse;
import ar.org.centroblancoynegro.gestion.charges.ChargeDtos.BilledTo;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.ConceptOption;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.GroupOption;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.GroupSelection;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.IssueRequest;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.IssuedCharge;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.MembershipOption;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.MissingData;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.MissingReason;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.PeriodPreview;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.PeriodRequest;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.PreviewResponse;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.Unavailable;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueDtos.UnavailableReason;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueRepository.Issued;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueRepository.MemberEnrollment;
import ar.org.centroblancoynegro.gestion.charges.ChargeIssueRepository.NewCharge;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository;
import ar.org.centroblancoynegro.gestion.members.Member;
import ar.org.centroblancoynegro.gestion.members.MemberRegistrationService;
import ar.org.centroblancoynegro.gestion.members.MemberRepository;
import ar.org.centroblancoynegro.gestion.members.MemberStatus;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Emitir manualmente cargos a un socio (US-48): los de los meses y conceptos
 * que se elijan, en una sola transacción. No toca el estado de los períodos:
 * {@code GENERATED} es que se corrió la generación mensual, no que haya cargos.
 *
 * <p>Se resuelve qué se puede emitir, se descarta lo no elegido y recién
 * entonces se valida lo que falta: un concepto sin precio que no se eligió, o
 * que no se emite en ninguno de los meses, no impide emitir el resto.
 */
@Service
public class ChargeIssueService {

    /** Los años que admite {@code billing_periods}. */
    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;

    private final MemberRepository members;
    private final BillingPeriodRepository periods;
    private final BillableConceptQueryRepository concepts;
    private final ChargeIssueRepository charges;
    private final MemberChargeQueryRepository memberCharges;
    private final ClubSettingsRepository settings;
    private final Clock clock;

    public ChargeIssueService(MemberRepository members,
                              BillingPeriodRepository periods,
                              BillableConceptQueryRepository concepts,
                              ChargeIssueRepository charges,
                              MemberChargeQueryRepository memberCharges,
                              ClubSettingsRepository settings,
                              Clock clock) {
        this.members = members;
        this.periods = periods;
        this.concepts = concepts;
        this.charges = charges;
        this.memberCharges = memberCharges;
        this.settings = settings;
        this.clock = clock;
    }

    // ---- Previa --------------------------------------------------------------

    /**
     * Qué se le puede emitir al socio y qué no en cada mes pedido. Solo calcula:
     * al emitir se vuelve a resolver todo.
     *
     * @param requested meses como {@code AAAA-MM}; sin ninguno, vienen solo los conceptos
     */
    @Transactional(readOnly = true)
    public PreviewResponse preview(Integer memberId, List<String> requested) {
        Set<YearMonth> months = parseMonths(requested);
        Member member = members.findProfileById(memberId).orElseThrow(ChargeIssueService::memberNotFound);
        checkActive(member);
        List<BillingPeriodResponse> found = periods.findByMonths(months);
        checkPeriods(months, found, member);

        LocalDate today = today();
        List<MemberEnrollment> enrollments = charges.findEnrollments(memberId).stream()
                .filter(enrollment -> enrollment.isActive(today))
                .toList();
        Set<Issued> issued = charges.findIssued(memberId, ids(found));
        Integer categoryId = member.getCategory().getId();

        MembershipOption membership = concepts.findMembership(categoryId, today)
                .map(concept -> new MembershipOption(option(concept)))
                .orElse(null);
        LocalDate proposedDueDate = YearMonth.from(today).plusMonths(1).atDay(settings.find().paymentDueDay());
        return new PreviewResponse(
                proposedDueDate,
                membership,
                enrollments.stream().map(enrollment -> groupOption(enrollment, categoryId, today)).toList(),
                activeOptions(concepts.find(ChargeType.OTHER, null, null, today)),
                found.stream().map(period -> periodPreview(period, enrollments, issued, today)).toList());
    }

    /** Propone lo que usaría la generación: la tarifa fija, la de la categoría o la general. */
    private GroupOption groupOption(MemberEnrollment enrollment, Integer categoryId, LocalDate today) {
        Integer groupId = enrollment.group().id();
        List<ConceptOption> options = activeOptions(concepts.find(ChargeType.ACTIVITY, null, groupId, today));
        boolean fixed = options.stream().anyMatch(option -> option.id().equals(enrollment.conceptId()));
        Integer proposed = fixed ? enrollment.conceptId()
                : concepts.findApplicable(groupId, categoryId, today).map(ConceptResponse::id).orElse(null);
        List<ConceptOption> sorted = options.stream()
                .sorted(Comparator.comparing(option -> !option.id().equals(proposed)))
                .toList();
        return new GroupOption(enrollment.id(), enrollment.group(), proposed, sorted);
    }

    private static List<ConceptOption> activeOptions(List<ConceptResponse> found) {
        return found.stream().filter(ConceptResponse::isActive).map(ChargeIssueService::option).toList();
    }

    private static ConceptOption option(ConceptResponse concept) {
        return new ConceptOption(concept.id(), concept.name(), concept.currentPrice());
    }

    private static PeriodPreview periodPreview(BillingPeriodResponse period, List<MemberEnrollment> enrollments,
                                               Set<Issued> issued, LocalDate today) {
        List<Unavailable> unavailable = new ArrayList<>();
        if (issued.contains(new Issued(period.id(), null))) {
            unavailable.add(new Unavailable(ChargeType.MEMBERSHIP, null, UnavailableReason.ALREADY_ISSUED));
        }
        for (MemberEnrollment enrollment : enrollments) {
            UnavailableReason reason = unavailableReason(enrollment, period, issued);
            if (reason != null) {
                unavailable.add(new Unavailable(ChargeType.ACTIVITY, enrollment.id(), reason));
            }
        }
        return new PeriodPreview(period.year(), period.month(), period.dueDate(), isPastDue(period, today),
                unavailable);
    }

    /** {@code null} si el grupo se le puede cobrar en ese mes. */
    private static UnavailableReason unavailableReason(MemberEnrollment enrollment, BillingPeriodResponse period,
                                                       Set<Issued> issued) {
        if (issued.contains(new Issued(period.id(), enrollment.group().id()))) {
            return UnavailableReason.ALREADY_ISSUED;
        }
        if (!enrollment.covers(month(period))) {
            return UnavailableReason.OUTSIDE_ENROLLMENT;
        }
        return enrollment.billingMonths().contains(period.month()) ? null : UnavailableReason.NOT_BILLED_MONTH;
    }

    // ---- Emisión -------------------------------------------------------------

    /**
     * Se responde el primer error en este orden: datos, existencia, conceptos o
     * inscripciones ajenos, socio dado de baja, período sin abrir, anterior al
     * ingreso, concepto inactivo, precio cero, datos faltantes y nada para emitir.
     *
     * <p>Bloquea al socio: dos emisiones simultáneas van de a una, y la segunda
     * ve los cargos de la primera.
     */
    @Transactional
    public List<IssuedCharge> issue(Integer memberId, IssueRequest request) {
        Set<YearMonth> months = checkRequest(request);
        // La generación mensual bloquea primero el período y luego inserta cargos que referencian al socio.
        List<BillingPeriodResponse> found = periods.findByMonthsForShare(months);
        Member member = members.findByIdForUpdate(memberId).orElseThrow(ChargeIssueService::memberNotFound);
        LocalDate today = today();

        List<Selection> selected = resolve(member, request, today);
        checkActive(member);
        // La baja del socio cierra sus inscripciones: por eso esto se mira después.
        if (selected.stream().anyMatch(s -> s.enrollment() != null && !s.enrollment().isActive(today))) {
            throw invalid("groups");
        }
        checkPeriods(months, found, member);
        checkConcepts(selected);

        List<Unit> units = units(selected, found, charges.findIssued(memberId, ids(found)));
        if (units.isEmpty()) {
            throw new ApiException(ApiProblem.of(409, "No hay ningún cargo para emitir", "NOTHING_TO_ISSUE"));
        }
        Integer billedTo = billedTo(member, today);
        checkMissing(units, billedTo);

        List<IssuedCharge> created = new ArrayList<>();
        for (Unit unit : units) {
            created.add(insert(unit, memberId, billedTo, request.dueDate(), today));
        }
        return created;
    }

    /** Los datos que se pueden revisar sin mirar la base. Devuelve los meses, ordenados. */
    private static Set<YearMonth> checkRequest(IssueRequest request) {
        List<String> fields = new ArrayList<>();
        Set<YearMonth> months = new TreeSet<>();
        if (!readMonths(request.periods(), months)) {
            fields.add("periods");
        }
        if (request.membership() == null) {
            fields.add("membership");
        }
        List<GroupSelection> groups = request.groups();
        if (groups == null
                || groups.stream().anyMatch(g -> g == null || g.enrollmentId() == null || g.conceptId() == null)
                || hasRepeated(groups.stream().map(GroupSelection::enrollmentId).toList())) {
            fields.add("groups");
        }
        List<Integer> others = request.otherConceptIds();
        if (others == null || others.stream().anyMatch(Objects::isNull) || hasRepeated(others)) {
            fields.add("otherConceptIds");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        return months;
    }

    /** Carga los meses pedidos: al menos uno y sin repetidos, que emitirían dos veces los esporádicos. */
    private static boolean readMonths(List<PeriodRequest> requested, Set<YearMonth> months) {
        if (requested == null || requested.isEmpty()) {
            return false;
        }
        for (PeriodRequest period : requested) {
            if (period == null || period.year() == null || period.month() == null
                    || period.month() < 1 || period.month() > 12 || !isValidYear(period.year())
                    || !months.add(YearMonth.of(period.year(), period.month()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasRepeated(List<?> values) {
        return new HashSet<>(values).size() < values.size();
    }

    /** Lo elegido con su concepto, siempre que le corresponda al socio: cuota, actividades y esporádicos. */
    private List<Selection> resolve(Member member, IssueRequest request, LocalDate today) {
        List<Selection> selected = new ArrayList<>();
        if (request.membership()) {
            selected.add(new Selection(concepts.findMembership(member.getCategory().getId(), today)
                    .orElseThrow(() -> invalid("membership")), null));
        }
        if (!request.groups().isEmpty()) {
            Map<Long, MemberEnrollment> enrollments = charges.findEnrollments(member.getId()).stream()
                    .collect(Collectors.toMap(MemberEnrollment::id, enrollment -> enrollment));
            for (GroupSelection group : request.groups()) {
                MemberEnrollment enrollment = enrollments.get(group.enrollmentId());
                if (enrollment == null) {
                    throw invalid("groups");
                }
                selected.add(new Selection(concepts.findById(group.conceptId(), today)
                        .filter(concept -> concept.chargeType() == ChargeType.ACTIVITY)
                        .filter(concept -> concept.group().id().equals(enrollment.group().id()))
                        .orElseThrow(() -> invalid("groups")), enrollment));
            }
        }
        for (Integer conceptId : request.otherConceptIds()) {
            selected.add(new Selection(concepts.findById(conceptId, today)
                    .filter(concept -> concept.chargeType() == ChargeType.OTHER)
                    .orElseThrow(() -> invalid("otherConceptIds")), null));
        }
        return selected;
    }

    private static void checkConcepts(List<Selection> selected) {
        for (Selection selection : selected) {
            if (!selection.concept().isActive()) {
                throw conceptProblem("El concepto está desactivado", "CONCEPT_INACTIVE", selection.concept());
            }
        }
        for (Selection selection : selected) {
            ConceptResponse concept = selection.concept();
            if (concept.currentPrice() != null && concept.currentPrice().signum() == 0) {
                throw conceptProblem("El precio vigente del concepto es cero", "ZERO_PRICE", concept);
            }
        }
    }

    /**
     * Un cargo por mes y por concepto elegido, sin lo que no corresponde emitir
     * en cada mes. Lo que se va a emitir se anota en {@code issued}: dos
     * inscripciones al mismo grupo no dan dos cargos.
     */
    private static List<Unit> units(List<Selection> selected, List<BillingPeriodResponse> periods,
                                    Set<Issued> issued) {
        List<Unit> units = new ArrayList<>();
        for (BillingPeriodResponse period : periods) {
            for (Selection selection : selected) {
                boolean available = switch (selection.concept().chargeType()) {
                    case MEMBERSHIP -> issued.add(new Issued(period.id(), null));
                    case ACTIVITY -> unavailableReason(selection.enrollment(), period, issued) == null
                            && issued.add(new Issued(period.id(), selection.enrollment().group().id()));
                    case OTHER -> true;
                };
                if (available) {
                    units.add(new Unit(period, selection));
                }
            }
        }
        return units;
    }

    /** El socio o, si hoy es menor, su responsable primario; {@code null} si no lo tiene. */
    private Integer billedTo(Member member, LocalDate today) {
        if (!MemberRegistrationService.isMinor(member.getPerson().getBirthDate(), today)) {
            return member.getPerson().getId();
        }
        return memberCharges.primaryGuardian(member.getId()).map(BilledTo::id).orElse(null);
    }

    /** Informa todo lo que falta, no solo lo primero. */
    private void checkMissing(List<Unit> units, Integer billedTo) {
        List<ConceptResponse> billed = units.stream().map(unit -> unit.selection().concept()).distinct().toList();
        Set<Integer> usableAccounts = charges.findUsableAccounts(billed.stream()
                .filter(concept -> concept.account() != null)
                .map(concept -> concept.account().id())
                .collect(Collectors.toSet()));
        List<MissingData> missing = new ArrayList<>();
        for (ConceptResponse concept : billed) {
            if (concept.currentPrice() == null) {
                missing.add(new MissingData(MissingReason.NO_PRICE, concept.id()));
            }
            if (concept.account() == null || !usableAccounts.contains(concept.account().id())) {
                missing.add(new MissingData(MissingReason.NO_ACCOUNT, concept.id()));
            }
        }
        if (billedTo == null) {
            missing.add(new MissingData(MissingReason.NO_GUARDIAN, null));
        }
        if (!missing.isEmpty()) {
            throw new ApiException(new ApiProblem(409, "Faltan datos para facturar", "MISSING_BILLING_DATA",
                    Map.of("missing", missing)));
        }
    }

    private IssuedCharge insert(Unit unit, Integer memberId, Integer billedTo, LocalDate requestedDueDate,
                                LocalDate today) {
        BillingPeriodResponse period = unit.period();
        ConceptResponse concept = unit.selection().concept();
        MemberEnrollment enrollment = unit.selection().enrollment();
        Long enrollmentId = enrollment == null ? null : enrollment.id();
        LocalDate ownDueDate = isPastDue(period, today) ? requestedDueDate : null;
        String description = ChargeDescriptions.of(concept, month(period));
        long id = charges.insert(new NewCharge(period.id(), memberId, billedTo, concept.chargeType(), enrollmentId,
                concept.id(), description, concept.currentPrice(), concept.account().id(), ownDueDate));
        return new IssuedCharge(id, period.year(), period.month(), concept.chargeType(), enrollmentId, concept.id(),
                description, concept.currentPrice(), concept.account().id(), billedTo,
                ownDueDate == null ? period.dueDate() : ownDueDate, ChargeStatus.PENDING);
    }

    // ---- Reglas compartidas --------------------------------------------------

    private static Set<YearMonth> parseMonths(List<String> requested) {
        Set<YearMonth> months = new TreeSet<>();
        for (String text : requested == null ? List.<String>of() : requested) {
            YearMonth month;
            try {
                month = YearMonth.parse(text.strip());
            } catch (DateTimeException exception) {
                throw invalid("periods");
            }
            if (!isValidYear(month.getYear())) {
                throw invalid("periods");
            }
            months.add(month);
        }
        return months;
    }

    private static boolean isValidYear(int year) {
        return year >= MIN_YEAR && year <= MAX_YEAR;
    }

    private static void checkActive(Member member) {
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new ApiException(ApiProblem.of(409, "El socio está dado de baja", "MEMBER_INACTIVE"));
        }
    }

    /** Todos los meses tienen que existir y ninguno ser anterior al del ingreso del socio. */
    private static void checkPeriods(Set<YearMonth> months, List<BillingPeriodResponse> found, Member member) {
        Set<YearMonth> existing = found.stream().map(ChargeIssueService::month).collect(Collectors.toSet());
        for (YearMonth month : months) {
            if (!existing.contains(month)) {
                throw new ApiException(new ApiProblem(409, "El año todavía no está abierto", "YEAR_NOT_OPEN",
                        Map.of("year", month.getYear())));
            }
        }
        YearMonth joined = YearMonth.from(member.getJoinedOn());
        if (months.stream().anyMatch(month -> month.isBefore(joined))) {
            throw new ApiException(new ApiProblem(409, "El mes es anterior al ingreso del socio al club",
                    "BEFORE_MEMBER_JOINED", Map.of("joinedOn", member.getJoinedOn())));
        }
    }

    /** El que vence hoy todavía no venció. */
    private static boolean isPastDue(BillingPeriodResponse period, LocalDate today) {
        return period.dueDate().isBefore(today);
    }

    private static YearMonth month(BillingPeriodResponse period) {
        return YearMonth.of(period.year(), period.month());
    }

    private static List<Integer> ids(List<BillingPeriodResponse> periods) {
        return periods.stream().map(BillingPeriodResponse::id).toList();
    }

    private static ApiException memberNotFound() {
        return new ApiException(ApiProblem.of(404, "El socio no existe", "MEMBER_NOT_FOUND"));
    }

    private static ApiException invalid(String field) {
        return new ApiException(ApiExceptionHandler.validationError(List.of(field)));
    }

    private static ApiException conceptProblem(String title, String code, ConceptResponse concept) {
        return new ApiException(new ApiProblem(409, title, code, Map.of("conceptId", concept.id())));
    }

    /** Hoy en Argentina: el reloj de la aplicación está en la zona del club. */
    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** @param enrollment {@code null} si no es de una actividad */
    private record Selection(ConceptResponse concept, MemberEnrollment enrollment) {
    }

    /** Un cargo a emitir. */
    private record Unit(BillingPeriodResponse period, Selection selection) {
    }
}
