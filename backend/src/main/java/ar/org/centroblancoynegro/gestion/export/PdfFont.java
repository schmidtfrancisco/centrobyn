package ar.org.centroblancoynegro.gestion.export;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Una tipografía incrustada en un PDF, con lo necesario para medir y partir textos. */
public final class PdfFont {

    private final PDType0Font font;
    /** Ancho de cada carácter para un tamaño de 1; sin valor si la tipografía no lo tiene. */
    private final Map<Integer, Float> widths = new HashMap<>();

    public PdfFont(PDDocument document, String resource) throws IOException {
        try (InputStream in = new ClassPathResource(resource).getInputStream()) {
            this.font = PDType0Font.load(document, in, true);
        }
    }

    public PDType0Font font() {
        return font;
    }

    /**
     * El texto tal como se puede escribir: tildes en un solo carácter, espacios
     * comunes y {@code ?} en lugar de lo que la tipografía no tiene (un emoji,
     * por ejemplo), que si no haría fallar todo el archivo.
     */
    public String printable(String text) {
        StringBuilder result = new StringBuilder();
        Normalizer.normalize(text, Normalizer.Form.NFC).codePoints().forEach(c -> {
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                result.append(' ');
            } else if (!Character.isISOControl(c)) {
                result.appendCodePoint(width(c) == null ? '?' : c);
            }
        });
        return result.toString();
    }

    /** El ancho de un texto ya pasado por {@link #printable}. */
    public float width(String text, float size) {
        float total = 0;
        for (int c : text.codePoints().toArray()) {
            total += width(c);
        }
        return total * size;
    }

    /** Parte el texto en renglones de hasta {@code maxWidth}; corta una palabra solo si no entra sola. */
    public List<String> wrap(String text, float size, float maxWidth) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : printable(text).strip().split(" +")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (width(candidate, size) <= maxWidth) {
                line = candidate;
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line);
            }
            line = "";
            for (int c : word.codePoints().toArray()) {
                String next = line + Character.toString(c);
                if (!line.isEmpty() && width(next, size) > maxWidth) {
                    lines.add(line);
                    next = Character.toString(c);
                }
                line = next;
            }
        }
        lines.add(line);
        return lines;
    }

    private Float width(int codePoint) {
        return widths.computeIfAbsent(codePoint, c -> {
            try {
                return font.getStringWidth(Character.toString(c)) / 1000;
            } catch (IllegalArgumentException e) {
                return null;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }
}
