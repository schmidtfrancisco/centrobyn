package ar.org.centroblancoynegro.gestion.members;

import java.util.Arrays;
import java.util.Optional;

/** Columnas por las que se puede ordenar el listado de socios (US-2). */
public enum MemberSort {
    MEMBER_NUMBER("memberNumber"),
    NAME("name"),
    DOCUMENT_NUMBER("documentNumber"),
    CATEGORY("category"),
    STATUS("status");

    private final String param;

    MemberSort(String param) {
        this.param = param;
    }

    /** El valor de {@code sort} en la dirección; vacío si no es ninguno. */
    static Optional<MemberSort> fromParam(String value) {
        return Arrays.stream(values()).filter(sort -> sort.param.equals(value)).findFirst();
    }
}
