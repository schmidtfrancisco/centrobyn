package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.export.PdfFont;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.util.Matrix;
import org.springframework.core.io.ClassPathResource;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.NumberFormat;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * El listado de socios en PDF (US-11), en A4 apaisado. La primera página lleva
 * el encabezado del club y los filtros aplicados; todas, los títulos de la
 * tabla y el número de página.
 *
 * <p>Las medidas son las del diseño, en píxeles (1 px = 0,75 pt) y desde arriba.
 * Un dato que no entra en su columna sigue en otro renglón: nunca se recorta.
 */
final class MemberPdfWriter {

    /** @param generatedAt fecha y hora de generación, en la zona del club */
    record Heading(String fileName, String clubName, ZonedDateTime generatedAt, String generatedBy,
                   List<AppliedFilter> filters) {
    }

    record AppliedFilter(String label, String value) {
    }

    private record Column(float width, boolean right) {
    }

    /** Los renglones de cada celda; una celda vacía no tiene ninguno. */
    private record TableRow(List<List<String>> cells, float height) {
    }

    private static final String RESOURCES = "export/";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/uuuu, HH:mm");
    private static final Locale LOCALE = Locale.forLanguageTag("es-AR");

    // neutral-900, 700, 600, 500, 300, 200 y 100 del sistema de diseño.
    private static final Color TEXT = new Color(0x171717);
    private static final Color TEXT_SOFT = new Color(0x404040);
    private static final Color CLUB = new Color(0x525252);
    private static final Color FOOTER = new Color(0x737373);
    private static final Color LINE_STRONG = new Color(0xD4D4D4);
    private static final Color LINE = new Color(0xE5E5E5);
    private static final Color HEADER_FILL = new Color(0xF5F5F5);

    private static final float SCALE = 0.75f;
    private static final float PAGE_WIDTH = PDRectangle.A4.getHeight() / SCALE;
    private static final float PAGE_HEIGHT = PDRectangle.A4.getWidth() / SCALE;
    private static final float LEFT = 48;
    private static final float RIGHT = PAGE_WIDTH - LEFT;
    private static final float TOP = 40;
    private static final float FOOTER_TOP = PAGE_HEIGHT - 28 - 14;
    private static final float TABLE_BOTTOM = FOOTER_TOP - 10;

    private static final float LOGO = 44;
    private static final float SMALL = 10.5f;
    private static final float SMALL_LINE = 14;
    private static final float CELL_PADDING_X = 8;
    private static final float CELL_PADDING_Y = 6;
    private static final float COLUMN_GAP = 10;
    private static final float TABLE_HEADER_SIZE = 9.5f;
    private static final float TABLE_HEADER_HEIGHT = 28;

    /** En el orden de {@link MemberExportRow#HEADERS}; el correo ocupa lo que sobra. */
    private static final List<Column> COLUMNS = columns();

    private final PDDocument document;
    private final Heading heading;
    private final PdfFont regular;
    private final PdfFont semibold;
    private PDPageContentStream content;

    private MemberPdfWriter(PDDocument document, Heading heading) throws IOException {
        this.document = document;
        this.heading = heading;
        this.regular = new PdfFont(document, RESOURCES + "Inter-Regular.ttf");
        this.semibold = new PdfFont(document, RESOURCES + "Inter-SemiBold.ttf");
    }

    static byte[] write(Heading heading, List<MemberExportRow> rows) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            document.getDocumentInformation().setTitle("Listado de socios");
            document.getDocumentCatalog().setLanguage(LOCALE.toLanguageTag());
            new MemberPdfWriter(document, heading).render(rows);
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Column> columns() {
        float[] widths = {74, 186, 92, 112, 52, 84, 0, 106};
        float rest = RIGHT - LEFT - 2 * CELL_PADDING_X - COLUMN_GAP * (widths.length - 1);
        for (float width : widths) {
            rest -= width;
        }
        List<Column> columns = new ArrayList<>();
        for (int i = 0; i < widths.length; i++) {
            columns.add(new Column(widths[i] == 0 ? rest : widths[i], i == 0 || i == 2));
        }
        return List.copyOf(columns);
    }

    // ---- Páginas ---------------------------------------------------------------

