package ar.org.centroblancoynegro.gestion.export;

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
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Un reporte contable en PDF (US-110), en A4, con el encabezado y el pie del listado
 * de socios (US-11): la primera página lleva el logo, el club, el nombre del reporte,
 * quién y cuándo lo generó y los filtros; las siguientes, una línea con el club y la
 * fecha. Todas, el nombre del archivo y el número de página.
 *
 * <p>El contenido son tablas: cada una con un título opcional y los títulos de sus
 * columnas, que se repiten si la tabla sigue en otra página. Las medidas son las del
 * diseño, en píxeles (1 px = 0,75 pt) y desde arriba. Un dato que no entra en su
 * columna sigue en otro renglón: nunca se recorta.
 */
public final class ReportPdf {

    /**
     * @param title       el nombre del reporte
     * @param generatedAt fecha y hora de generación, en la zona del club
     * @param generatedBy «Apellido, Nombre»
     * @param summary     una línea más debajo de «Generado el…» (como «2.431 líneas»); {@code null}, ninguna
     */
    public record Heading(String fileName, String clubName, String title, ZonedDateTime generatedAt,
                          String generatedBy, String summary, List<AppliedFilter> filters) {
    }

    public record AppliedFilter(String label, String value) {
    }

    public record SummaryGroup(String title, List<AppliedFilter> amounts) {
    }

    /**
     * Una columna: de ancho fijo ({@code width}) o, con {@code width} 0, una parte
     * ({@code share}) de lo que sobra.
     *
     * @param muted si sus datos van en gris, como los números de cuenta
     */
    public record Column(String title, float width, float share, boolean right, boolean muted) {

        public static Column fixed(String title, float width, boolean right) {
            return new Column(title, width, 0, right, false);
        }

        public static Column flexible(String title, float share) {
            return new Column(title, 0, share, false, false);
        }

        public Column inGray() {
            return new Column(title, width, share, right, true);
        }
    }

    /** Cómo se ve una fila. */
    public enum RowStyle {
        /** Un dato: texto común y una línea abajo. */
        PLAIN,
        /** Un dato en gris, por ejemplo los cobros anulados. */
        MUTED,
        /** Un saldo inicial: en negrita y una línea abajo. */
        STRONG,
        /** Un total o el saldo final: en negrita y una línea más oscura arriba. */
        TOTAL
    }

    private record Table(String title, float titleSize, List<Column> columns, float[] widths) {
    }

    private static final String RESOURCES = "export/";
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm");

    // Neutros del sistema de diseño.
    private static final Color TEXT = new Color(0x171717);
    private static final Color TEXT_SOFT = new Color(0x404040);
    private static final Color CLUB = new Color(0x525252);
    private static final Color FOOTER = new Color(0x737373);
    private static final Color MUTED = new Color(0xA3A3A3);
    private static final Color LINE_STRONG = new Color(0xD4D4D4);
    private static final Color LINE = new Color(0xE5E5E5);
    private static final Color HEADER_FILL = new Color(0xF5F5F5);

    private static final float SCALE = 0.75f;
    private static final float LEFT = 48;
    private static final float TOP = 40;
    private static final float GAP = 10;

    private static final float LOGO = 44;
    private static final float SMALL = 10.5f;
    private static final float SMALL_LINE = 14;
    private static final float CELL_PADDING_X = 8;
    private static final float CELL_PADDING_Y = 5;
    private static final float TOTAL_PADDING_Y = 6;
    private static final float COLUMN_GAP = 10;
    private static final float TABLE_HEADER_SIZE = 9.5f;
    private static final float TABLE_HEADER_HEIGHT = 26;

    private final PDDocument document;
    private final Heading heading;
    private final String emission;
    private final boolean landscape;
    private final float pageWidth;
    private final float pageHeight;
    private final float right;
    private final float footerTop;
    private final float bottom;
    private final PdfFont regular;
    private final PdfFont semibold;
    private final List<PDPageContentStream> pages = new ArrayList<>();
    private PDPageContentStream content;
    /** Dónde sigue el contenido de la página actual. */
    private float y;
    /** Dónde empieza el contenido de la página actual, debajo de su encabezado. */
    private float contentTop;
    private Table table;

