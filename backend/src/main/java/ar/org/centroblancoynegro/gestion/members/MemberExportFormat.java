package ar.org.centroblancoynegro.gestion.members;

import org.springframework.http.MediaType;

import java.util.Arrays;
import java.util.Optional;

/** Formatos en los que se exporta el listado de socios (US-11). */
enum MemberExportFormat {
    PDF("pdf", "application/pdf"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final String extension;
    private final MediaType contentType;

    MemberExportFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = MediaType.parseMediaType(contentType);
    }

    /** También es el valor de {@code format} en la dirección. */
    String extension() {
        return extension;
    }

    MediaType contentType() {
        return contentType;
    }

    static Optional<MemberExportFormat> fromParam(String value) {
        return Arrays.stream(values()).filter(format -> format.extension.equals(value)).findFirst();
    }
}
