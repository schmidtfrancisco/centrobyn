package ar.org.centroblancoynegro.gestion.enrollments;

import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.util.MultiValueMap;

import java.util.List;

/**
 * El parámetro {@code includeClosed} de los listados de inscripciones: sin él,
 * solo las vigentes; sin valor o con {@code true}, también las cerradas.
 */
final class IncludeClosedParam {

    private static final String NAME = "includeClosed";

    private IncludeClosedParam() {
    }

    /**
     * Se mira si el parámetro está, no solo su valor: Spring trata un valor
     * vacío como si faltara.
     */
    static boolean read(MultiValueMap<String, String> params) {
        if (!params.containsKey(NAME)) {
            return false;
        }
        String value = params.getFirst(NAME);
        return switch (value == null ? "" : value.trim().toLowerCase()) {
            case "", "true" -> true;
            case "false" -> false;
            default -> throw new ApiException(ApiExceptionHandler.validationError(List.of(NAME)));
        };
    }
}
