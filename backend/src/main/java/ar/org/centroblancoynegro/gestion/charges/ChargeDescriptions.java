package ar.org.centroblancoynegro.gestion.charges;

import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptDtos.ConceptResponse;

import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * La descripción que se copia en cada cargo: el nombre completo del concepto más
 * el período. «Vóley - Sub-14 - Media cuota - Marzo 2026», «Cuota societaria -
 * Cadete - Marzo 2026» o, en un esporádico, «Seguro deportivo - Marzo 2026».
 */
public final class ChargeDescriptions {

    /** Largo de {@code charges.description}. */
    static final int MAX_LENGTH = 120;

    private static final String SEPARATOR = " - ";
    private static final Locale SPANISH = Locale.forLanguageTag("es-AR");

    private ChargeDescriptions() {
    }

    public static String of(ConceptResponse concept, YearMonth month) {
        List<String> parts = new ArrayList<>();
        if (concept.group() != null) {
            parts.add(concept.group().discipline().name());
            parts.add(concept.group().name());
        } else if (concept.category() != null) {
            parts.add("Cuota societaria");
            parts.add(concept.category().name());
        }
        if (concept.name() != null) {
            parts.add(concept.name());
        }
        return of(String.join(SEPARATOR, parts), month);
    }

    /** Si no entra completa se recorta el nombre, nunca el período. */
    public static String of(String conceptName, YearMonth month) {
        String name = month.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, SPANISH);
        String period = SEPARATOR + Character.toUpperCase(name.charAt(0)) + name.substring(1) + " " + month.getYear();
        int room = MAX_LENGTH - period.length();
        String fitted = conceptName.length() <= room ? conceptName
                : conceptName.substring(0, room - 1).stripTrailing() + "…";
        return fitted + period;
    }
}
