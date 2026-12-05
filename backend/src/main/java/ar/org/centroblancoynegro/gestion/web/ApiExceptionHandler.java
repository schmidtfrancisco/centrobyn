package ar.org.centroblancoynegro.gestion.web;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.JacksonException;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Traduce las excepciones de los controladores a Problem Details. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final MediaType PROBLEM_JSON = MediaType.parseMediaType(ApiProblem.MEDIA_TYPE);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiProblem> handle(ApiException exception) {
        return toResponse(exception.getProblem());
    }

    /**
     * Cuerpo ilegible: JSON mal formado o un valor del tipo equivocado (por
     * ejemplo, un tipo de cuenta que no existe). Si se sabe qué campo falló,
     * se informa en {@code details.fields}; un campo anidado va con su ruta
     * separada por puntos ({@code person.birthDate}).
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiProblem> handle(HttpMessageNotReadableException exception) {
        String path = exception.getCause() instanceof JacksonException jackson
                ? jackson.getPath().stream()
                        .map(JacksonException.Reference::getPropertyName)
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining("."))
                : "";
        List<String> fields = path.isEmpty() ? List.of() : List.of(path);
        return toResponse(validationError(fields));
    }

    /** Un parámetro de la dirección con un valor del tipo equivocado (por ejemplo, {@code page=abc}). */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiProblem> handle(MethodArgumentTypeMismatchException exception) {
        return toResponse(validationError(List.of(exception.getName())));
    }

    public static ApiProblem validationError(List<String> fields) {
        return new ApiProblem(400, "Datos inválidos", "VALIDATION_ERROR", Map.of("fields", fields));
    }

    private static ResponseEntity<ApiProblem> toResponse(ApiProblem problem) {
        return ResponseEntity.status(problem.status()).contentType(PROBLEM_JSON).body(problem);
    }
}