    private ReportPdf(PDDocument document, Heading heading, boolean landscape, String emission) throws IOException {
        this.document = document;
        this.heading = heading;
        this.emission = emission;
        this.landscape = landscape;
        PDRectangle a4 = PDRectangle.A4;
        this.pageWidth = (landscape ? a4.getHeight() : a4.getWidth()) / SCALE;
        this.pageHeight = (landscape ? a4.getWidth() : a4.getHeight()) / SCALE;
        this.right = pageWidth - LEFT;
        this.footerTop = pageHeight - 28 - 14;
        this.bottom = footerTop - 10;
        this.regular = new PdfFont(document, RESOURCES + "Inter-Regular.ttf");
        this.semibold = new PdfFont(document, RESOURCES + "Inter-SemiBold.ttf");
    }

    /** Lo que se escribe en el documento; arranca con la primera página ya puesta. */
    public interface Content {
        void write(ReportPdf pdf) throws IOException;
    }

    /**
     * Arma el documento: {@code content} agrega las tablas, y después se ponen los pies.
     *
     * @param landscape A4 apaisado; si no, vertical
     */
    public static byte[] write(Heading heading, boolean landscape, Content content) {
        return write(heading, landscape, "Generado el " + heading.generatedAt().format(DATE_TIME), content);
    }

    public static byte[] write(Heading heading, boolean landscape, String emission, Content content) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            document.getDocumentInformation().setTitle(heading.title());
            document.getDocumentCatalog().setLanguage(ExportText.LOCALE.toLanguageTag());
            ReportPdf pdf = new ReportPdf(document, heading, landscape, emission);
            try {
                pdf.newPage();
                content.write(pdf);
                pdf.drawFooters();
            } finally {
                pdf.closePages();
            }
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---- Lo que usan los reportes ------------------------------------------------

    /**
     * Empieza una tabla, con su título si tiene. El título y los de las columnas no
     * quedan solos al pie de una página: van con la primera fila.
     *
     * @param title     {@code null}, sin título
     * @param bigTitle  el título grande, como el nombre de una cuenta; si no, chico y en mayúsculas
     */
    public void table(String title, boolean bigTitle, List<Column> columns) throws IOException {
        table = new Table(title, bigTitle ? 15 : 11, columns, widths(columns));
        float needed = titleHeight() + TABLE_HEADER_HEIGHT + 2 * CELL_PADDING_Y + SMALL_LINE + 1;
        if (y + needed > bottom) {
            newPage();
        }
        drawTableTitle(false);
        drawTableHeader();
    }

    /** Una fila con un dato por columna; {@code null} es una celda vacía. */
    public void row(RowStyle style, List<String> values) throws IOException {
        row(style, values, -1);
    }

    /** Una fila que presenta una de sus celdas como etiqueta de estado. */
    public void row(RowStyle style, List<String> values, int badgeColumn) throws IOException {
        List<List<String>> cells = new ArrayList<>();
        List<Float> starts = new ArrayList<>();
        List<Float> widths = new ArrayList<>();
        float x = LEFT + CELL_PADDING_X;
        for (int i = 0; i < values.size(); i++) {
            float width = table.widths()[i];
            starts.add(x);
            widths.add(width);
            cells.add(values.get(i) == null ? List.of() : font(style).wrap(values.get(i), SMALL, width));
            x += width + COLUMN_GAP;
        }
        drawRow(style, cells, starts, widths, table.columns(), false, badgeColumn);
    }

