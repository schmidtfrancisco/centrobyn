package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryRepository;
import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberPage;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Listado de socios con búsqueda, filtros, orden y paginado (US-2). */
@Service
public class MemberListService {

    public static final int DEFAULT_PAGE_SIZE = 25;
    private static final Set<Integer> PAGE_SIZES = Set.of(25, 50, 100);

    private final MemberQueryRepository queries;
    private final MemberCategoryRepository categories;

    public MemberListService(MemberQueryRepository queries, MemberCategoryRepository categories) {
        this.queries = queries;
        this.categories = categories;
    }

    /**
     * Sin estado, solo los activos; {@code ALL} trae activos e inactivos. Sin
     * orden, por apellido y nombre ascendente.
     */
    @Transactional(readOnly = true)
    public MemberPage find(String search, String status, Integer categoryId, String sort, String direction,
                           int page, int size) {
        List<String> fields = new ArrayList<>();
        MemberSearch criteria = criteria(search, status, categoryId, sort, direction, fields);
        if (page < 0) {
            fields.add("page");
        }
        if (!PAGE_SIZES.contains(size)) {
            fields.add("size");
        }
        if (!fields.isEmpty()) {
            throw new ApiException(ApiExceptionHandler.validationError(fields));
        }
        return new MemberPage(queries.find(criteria, page, size), page, size, queries.count(criteria));
    }

    /**
     * Valida la búsqueda, los filtros y el orden, que son los mismos para el
     * listado y para la exportación (US-11). Los parámetros inválidos se agregan
     * a {@code fields}; si hay alguno, devuelve {@code null}.
     */
    MemberSearch criteria(String search, String status, Integer categoryId, String sort, String direction,
                          List<String> fields) {
        int errors = fields.size();
        Optional<MemberStatus> statusFilter = Optional.empty();
        boolean allStatuses = false;
        if (status == null || status.isBlank()) {
            statusFilter = Optional.of(MemberStatus.ACTIVE);
        } else if (status.equals("ALL")) {
            allStatuses = true;
        } else {
            statusFilter = parseStatus(status);
            if (statusFilter.isEmpty()) {
                fields.add("status");
            }
        }
        if (categoryId != null && !categories.existsById(categoryId)) {
            fields.add("categoryId");
        }
        Optional<MemberSort> sortColumn = sort == null || sort.isBlank()
                ? Optional.of(MemberSort.NAME) : MemberSort.fromParam(sort);
        if (sortColumn.isEmpty()) {
            fields.add("sort");
        }
        boolean descending = "desc".equals(direction);
        if (direction != null && !direction.isBlank() && !descending && !"asc".equals(direction)) {
            fields.add("direction");
        }
        if (fields.size() > errors) {
            return null;
        }
        return new MemberSearch(search, allStatuses ? null : statusFilter.orElseThrow(),
                categoryId, sortColumn.orElseThrow(), descending);
    }

    private static Optional<MemberStatus> parseStatus(String value) {
        try {
            return Optional.of(MemberStatus.valueOf(value));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
