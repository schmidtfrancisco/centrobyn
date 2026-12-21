package ar.org.centroblancoynegro.gestion.export;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** Un archivo exportado, listo para descargar. */
public record ExportedFile(String name, MediaType contentType, byte[] content) {

    /** La respuesta que lo descarga con su nombre. */
    public ResponseEntity<byte[]> toResponse() {
        return ResponseEntity.ok()
                .contentType(contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name).build().toString())
                .body(content);
    }
}