    private void render(List<MemberExportRow> rows) throws IOException {
        List<PDPageContentStream> pages = new ArrayList<>();
        try {
            float y = newPage(pages, rows.size());
            for (MemberExportRow member : rows) {
                TableRow row = tableRow(member);
                if (y + row.height() > TABLE_BOTTOM) {
                    y = newPage(pages, rows.size());
                }
                drawRow(row, y);
                y += row.height();
            }
            // El total de páginas se sabe recién al final: los pies van con todas ya armadas.
            for (int i = 0; i < pages.size(); i++) {
                content = pages.get(i);
                drawFooter(i + 1, pages.size());
            }
        } finally {
            for (PDPageContentStream page : pages) {
                page.close();
            }
        }
    }

    /** Agrega una página con su encabezado y los títulos de la tabla; devuelve dónde empieza la primera fila. */
    private float newPage(List<PDPageContentStream> pages, int total) throws IOException {
        PDPage page = new PDPage(new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth()));
        document.addPage(page);
        content = new PDPageContentStream(document, page);
        pages.add(content);
        content.transform(Matrix.getScaleInstance(SCALE, SCALE));
        return drawTableHeader(pages.size() == 1 ? drawFirstHeader(total) : drawNextHeader());
    }

    private String generated() {
        return "Generado el " + heading.generatedAt().format(DATE_TIME);
    }

    private float drawFirstHeader(int total) throws IOException {
        byte[] logo = new ClassPathResource(RESOURCES + "logo.png").getContentAsByteArray();
        content.drawImage(PDImageXObject.createFromByteArray(document, logo, "logo"),
                LEFT, PAGE_HEIGHT - TOP - LOGO, LOGO, LOGO);

        List<String> right = new ArrayList<>(
                regular.wrap(generated() + " · " + heading.generatedBy(), SMALL, 420));
        right.add(NumberFormat.getIntegerInstance(LOCALE).format(total) + (total == 1 ? " socio" : " socios"));
        float rightWidth = 0;
        float rightY = TOP;
        for (String line : right) {
            drawRight(regular, line, SMALL, TEXT_SOFT, RIGHT, rightY, SMALL_LINE);
            rightWidth = Math.max(rightWidth, regular.width(line, SMALL));
            rightY += SMALL_LINE + 3;
        }

        float x = LEFT + LOGO + 12;
        float y = TOP;
        for (String line : semibold.wrap(heading.clubName(), 11, RIGHT - rightWidth - 24 - x)) {
            draw(semibold, line, 11, CLUB, x, y, 16);
            y += 16;
        }
        draw(semibold, "Listado de socios", 20, TEXT, x, y + 2, 26);
        float bottom = Math.max(Math.max(rightY, y + 28), TOP + LOGO) + 14;
        line(bottom, 1.5f, TEXT);
        return drawFilters(bottom + 18) + 14;
    }

    /** Los filtros, uno al lado del otro mientras entren. Devuelve dónde terminan. */
    private float drawFilters(float y) throws IOException {
        float x = LEFT;
        for (AppliedFilter filter : heading.filters()) {
            String label = filter.label() + ": ";
            float labelWidth = semibold.width(label, SMALL);
            List<String> value = regular.wrap(filter.value(), SMALL, RIGHT - LEFT - labelWidth);
            float width = labelWidth + regular.width(value.getFirst(), SMALL);
            if (x > LEFT && (value.size() > 1 || x + width > RIGHT)) {
                x = LEFT;
                y += SMALL_LINE + 4;
            }
            draw(semibold, label, SMALL, TEXT, x, y, SMALL_LINE);
            draw(regular, value.getFirst(), SMALL, TEXT_SOFT, x + labelWidth, y, SMALL_LINE);
            for (String rest : value.subList(1, value.size())) {
                y += SMALL_LINE;
                draw(regular, rest, SMALL, TEXT_SOFT, x + labelWidth, y, SMALL_LINE);
            }
            x = value.size() > 1 ? RIGHT : x + width + 16;
        }
        return y + SMALL_LINE;
    }

    private float drawNextHeader() throws IOException {
        String club = semibold.printable(heading.clubName());
        draw(semibold, club, SMALL, TEXT, LEFT, TOP, SMALL_LINE);
        draw(regular, " · Listado de socios", SMALL, TEXT_SOFT, LEFT + semibold.width(club, SMALL), TOP, SMALL_LINE);
        drawRight(regular, generated(), SMALL, TEXT_SOFT, RIGHT, TOP, SMALL_LINE);
        return TOP + SMALL_LINE + 10;
    }

    private void drawFooter(int page, int pages) throws IOException {
        draw(regular, heading.fileName(), 10, FOOTER, LEFT, FOOTER_TOP, 14);
        drawRight(regular, "Página " + page + " de " + pages, 10, FOOTER, RIGHT, FOOTER_TOP, 14);
    }

    // ---- Tabla -----------------------------------------------------------------

    private float drawTableHeader(float y) throws IOException {
        content.setNonStrokingColor(HEADER_FILL);
        content.addRect(LEFT, PAGE_HEIGHT - y - TABLE_HEADER_HEIGHT, RIGHT - LEFT, TABLE_HEADER_HEIGHT);
        content.fill();
        line(y, 1, LINE_STRONG);
        line(y + TABLE_HEADER_HEIGHT, 1, LINE_STRONG);
        float x = LEFT + CELL_PADDING_X;
        for (int i = 0; i < COLUMNS.size(); i++) {
            Column column = COLUMNS.get(i);
            String title = MemberExportRow.HEADERS.get(i).toUpperCase(LOCALE);
            if (column.right()) {
                drawRight(semibold, title, TABLE_HEADER_SIZE, TEXT_SOFT, x + column.width(), y, TABLE_HEADER_HEIGHT);
            } else {
                draw(semibold, title, TABLE_HEADER_SIZE, TEXT_SOFT, x, y, TABLE_HEADER_HEIGHT);
            }
            x += column.width() + COLUMN_GAP;
        }
        return y + TABLE_HEADER_HEIGHT;
    }

    private TableRow tableRow(MemberExportRow member) {
        String[] values = {
                // Con 4 cifras como mínimo, igual que en pantalla.
                "%04d".formatted(member.member().memberNumber()),
                member.fullName(),
                member.document(true),
                member.category(),
                member.status(),
                member.joinedOn().format(DATE),
                member.email(),
                member.phone()};
        List<List<String>> cells = new ArrayList<>();
        int lines = 1;
        for (int i = 0; i < values.length; i++) {
            List<String> cell = values[i] == null ? List.of()
                    : regular.wrap(values[i], SMALL, COLUMNS.get(i).width());
            cells.add(cell);
            lines = Math.max(lines, cell.size());
        }
        return new TableRow(cells, 2 * CELL_PADDING_Y + lines * SMALL_LINE + 1);
    }

    private void drawRow(TableRow row, float y) throws IOException {
        float x = LEFT + CELL_PADDING_X;
        for (int i = 0; i < COLUMNS.size(); i++) {
            Column column = COLUMNS.get(i);
            float lineY = y + CELL_PADDING_Y;
            for (String text : row.cells().get(i)) {
                if (column.right()) {
                    drawRight(regular, text, SMALL, TEXT, x + column.width(), lineY, SMALL_LINE);
                } else {
                    draw(regular, text, SMALL, TEXT, x, lineY, SMALL_LINE);
                }
                lineY += SMALL_LINE;
            }
            x += column.width() + COLUMN_GAP;
        }
        line(y + row.height(), 1, LINE);
    }

    // ---- Dibujo ----------------------------------------------------------------

    /** Escribe un renglón centrado en la altura {@code lineHeight} que empieza en {@code y}. */
    private void draw(PdfFont font, String text, float size, Color color, float x, float y, float lineHeight)
            throws IOException {
        // Las mayúsculas de Inter miden 0,73 del tamaño: con la mitad quedan centradas.
        float baseline = y + lineHeight / 2 + size * 0.364f;
        content.beginText();
        content.setFont(font.font(), size);
        content.setNonStrokingColor(color);
        content.newLineAtOffset(x, PAGE_HEIGHT - baseline);
        content.showText(text);
        content.endText();
    }

    private void drawRight(PdfFont font, String text, float size, Color color, float right, float y,
                           float lineHeight) throws IOException {
        draw(font, text, size, color, right - font.width(text, size), y, lineHeight);
    }

    private void line(float y, float thickness, Color color) throws IOException {
        content.setStrokingColor(color);
        content.setLineWidth(thickness);
        content.moveTo(LEFT, PAGE_HEIGHT - y);
        content.lineTo(RIGHT, PAGE_HEIGHT - y);
        content.stroke();
    }
}
