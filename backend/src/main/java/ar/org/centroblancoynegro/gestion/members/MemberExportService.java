package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.auth.AuthenticatedUser;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsRepository;
import ar.org.centroblancoynegro.gestion.config.ClockConfig;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategory;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryRepository;
import ar.org.centroblancoynegro.gestion.members.MemberPdfWriter.AppliedFilter;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Exporta a PDF o Excel los socios que coinciden con los filtros del listado (US-11). */
@Service
public class MemberExportService {

    private final MemberListService list;
    private final MemberQueryRepository queries;
    private final MemberCategoryRepository categories;
    private final ClubSettingsRepository clubSettings;
    private final Clock clock;

    public MemberExportService(MemberListService list, MemberQueryRepository queries,
                               MemberCategoryRepository categories, ClubSettingsRepository clubSettings,
                               Clock clock) {
        this.list = list;
        this.queries = queries;
        this.categories = categories;
        this.clubSettings = clubSettings;
        this.clock = clock;
    }

    public record ExportedFile(String name, MediaType contentType, byte[] content) {
    }

    /**
     * Sin transacción a propósito: los socios salen de una sola consulta, y
     * armar el archivo no tiene que retener una conexión a la base.
     */
    public ExportedFile export(String format, String search, String status, Integer categoryId, String sort,
                               String direction, AuthenticatedUser user) {
        List<String> fields = new ArrayList<>();
        Optional<MemberExportFormat> parsedFormat = MemberExportFormat.fromParam(format);
        if (parsedFormat.isEmpty()) {
            fields.add("format");
        }
        MemberSearch criteria = list.criteria(search, status, categoryId, sort, direction, fields);
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }

        List<MemberExportRow> rows = queries.findAll(criteria);
        if (rows.isEmpty()) {
            throw new ApiException(ApiProblem.of(409, "No hay socios para exportar", "NOTHING_TO_EXPORT"));
        }

        MemberExportFormat type = parsedFormat.orElseThrow();
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(ClockConfig.CLUB_ZONE));
        String name = "socios-" + now.format(DateTimeFormatter.ISO_LOCAL_DATE) + "." + type.extension();
        byte[] content = switch (type) {
            case XLSX -> MemberExcelWriter.write(rows);
            case PDF -> MemberPdfWriter.write(new MemberPdfWriter.Heading(name, clubSettings.find().clubName(),
                    now, user.getLastName() + ", " + user.getFirstName(), filters(criteria)), rows);
        };
        return new ExportedFile(name, type.contentType(), content);
    }

    /** Los filtros aplicados, como los nombra la pantalla. */
    private List<AppliedFilter> filters(MemberSearch criteria) {
        List<AppliedFilter> filters = new ArrayList<>();
        if (criteria.text() != null && !criteria.text().isBlank()) {
            filters.add(new AppliedFilter("Búsqueda", "«" + criteria.text().strip() + "»"));
        }
        filters.add(new AppliedFilter("Estado", MemberExportRow.statusLabel(criteria.status())));
        String category = criteria.categoryId() == null ? "Todas"
                : categories.findById(criteria.categoryId()).map(MemberCategory::getName).orElse("");
        filters.add(new AppliedFilter("Categoría", category));
        filters.add(new AppliedFilter("Orden", order(criteria)));
        return filters;
    }

    private static String order(MemberSearch criteria) {
        String text = criteria.descending() ? " (Z → A)" : " (A → Z)";
        String number = criteria.descending() ? " (mayor a menor)" : " (menor a mayor)";
        return switch (criteria.sort()) {
            case NAME -> "Apellido y nombre" + text;
            case CATEGORY -> "Categoría" + text;
            case STATUS -> "Estado" + text;
            case MEMBER_NUMBER -> "N° de socio" + number;
            case DOCUMENT_NUMBER -> "DNI" + number;
        };
    }
}
