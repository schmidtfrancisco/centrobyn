package ar.org.centroblancoynegro.gestion.export;

import org.springframework.http.MediaType;

import java.util.Arrays;
import java.util.Optional;

/** Formatos en los que se exportan los listados (US-11) y los reportes contables (US-110). */
public enum ExportFormat {
    PDF("pdf", "application/pdf"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final String extension;
    private final MediaType contentType;

    ExportFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = MediaType.parseMediaType(contentType);
    }

    /** También es el valor de {@code format} en la dirección. */
    public String extension() {
        return extension;
    }

    public MediaType contentType() {
        return contentType;
    }

    /** Vacío si el valor no es {@code pdf} ni {@code xlsx} (en minúsculas) o si falta. */
    public static Optional<ExportFormat> fromParam(String value) {
        return Arrays.stream(values()).filter(format -> format.extension.equals(value)).findFirst();
    }
}
