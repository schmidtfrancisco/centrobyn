package ar.org.centroblancoynegro.gestion.members;

import ar.org.centroblancoynegro.gestion.members.MemberDtos.MemberListItem;
import ar.org.centroblancoynegro.gestion.people.DocumentType;

import java.time.LocalDate;
import java.util.List;

/**
 * Un socio de la exportación (US-11): lo que muestra el listado más la fecha de
 * alta, el correo y el teléfono. Los textos salen de acá para los dos formatos,
 * así dicen lo mismo; un dato vacío es {@code null}.
 */
record MemberExportRow(MemberListItem member, LocalDate joinedOn, String email, String phone) {

    /** Encabezados del archivo, en orden. */
    static final List<String> HEADERS = List.of("N° de socio", "Apellido y nombre", "DNI", "Categoría",
            "Estado", "Fecha de alta", "Correo", "Teléfono");

    MemberExportRow {
        email = blankToNull(email);
        phone = blankToNull(phone);
    }

    String fullName() {
        return member.lastName() + ", " + member.firstName();
    }

    /** El documento; como en pantalla, el tipo solo se aclara si no es DNI. */
    String document(boolean withDots) {
        String number = blankToNull(member.documentNumber());
        if (number == null) {
            return null;
        }
        if (withDots && number.chars().allMatch(c -> c >= '0' && c <= '9')) {
            number = number.replaceAll("\\B(?=(\\d{3})+$)", ".");
        }
        DocumentType type = member.documentType();
        if (type == null || type == DocumentType.DNI) {
            return number;
        }
        return (type == DocumentType.PASSPORT ? "Pasaporte" : type.name()) + " " + number;
    }

    String category() {
        return member.category().name();
    }

    String status() {
        return statusLabel(member.status());
    }

    /** El estado como se lee en pantalla; {@code null} es el filtro «Todos». */
    static String statusLabel(MemberStatus status) {
        return switch (status) {
            case ACTIVE -> "Activo";
            case INACTIVE -> "Inactivo";
            case null -> "Todos";
        };
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
