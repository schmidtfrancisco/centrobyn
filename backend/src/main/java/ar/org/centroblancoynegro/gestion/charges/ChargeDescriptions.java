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
        String discipline = concept.group() == null ? null : concept.group().discipline().name();
        String group = concept.group() == null ? null : concept.group().name();
        String category = concept.category() == null ? null : concept.category().name();
        return of(conceptName(discipline, group, category, concept.name()), month);
    }

    public static String conceptName(String discipline, String group, String category, String name) {
        List<String> parts = new ArrayList<>();
        if (group != null) {
            parts.add(discipline);
            parts.add(group);
        } else if (category != null) {
            parts.add("Cuota societaria");
            parts.add(category);
        }
        if (name != null) {
            parts.add(name);
        }
        return String.join(SEPARATOR, parts);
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