    /**
     * Una fila con un texto que ocupa las primeras columnas y, al final, los datos de
     * las últimas: «Total gastos … $4.965.300».
     */
    public void labelRow(RowStyle style, String label, List<String> last) throws IOException {
        int spanned = table.columns().size() - last.size();
        float spanWidth = COLUMN_GAP * (spanned - 1);
        for (int i = 0; i < spanned; i++) {
            spanWidth += table.widths()[i];
        }
        List<List<String>> cells = new ArrayList<>();
        List<Float> starts = new ArrayList<>();
        List<Float> widths = new ArrayList<>();
        List<Column> columns = new ArrayList<>();
        PdfFont font = font(style);
        cells.add(font.wrap(label, SMALL, spanWidth));
        starts.add(LEFT + CELL_PADDING_X);
        widths.add(spanWidth);
        columns.add(Column.flexible("", 1));
        float x = LEFT + CELL_PADDING_X + spanWidth + COLUMN_GAP;
        for (int i = 0; i < last.size(); i++) {
            float width = table.widths()[spanned + i];
            String value = last.get(i);
            cells.add(value == null ? List.of() : font.wrap(value, SMALL, width));
            starts.add(x);
            widths.add(width);
            columns.add(table.columns().get(spanned + i));
            x += width + COLUMN_GAP;
        }
        drawRow(style, cells, starts, widths, columns, false, -1);
    }

    /** Un aviso que ocupa toda la fila, en gris: «No hubo movimientos en el período.». */
    public void noteRow(String text) throws IOException {
        float width = right - LEFT - 2 * CELL_PADDING_X;
        drawRow(RowStyle.PLAIN, List.of(regular.wrap(text, SMALL, width)), List.of(LEFT + CELL_PADDING_X),
                List.of(width), List.of(Column.flexible("", 1)), true, -1);
    }

    /** El resultado, entre dos líneas oscuras, a lo ancho de la página. */
    public void result(String label, String amount) throws IOException {
        float height = 10 + 16 + 10;
        float top = y + 6;
        if (top + height > bottom) {
            newPage();
            top = y + 6;
        }
        line(top, 1.5f, TEXT);
        draw(semibold, semibold.printable(label), 12, TEXT, LEFT + CELL_PADDING_X, top + 10, 16);
        drawRight(semibold, semibold.printable(amount), 12, TEXT, right - CELL_PADDING_X, top + 10, 16);
        line(top + height, 1.5f, TEXT);
        y = top + height;
    }

    /** Pares de etiqueta y valor, contra el margen derecho: «Entradas $2.634.000   Salidas $2.583.500». */
    public void totals(List<AppliedFilter> totals) throws IOException {
        float top = y + 8;
        if (top + SMALL_LINE > bottom) {
            newPage();
            top = y + 8;
        }
        // Se mide todo primero y se escribe de izquierda a derecha, en el orden en que se lee.
        float width = 24 * (totals.size() - 1);
        for (AppliedFilter total : totals) {
            width += regular.width(regular.printable(total.label() + " "), SMALL)
                    + semibold.width(semibold.printable(total.value()), SMALL);
        }
        float x = right - CELL_PADDING_X - width;
        for (AppliedFilter total : totals) {
            String label = regular.printable(total.label() + " ");
            draw(regular, label, SMALL, TEXT_SOFT, x, top, SMALL_LINE);
            x += regular.width(label, SMALL);
            String value = semibold.printable(total.value());
            draw(semibold, value, SMALL, TEXT, x, top, SMALL_LINE);
            x += semibold.width(value, SMALL) + 24;
        }
        y = top + SMALL_LINE;
        table = null;
    }

    /** Total y desgloses debajo de la tabla, en un bloque de 300 px contra el margen derecho. */
    public void rightSummary(String label, String amount, List<SummaryGroup> groups, String note) throws IOException {
        table = null;
        float left = right - 300;
        y += 10;
        summaryLine(left, label, amount, semibold, 12, TEXT);
        for (SummaryGroup group : groups) {
            y += 6;
            float headingSpace = group.amounts().isEmpty() ? 18 : 18 + SMALL_LINE;
            if (y + headingSpace > bottom) {
                newPage();
            }
            draw(semibold, semibold.printable(group.title().toUpperCase(ExportText.LOCALE)),
                    TABLE_HEADER_SIZE, FOOTER, left, y, SMALL_LINE);
            y += 18;
            for (AppliedFilter entry : group.amounts()) {
                summaryLine(left, entry.label(), entry.value(), regular, SMALL, TEXT_SOFT);
            }
        }
        y += 4;
        if (y + SMALL_LINE > bottom) {
            newPage();
        }
        draw(regular, regular.printable(note), TABLE_HEADER_SIZE, FOOTER, left, y, SMALL_LINE);
        y += SMALL_LINE;
    }

