package ar.org.centroblancoynegro.gestion.export;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.IgnoredErrorType;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Una planilla de un reporte contable (US-110): datos, no formato. Cada hoja empieza
 * con los encabezados en la fila 1, sin nada al costado de la tabla; los importes van
 * como número, las fechas como fecha y los códigos (cuenta, recibo, comprobante) como
 * texto. Un dato que falta deja la celda vacía.
 */
public final class ReportWorkbook implements AutoCloseable {

    /** Lo más largo que Excel admite en el nombre de una hoja. */
    static final int MAX_SHEET_NAME = 31;

    private final XSSFWorkbook workbook = new XSSFWorkbook();
    private final CellStyle date;
    /** Los nombres ya usados, en minúsculas: Excel no distingue mayúsculas en los nombres de hoja. */
    private final Set<String> sheetNames = new HashSet<>();

    public ReportWorkbook() {
        date = workbook.createCellStyle();
        date.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));
    }

    /** Una hoja, con los encabezados en la fila 1. */
    public Sheet sheet(String name, List<String> headers, int[] widths) {
        XSSFSheet sheet = workbook.createSheet(uniqueName(name));
        XSSFRow header = sheet.createRow(0);
        for (int i = 0; i < headers.size(); i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
            header.createCell(i).setCellValue(headers.get(i));
        }
        return new Sheet(sheet);
    }

    public byte[] toBytes() {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        try {
            workbook.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * El nombre como Excel lo acepta: sin {@code / \ ? * : [ ]}, sin apóstrofos en las
     * puntas y de hasta 31 caracteres. Si ya hay una hoja con ese nombre, se le agrega
     * un número: «Caja (2)».
     */
    String uniqueName(String name) {
        String clean = name.replaceAll("[/\\\\?*:\\[\\]]", " ").replaceAll("\\s+", " ").strip()
                .replaceAll("^'+|'+$", "").strip();
        if (clean.isEmpty()) {
            clean = "Hoja";
        }
        String candidate = cut(clean, MAX_SHEET_NAME);
        for (int number = 2; sheetNames.contains(candidate.toLowerCase(Locale.ROOT)); number++) {
            String suffix = " (" + number + ")";
            candidate = cut(clean, MAX_SHEET_NAME - suffix.length()) + suffix;
        }
        sheetNames.add(candidate.toLowerCase(Locale.ROOT));
        return candidate;
    }

    /** Recorta sin partir un carácter que ocupa dos posiciones (un emoji, por ejemplo). */
    private static String cut(String text, int length) {
        if (text.length() <= length) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(length - 1)) ? length - 1 : length;
        return text.substring(0, end).strip();
    }

    /** Una hoja que se llena de arriba hacia abajo, fila por fila. */
    public final class Sheet {

        private final XSSFSheet sheet;
        private final Set<Integer> codeColumns = new HashSet<>();
        private XSSFRow row;

        private Sheet(XSSFSheet sheet) {
            this.sheet = sheet;
        }

        /** Empieza la fila siguiente. */
        public Sheet row() {
            row = sheet.createRow(sheet.getLastRowNum() + 1);
            return this;
        }

        public Sheet text(int column, String value) {
            XSSFCell cell = row.createCell(column);
            if (value != null && !value.isBlank()) {
                cell.setCellValue(value);
            }
            return this;
        }

        /** Un texto que puede parecer número (un recibo «004522»): queda como texto, con sus ceros. */
        public Sheet code(int column, String value) {
            codeColumns.add(column);
            return text(column, value);
        }

        public Sheet number(int column, BigDecimal value) {
            XSSFCell cell = row.createCell(column);
            if (value != null) {
                cell.setCellValue(value.doubleValue());
            }
            return this;
        }

        public Sheet date(int column, LocalDate value) {
            XSSFCell cell = row.createCell(column);
            if (value != null) {
                cell.setCellValue(value);
                cell.setCellStyle(date);
            }
            return this;
        }

        /** Los códigos son texto a propósito: que Excel no los marque como error. */
        public void finish() {
            int last = sheet.getLastRowNum();
            if (last < 1) {
                return;
            }
            for (int column : codeColumns) {
                sheet.addIgnoredErrors(new CellRangeAddress(1, last, column, column),
                        IgnoredErrorType.NUMBER_STORED_AS_TEXT);
            }
        }
    }
}
