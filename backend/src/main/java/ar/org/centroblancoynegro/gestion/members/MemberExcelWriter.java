package ar.org.centroblancoynegro.gestion.members;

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
import java.util.List;

/**
 * La planilla del listado de socios (US-11): encabezados en la fila 1 y un
 * socio por fila, con tipos reales y sin formato decorativo.
 */
final class MemberExcelWriter {

    /** Ancho de cada columna, en caracteres. */
    private static final int[] WIDTHS = {12, 32, 14, 20, 10, 14, 34, 20};
    private static final int DOCUMENT = 2;
    private static final int PHONE = 7;

    private MemberExcelWriter() {
    }

    static byte[] write(List<MemberExportRow> rows) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XSSFSheet sheet = workbook.createSheet("Socios");
            XSSFRow header = sheet.createRow(0);
            for (int i = 0; i < WIDTHS.length; i++) {
                sheet.setColumnWidth(i, WIDTHS[i] * 256);
                header.createCell(i).setCellValue(MemberExportRow.HEADERS.get(i));
            }
            CellStyle date = workbook.createCellStyle();
            date.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));

            int index = 1;
            for (MemberExportRow member : rows) {
                XSSFRow row = sheet.createRow(index++);
                row.createCell(0).setCellValue(member.member().memberNumber());
                text(row, 1, member.fullName());
                text(row, DOCUMENT, member.document(false));
                text(row, 3, member.category());
                text(row, 4, member.status());
                XSSFCell joinedOn = row.createCell(5);
                joinedOn.setCellValue(member.joinedOn());
                joinedOn.setCellStyle(date);
                text(row, 6, member.email());
                text(row, PHONE, member.phone());
            }
            // El documento y el teléfono son texto a propósito: que Excel no los marque como error.
            for (int column : new int[]{DOCUMENT, PHONE}) {
                sheet.addIgnoredErrors(new CellRangeAddress(1, rows.size(), column, column),
                        IgnoredErrorType.NUMBER_STORED_AS_TEXT);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Sin valor, la celda queda vacía. */
    private static void text(XSSFRow row, int column, String value) {
        XSSFCell cell = row.createCell(column);
        if (value != null) {
            cell.setCellValue(value);
        }
    }
}