    private void summaryLine(float left, String label, String value, PdfFont font, float size, Color color)
            throws IOException {
        String amount = font.printable(value);
        float labelWidth = right - left - font.width(amount, size) - 24;
        List<String> lines = font.wrap(label, size, labelWidth);
        if (y + lines.size() * SMALL_LINE > bottom) {
            newPage();
        }
        drawRight(font, amount, size, color, right, y, SMALL_LINE);
        for (String line : lines) {
            draw(font, line, size, color, left, y, SMALL_LINE);
            y += SMALL_LINE;
        }
    }

    /** Lo que sigue va en una página nueva, salvo que la actual todavía no tenga nada. */
    public void pageBreak() throws IOException {
        table = null;
        if (y > contentTop) {
            newPage();
        }
    }

    // ---- Páginas -----------------------------------------------------------------

    private void newPage() throws IOException {
        PDRectangle a4 = PDRectangle.A4;
        PDPage page = new PDPage(landscape ? new PDRectangle(a4.getHeight(), a4.getWidth()) : a4);
        document.addPage(page);
        content = new PDPageContentStream(document, page);
        pages.add(content);
        content.transform(Matrix.getScaleInstance(SCALE, SCALE));
        y = pages.size() == 1 ? drawFirstHeader() : drawNextHeader();
        contentTop = y;
    }

    private float drawFirstHeader() throws IOException {
        byte[] logo = new ClassPathResource(RESOURCES + "logo.png").getContentAsByteArray();
        content.drawImage(PDImageXObject.createFromByteArray(document, logo, "logo"),
                LEFT, pageHeight - TOP - LOGO, LOGO, LOGO);

        List<String> rightLines = new ArrayList<>(
                regular.wrap(emission + " · " + heading.generatedBy(), SMALL, 360));
        if (heading.summary() != null) {
            rightLines.add(regular.printable(heading.summary()));
        }
        float rightWidth = 0;
        float rightY = TOP;
        for (String line : rightLines) {
            drawRight(regular, line, SMALL, TEXT_SOFT, right, rightY, SMALL_LINE);
            rightWidth = Math.max(rightWidth, regular.width(line, SMALL));
            rightY += SMALL_LINE + 3;
        }

        float x = LEFT + LOGO + 12;
        float top = TOP;
        float available = right - rightWidth - 24 - x;
        for (String line : semibold.wrap(heading.clubName().toUpperCase(ExportText.LOCALE), 11, available)) {
            draw(semibold, line, 11, CLUB, x, top, 16);
            top += 16;
        }
        for (String line : semibold.wrap(heading.title(), 20, available)) {
            draw(semibold, line, 20, TEXT, x, top + 2, 26);
            top += 26;
        }
        float bottomLine = Math.max(Math.max(rightY, top + 2), TOP + LOGO) + 14;
        line(bottomLine, 1.5f, TEXT);
        return drawFilters(bottomLine + 8) + 4 + GAP;
    }

    /** Los filtros, uno al lado del otro mientras entren. Devuelve dónde terminan. */
    private float drawFilters(float top) throws IOException {
        float x = LEFT;
        for (AppliedFilter filter : heading.filters()) {
            String label = semibold.printable(filter.label() + ": ");
            float labelWidth = semibold.width(label, SMALL);
            List<String> value = regular.wrap(filter.value(), SMALL, right - LEFT - labelWidth);
            float width = labelWidth + regular.width(value.getFirst(), SMALL);
            if (x > LEFT && (value.size() > 1 || x + width > right)) {
                x = LEFT;
                top += SMALL_LINE + 4;
            }
            draw(semibold, label, SMALL, TEXT, x, top, SMALL_LINE);
            draw(regular, value.getFirst(), SMALL, TEXT_SOFT, x + labelWidth, top, SMALL_LINE);
            for (String rest : value.subList(1, value.size())) {
                top += SMALL_LINE;
                draw(regular, rest, SMALL, TEXT_SOFT, x + labelWidth, top, SMALL_LINE);
            }
            x = value.size() > 1 ? right : x + width + 16;
        }
        return top + SMALL_LINE;
    }

