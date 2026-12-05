package ar.org.centroblancoynegro.gestion.clubsettings;

import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.CategorySummary;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.ClubSettingsRequest;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.ClubSettingsResponse;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.ConceptSummary;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.ReceiptBookRequest;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.ReceiptBookResponse;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.ReceiptBooksRequest;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsDtos.ReceiptBooksResponse;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository.Category;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository.Concept;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository.IssuedBooks;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository.Settings;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Configuración general del club (US-99): una sola fila, que solo se edita.
 *
 * <p>Lo que no toca: los períodos ya creados conservan su vencimiento, los
 * cargos de inscripción ya emitidos conservan su concepto, y el estado de los
 * socios y los candidatos a baja se calculan siempre con el valor vigente.
 */
@Service
public class ClubSettingsService {

    private static final int CLUB_NAME_MAX = 120;
    private static final int GRACE_MIN = 0;
    private static final int GRACE_MAX = 90;
    private static final int DUE_DAY_MIN = 1;
    private static final int DUE_DAY_MAX = 28;
    /** La columna es {@code smallint}. */
    private static final int MOROSITY_MAX = Short.MAX_VALUE;
    private static final String OTHER = "OTHER";

    private final ClubSettingsRepository repository;
    private final Clock clock;

    public ClubSettingsService(ClubSettingsRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ClubSettingsResponse get() {
        return toResponse(repository.find());
    }

    /**
     * En este orden: datos faltantes o inválidos, categoría de socio pleno,
     * concepto de inscripción y talonarios. La categoría y el concepto se
     * validan solo si cambian.
     *
     * <p>El bloqueo de los talonarios se verifica con la fila bloqueada, dentro
     * de la transacción que guarda: si no, se podría emitir el primer recibo
     * entre que el administrador abre la pantalla y confirma.
     */
    @Transactional
    public ClubSettingsResponse update(ClubSettingsRequest request) {
        Settings current = repository.findForUpdate();
        ReceiptBooksRequest books = request.receiptBooks() == null
                ? new ReceiptBooksRequest(null, null, null) : request.receiptBooks();
        Integer deskFirst = firstNumber(books.desk());
        Integer collectorFirst = firstNumber(books.collector());
        Integer incomeFirst = firstNumber(books.income());

        String clubName = request.clubName() == null ? null : request.clubName().strip();
        boolean categoryChanges = !Objects.equals(request.fullMemberCategoryId(), current.fullMemberCategoryId());
        boolean conceptChanges = !Objects.equals(request.enrollmentConceptId(), current.enrollmentConceptId());
        Category category = categoryChanges && request.fullMemberCategoryId() != null
                ? repository.findCategory(request.fullMemberCategoryId()).orElse(null) : null;
        Concept concept = conceptChanges && request.enrollmentConceptId() != null
                ? repository.findConcept(request.enrollmentConceptId(), today()).orElse(null) : null;

        List<String> fields = new ArrayList<>();
        if (clubName == null || clubName.isEmpty() || clubName.length() > CLUB_NAME_MAX) {
            fields.add("clubName");
        }
        Integer grace = request.gracePeriodDays();
        boolean graceValid = grace != null && grace >= GRACE_MIN && grace <= GRACE_MAX;
        if (!graceValid) {
            fields.add("gracePeriodDays");
        }
        Integer dueDay = request.paymentDueDay();
        if (dueDay == null || dueDay < DUE_DAY_MIN || dueDay > DUE_DAY_MAX) {
            fields.add("paymentDueDay");
        }
        Integer morosity = request.morosityProlongedDays();
        if (morosity == null || morosity > MOROSITY_MAX || (graceValid && morosity <= grace)
                || (!graceValid && morosity <= GRACE_MIN)) {
            fields.add("morosityProlongedDays");
        }
        // No se puede vaciar lo que ya estaba configurado, y lo elegido tiene que existir.
        if (categoryChanges && category == null) {
            fields.add("fullMemberCategoryId");
        }
        if (conceptChanges && concept == null) {
            fields.add("enrollmentConceptId");
        }
        checkFirstNumber(deskFirst, "receiptBooks.desk.firstNumber", fields);
        checkFirstNumber(collectorFirst, "receiptBooks.collector.firstNumber", fields);
        checkFirstNumber(incomeFirst, "receiptBooks.income.firstNumber", fields);
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        if (category != null) {
            checkCategory(category, current);
        }
        if (concept != null) {
            checkConcept(concept);
        }

        IssuedBooks issued = repository.issuedBooks();
        long lastDesk = nextLast(current.lastDeskReceipt(), deskFirst, issued.desk(), "DESK");
        long lastCollector = nextLast(current.lastCollectorReceipt(), collectorFirst, issued.collector(),
                "COLLECTOR");
        long lastIncome = nextLast(current.lastIncomeReceipt(), incomeFirst, issued.income(), "INCOME");

        Settings updated = new Settings(clubName, grace, dueDay, morosity,
                request.fullMemberCategoryId(), request.enrollmentConceptId(), lastDesk, lastCollector, lastIncome);
        repository.update(updated);
        return toResponse(updated, issued);
    }

    // ---- Validaciones --------------------------------------------------------

    private static Integer firstNumber(ReceiptBookRequest book) {
        return book == null ? null : book.firstNumber();
    }

    private static void checkFirstNumber(Integer firstNumber, String field, List<String> fields) {
        if (firstNumber != null && firstNumber < 1) {
            fields.add(field);
        }
    }

    /**
     * Con grupos creados, la categoría configurada no se cambia: sus tarifas de
     * socio pleno dependen de ella. Si todavía no había ninguna, se puede elegir.
     */
    private void checkCategory(Category category, Settings current) {
        if (current.fullMemberCategoryId() != null && repository.hasGroups()) {
            throw new ApiException(ApiProblem.of(409,
                    "La categoría de socio pleno no se puede cambiar porque ya hay grupos",
                    "FULL_MEMBER_CATEGORY_LOCKED"));
        }
        if (!category.active()) {
            throw new ApiException(ApiProblem.of(409, "La categoría está desactivada", "CATEGORY_INACTIVE"));
        }
    }

    /** Solo conceptos esporádicos ({@code OTHER}) y activos. */
    private static void checkConcept(Concept concept) {
        String reason = !OTHER.equals(concept.chargeType()) ? "NOT_OTHER" : !concept.active() ? "INACTIVE" : null;
        if (reason != null) {
            throw new ApiException(new ApiProblem(409, "El concepto no se puede usar como inscripción",
                    "INVALID_ENROLLMENT_CONCEPT", Map.of("reason", reason)));
        }
    }

    /**
     * El último número emitido que queda guardado. La pantalla pide el primer
     * recibo, así que se guarda el anterior. Un talonario que ya emitió recibos
     * no se cambia; mandar su próximo número tal como está no es un cambio.
     */
    private static long nextLast(long last, Integer firstNumber, boolean issued, String book) {
        if (firstNumber == null || firstNumber == last + 1) {
            return last;
        }
        if (issued) {
            throw new ApiException(new ApiProblem(409, "El talonario ya emitió recibos y no se puede cambiar",
                    "RECEIPT_BOOK_LOCKED", Map.of("book", book)));
        }
        return firstNumber - 1L;
    }

    // ---- Respuesta -----------------------------------------------------------

    private ClubSettingsResponse toResponse(Settings settings) {
        return toResponse(settings, repository.issuedBooks());
    }

    private ClubSettingsResponse toResponse(Settings settings, IssuedBooks issued) {
        CategorySummary category = settings.fullMemberCategoryId() == null ? null
                : repository.findCategory(settings.fullMemberCategoryId())
                        .map(c -> new CategorySummary(c.id(), c.name(), c.active()))
                        .orElse(null);
        ConceptSummary concept = settings.enrollmentConceptId() == null ? null
                : repository.findConcept(settings.enrollmentConceptId(), today())
                        .map(c -> new ConceptSummary(c.id(), c.name(), c.active(), c.hasAccount(), c.amount()))
                        .orElse(null);
        return new ClubSettingsResponse(
                settings.clubName(),
                settings.gracePeriodDays(),
                settings.paymentDueDay(),
                settings.morosityProlongedDays(),
                category,
                concept,
                repository.hasGroups(),
                new ReceiptBooksResponse(
                        new ReceiptBookResponse(settings.lastDeskReceipt() + 1, issued.desk()),
                        new ReceiptBookResponse(settings.lastCollectorReceipt() + 1, issued.collector()),
                        new ReceiptBookResponse(settings.lastIncomeReceipt() + 1, issued.income())));
    }

    /** Hoy en Argentina: el reloj de la aplicación está en la zona del club. */
    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
