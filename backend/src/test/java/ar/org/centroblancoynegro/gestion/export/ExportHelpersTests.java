package ar.org.centroblancoynegro.gestion.export;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** US-110: los importes como en pantalla y los nombres de hoja que Excel acepta. */
class ExportHelpersTests {

    @ParameterizedTest
    @CsvSource({
            "0, $0",
            "86300, $86.300",
            "1200.25, '$1.200,25'",
            "1200.50, '$1.200,50'",
            "-300, -$300",
            "-1529700.05, '-$1.529.700,05'",
            "-0.00, $0"
    })
    void money_isWrittenAsOnScreen(String value, String text) {
        assertThat(ExportText.money(new BigDecimal(value))).isEqualTo(text);
    }

    @Test
    void sheetNames_areCleanedCutAndUnique() {
        try (ReportWorkbook workbook = new ReportWorkbook()) {
            assertThat(workbook.uniqueName("Banco/Provincia: cta*cte")).isEqualTo("Banco Provincia cta cte");
            assertThat(workbook.uniqueName("¿Caja? [vieja] \\ 'sede'")).isEqualTo("¿Caja vieja 'sede");
            assertThat(workbook.uniqueName("Cobranza a rendir - Sosa, Ramón Ñandú"))
                    .isEqualTo("Cobranza a rendir - Sosa, Ramón").hasSize(31);
            // Recortadas quedan iguales a la anterior, también sin distinguir mayúsculas.
            assertThat(workbook.uniqueName("COBRANZA A RENDIR - SOSA, RAMÓN Pérez"))
                    .isEqualTo("COBRANZA A RENDIR - SOSA, R (2)").hasSize(31);
            assertThat(workbook.uniqueName("Cobranza a rendir - Sosa, Ramón Gómez"))
                    .isEqualTo("Cobranza a rendir - Sosa, R (3)");
            assertThat(workbook.uniqueName("///")).isEqualTo("Hoja");
        }
    }
}