    private float drawNextHeader() throws IOException {
        String club = semibold.printable(heading.clubName());
        draw(semibold, club, SMALL, TEXT, LEFT, TOP, SMALL_LINE);
        draw(regular, regular.printable(" · " + heading.title()), SMALL, CLUB,
                LEFT + semibold.width(club, SMALL), TOP, SMALL_LINE);
        drawRight(regular, emission, SMALL, CLUB, right, TOP, SMALL_LINE);
        line(TOP + SMALL_LINE + 8, 1, LINE_STRONG);
        return TOP + SMALL_LINE + 8 + GAP;
    }

    private void drawFooters() throws IOException {
        for (int i = 0; i < pages.size(); i++) {
            content = pages.get(i);
            draw(regular, regular.printable(heading.fileName()), 10, FOOTER, LEFT, footerTop, 14);
            drawRight(regular, "Página " + (i + 1) + " de " + pages.size(), 10, FOOTER, right, footerTop, 14);
        }
    }

    private void closePages() throws IOException {
        for (PDPageContentStream page : pages) {
            page.close();
        }
    }

    // ---- Tablas ------------------------------------------------------------------

    private float[] widths(List<Column> columns) {
        float rest = right - LEFT - 2 * CELL_PADDING_X - COLUMN_GAP * (columns.size() - 1);
        float shares = 0;
        for (Column column : columns) {
            rest -= column.width();
            shares += column.share();
        }
        float[] widths = new float[columns.size()];
        for (int i = 0; i < columns.size(); i++) {
            Column column = columns.get(i);
            widths[i] = column.width() > 0 ? column.width() : rest * column.share() / shares;
        }
        return widths;
    }

    private float titleHeight() {
        return table.title() == null ? 0 : (table.titleSize() > 12 ? 4 + 22 : 6 + 16);
    }

    private void drawTableTitle(boolean continued) throws IOException {
        if (table.title() == null) {
            return;
        }
        boolean big = table.titleSize() > 12;
        String title = big ? table.title() : table.title().toUpperCase(ExportText.LOCALE);
        if (continued) {
            title += big ? " (continuación)" : " (CONTINUACIÓN)";
        }
        float top = y + (big ? 4 : 6);
        float lineHeight = big ? 22 : 16;
        List<String> lines = semibold.wrap(title, table.titleSize(), right - LEFT);
        for (String line : lines) {
            draw(semibold, line, table.titleSize(), big ? TEXT : CLUB, LEFT, top, lineHeight);
            top += lineHeight;
        }
        y = top;
    }

    private void drawTableHeader() throws IOException {
        content.setNonStrokingColor(HEADER_FILL);
        content.addRect(LEFT, pageHeight - y - TABLE_HEADER_HEIGHT, right - LEFT, TABLE_HEADER_HEIGHT);
        content.fill();
        line(y, 1, LINE_STRONG);
        line(y + TABLE_HEADER_HEIGHT, 1, LINE_STRONG);
        float x = LEFT + CELL_PADDING_X;
        for (int i = 0; i < table.columns().size(); i++) {
            Column column = table.columns().get(i);
            float width = table.widths()[i];
            String title = semibold.wrap(column.title().toUpperCase(ExportText.LOCALE), TABLE_HEADER_SIZE, width)
                    .getFirst();
            if (column.right()) {
                drawRight(semibold, title, TABLE_HEADER_SIZE, TEXT_SOFT, x + width, y, TABLE_HEADER_HEIGHT);
            } else {
                draw(semibold, title, TABLE_HEADER_SIZE, TEXT_SOFT, x, y, TABLE_HEADER_HEIGHT);
            }
            x += width + COLUMN_GAP;
        }
        y += TABLE_HEADER_HEIGHT;
    }

