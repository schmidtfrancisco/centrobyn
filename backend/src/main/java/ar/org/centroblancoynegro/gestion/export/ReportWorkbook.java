package ar.org.centroblancoynegro.gestion.export;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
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
        return sheet(name, headers, widths, List.of());
    }

    /** Una hoja con el encabezado del documento encima de las columnas. */
    public Sheet sheet(String name, List<String> headers, int[] widths, List<String> heading) {
        XSSFSheet sheet = workbook.createSheet(uniqueName(name));
        CellStyle strong = null;
        CellStyle amount = null;
        if (!heading.isEmpty()) {
            strong = emphasis();
            for (int i = 0; i < heading.size(); i++) {
                if (heading.get(i).isEmpty()) {
                    continue;
                }
                XSSFCell cell = sheet.createRow(i).createCell(0);
                cell.setCellValue(heading.get(i));
                if (i < 2) {
                    cell.setCellStyle(strong);
                }
                if (headers.size() > 1) {
                    sheet.addMergedRegion(new CellRangeAddress(i, i, 0, headers.size() - 1));
                }
            }
            amount = workbook.createCellStyle();
            amount.setDataFormat(workbook.createDataFormat().getFormat("#,##0.00"));
        }
        XSSFRow header = sheet.createRow(heading.size());
        for (int i = 0; i < headers.size(); i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
            XSSFCell cell = header.createCell(i);
            cell.setCellValue(headers.get(i));
            if (strong != null) {
                cell.setCellStyle(strong);
            }
        }
        return new Sheet(sheet, heading.size() + 1, strong, amount);
    }

    private CellStyle emphasis() {
        var font = workbook.createFont();
        font.setBold(true);
        CellStyle strong = workbook.createCellStyle();
        strong.setFont(font);
        return strong;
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
        private final int firstDataRow;
        private final CellStyle strong;
        private final CellStyle amount;
        private final Set<Integer> codeColumns = new HashSet<>();
        private XSSFRow row;

        private Sheet(XSSFSheet sheet, int firstDataRow, CellStyle strong, CellStyle amount) {
            this.sheet = sheet;
            this.firstDataRow = firstDataRow;
            this.strong = strong;
            this.amount = amount;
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

        public Sheet strongText(int column, String value) {
            text(column, value);
            row.getCell(column).setCellStyle(strong == null ? emphasis() : strong);
            return this;
        }

        public Sheet alignHeadersRight(int... columns) {
            XSSFRow header = sheet.getRow(firstDataRow - 1);
            CellStyle aligned = workbook.createCellStyle();
            if (strong != null) {
                aligned.cloneStyleFrom(strong);
            }
            aligned.setAlignment(HorizontalAlignment.RIGHT);
            for (int column : columns) {
                header.getCell(column).setCellStyle(aligned);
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
                if (amount != null) {
                    cell.setCellStyle(amount);
                }
            }
            return this;
        }

        public Sheet strongNumber(int column, BigDecimal value) {
            number(column, value);
            CellStyle emphasized = emphasis();
            if (amount != null) {
                emphasized.setDataFormat(amount.getDataFormat());
            }
            row.getCell(column).setCellStyle(emphasized);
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
            if (last < firstDataRow) {
                return;
            }
            for (int column : codeColumns) {
                sheet.addIgnoredErrors(new CellRangeAddress(firstDataRow, last, column, column),
                        IgnoredErrorType.NUMBER_STORED_AS_TEXT);
            }
        }
    }
}
