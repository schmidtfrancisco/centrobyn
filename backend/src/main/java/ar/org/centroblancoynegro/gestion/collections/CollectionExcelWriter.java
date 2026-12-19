package ar.org.centroblancoynegro.gestion.collections;

import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.CollectedCharge;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.GroupReference;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * La planilla de los cobros (US-103): una hoja por grupo, con los encabezados en
 * la fila 1, un cobro por fila y el total al final. A la derecha de la tabla,
 * para no correrla, van el grupo, el profesor, el mes y la cantidad.
 */
final class CollectionExcelWriter {

    private static final List<String> HEADERS = List.of("Socio", "Fecha de pago", "Mes abonado", "Importe");
    private static final int AMOUNT = 3;
    private static final int DETAIL_LABEL = 5;
    private static final int DETAIL_VALUE = 6;
    /** Ancho de cada columna, en caracteres; la quinta separa la tabla de los datos. */
    private static final int[] WIDTHS = {32, 14, 14, 14, 4, 12, 48};

    private static final int MAX_SHEET_NAME = 31;
    private static final DateTimeFormatter MONTH_NAME =
            DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("es-AR"));

    private CollectionExcelWriter() {
    }

    /** @param teacher el profesor o los profesores, como se leen en la hoja */
    record Sheet(GroupReference group, String teacher, BigDecimal totalAmount, List<CollectedCharge> items) {
    }

    static byte[] write(String month, List<Sheet> sheets) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle date = workbook.createCellStyle();
            date.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));
            XSSFFont boldFont = workbook.createFont();
            boldFont.setBold(true);
            CellStyle bold = workbook.createCellStyle();
            bold.setFont(boldFont);
            for (Sheet sheet : sheets) {
                write(workbook.createSheet(sheetName(workbook, sheet.group())), sheet, month, date, bold);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void write(XSSFSheet sheet, Sheet data, String month, CellStyle date, CellStyle bold) {
        for (int i = 0; i < WIDTHS.length; i++) {
            sheet.setColumnWidth(i, WIDTHS[i] * 256);
        }
        XSSFRow header = sheet.createRow(0);
        for (int i = 0; i < HEADERS.size(); i++) {
            text(header, i, HEADERS.get(i), bold);
        }

        int index = 1;
        for (CollectedCharge charge : data.items()) {
            XSSFRow row = sheet.createRow(index++);
            row.createCell(0).setCellValue(charge.member().lastName() + ", " + charge.member().firstName());
            XSSFCell paidOn = row.createCell(1);
            paidOn.setCellValue(charge.paidOn());
            paidOn.setCellStyle(date);
            row.createCell(2).setCellValue("%02d/%d".formatted(charge.period().month(), charge.period().year()));
            row.createCell(AMOUNT).setCellValue(charge.amount().doubleValue());
        }
        XSSFRow total = sheet.createRow(index);
        text(total, 0, "Total", bold);
        XSSFCell amount = total.createCell(AMOUNT);
        amount.setCellValue(data.totalAmount().doubleValue());
        amount.setCellStyle(bold);

        detail(sheet, 1, "Grupo", bold)
                .setCellValue(data.group().name() + " (" + data.group().discipline().name() + ")");
        detail(sheet, 2, "Profesor", bold).setCellValue(data.teacher());
        detail(sheet, 3, "Mes", bold).setCellValue(monthName(month));
        detail(sheet, 4, "Cantidad", bold).setCellValue(data.items().size());
    }

    private static void text(XSSFRow row, int column, String value, CellStyle style) {
        XSSFCell cell = row.createCell(column);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    /** Un dato al costado de la tabla; con pocos cobros, la fila puede no existir todavía. */
    private static XSSFCell detail(XSSFSheet sheet, int index, String label, CellStyle bold) {
        XSSFRow row = sheet.getRow(index) == null ? sheet.createRow(index) : sheet.getRow(index);
        text(row, DETAIL_LABEL, label, bold);
        return row.createCell(DETAIL_VALUE);
    }

    /** {@code 2026-09} → {@code Septiembre 2026}. */
    private static String monthName(String month) {
        String name = YearMonth.parse(month).format(MONTH_NAME);
        return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    /**
     * El nombre del grupo, como lo acepta Excel: sin algunos signos y de hasta 31
     * caracteres. Dos disciplinas pueden tener un grupo con el mismo nombre: el
     * segundo lleva un número.
     */
    private static String sheetName(XSSFWorkbook workbook, GroupReference group) {
        String base = WorkbookUtil.createSafeSheetName(group.name());
        String name = base;
        for (int i = 2; workbook.getSheet(name) != null; i++) {
            String suffix = " (" + i + ")";
            name = base.substring(0, Math.min(base.length(), MAX_SHEET_NAME - suffix.length())) + suffix;
        }
        return name;
    }
}