    private void drawRow(RowStyle style, List<List<String>> cells, List<Float> starts, List<Float> widths,
                         List<Column> columns, boolean note, int badgeColumn) throws IOException {
        int lines = 1;
        for (List<String> cell : cells) {
            lines = Math.max(lines, cell.size());
        }
        float padding = style == RowStyle.TOTAL ? TOTAL_PADDING_Y : CELL_PADDING_Y;
        float height = 2 * padding + lines * SMALL_LINE + 1;
        if (y + height > bottom) {
            newPage();
            if (table != null) {
                drawTableTitle(true);
                drawTableHeader();
            }
        }
        PdfFont font = font(style);
        if (style == RowStyle.TOTAL) {
            line(y, 1, FOOTER);
        }
        for (int i = 0; i < cells.size(); i++) {
            Column column = columns.get(i);
            Color color = note ? FOOTER : style == RowStyle.MUTED ? MUTED
                    : column.muted() && style == RowStyle.PLAIN ? CLUB : TEXT;
            float lineY = y + padding;
            for (String text : cells.get(i)) {
                if (i == badgeColumn) {
                    drawBadge(text, starts.get(i), lineY);
                } else if (column.right()) {
                    drawRight(font, text, SMALL, color, starts.get(i) + widths.get(i), lineY, SMALL_LINE);
                } else {
                    draw(font, text, SMALL, color, starts.get(i), lineY, SMALL_LINE);
                }
                lineY += SMALL_LINE;
            }
        }
        if (style != RowStyle.TOTAL) {
            line(y + height, 1, LINE);
        }
        y += height;
    }

    private PdfFont font(RowStyle style) {
        return style == RowStyle.PLAIN || style == RowStyle.MUTED ? regular : semibold;
    }

    // ---- Dibujo ------------------------------------------------------------------

    private void drawBadge(String label, float x, float top) throws IOException {
        float size = 9;
        float padding = 6;
        float width = semibold.width(label, size) + 2 * padding;
        float radius = 4;
        float arc = radius * 0.55228f;
        float end = x + width;
        float upper = pageHeight - top;
        float lower = upper - SMALL_LINE;
        content.moveTo(x + radius, upper);
        content.lineTo(end - radius, upper);
        content.curveTo(end - radius + arc, upper, end, upper - radius + arc, end, upper - radius);
        content.lineTo(end, lower + radius);
        content.curveTo(end, lower + radius - arc, end - radius + arc, lower, end - radius, lower);
        content.lineTo(x + radius, lower);
        content.curveTo(x + radius - arc, lower, x, lower + radius - arc, x, lower + radius);
        content.lineTo(x, upper - radius);
        content.curveTo(x, upper - radius + arc, x + radius - arc, upper, x + radius, upper);
        content.closePath();
        content.setNonStrokingColor(HEADER_FILL);
        content.setStrokingColor(LINE);
        content.setLineWidth(1);
        content.fillAndStroke();
        draw(semibold, label, size, CLUB, x + padding, top, SMALL_LINE);
    }

    /** Escribe un renglón centrado en la altura {@code lineHeight} que empieza en {@code top}. */
    private void draw(PdfFont font, String text, float size, Color color, float x, float top, float lineHeight)
            throws IOException {
        // Las mayúsculas de Inter miden 0,73 del tamaño: con la mitad quedan centradas.
        float baseline = top + lineHeight / 2 + size * 0.364f;
        content.beginText();
        content.setFont(font.font(), size);
        content.setNonStrokingColor(color);
        content.newLineAtOffset(x, pageHeight - baseline);
        content.showText(text);
        content.endText();
    }

    private void drawRight(PdfFont font, String text, float size, Color color, float rightEdge, float top,
                           float lineHeight) throws IOException {
        draw(font, text, size, color, rightEdge - font.width(text, size), top, lineHeight);
    }

    private void line(float top, float thickness, Color color) throws IOException {
        content.setStrokingColor(color);
        content.setLineWidth(thickness);
        content.moveTo(LEFT, pageHeight - top);
        content.lineTo(right, pageHeight - top);
        content.stroke();
    }
}
