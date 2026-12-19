package ar.org.centroblancoynegro.gestion.collections;

import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.GroupCollectionsResponse;
import ar.org.centroblancoynegro.gestion.collections.CollectionDtos.TeacherCollectionsResponse;
import ar.org.centroblancoynegro.gestion.collections.CollectionExcelWriter.Sheet;
import ar.org.centroblancoynegro.gestion.teachers.TeacherDtos.ProfilePerson;
import ar.org.centroblancoynegro.gestion.teachers.TeacherRole;
import ar.org.centroblancoynegro.gestion.teachers.TeacherService;
import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiExceptionHandler;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * El Excel de los cobros por grupo (US-103): lo mismo que el listado, una hoja
 * por grupo. Sin transacción a propósito: armar el archivo no tiene que retener
 * una conexión a la base.
 */
@Service
public class CollectionExportService {

    private static final String NO_TEACHER = "Sin profesor asignado";

    private final CollectionService collections;
    private final TeacherService teachers;

    public CollectionExportService(CollectionService collections, TeacherService teachers) {
        this.collections = collections;
        this.teachers = teachers;
    }

    public record ExportedFile(String name, byte[] content) {
    }

    /** Cada hoja lleva solo a este profesor, aunque el grupo tenga otros. */
    public ExportedFile ofTeacher(Integer teacherId, String month, List<Integer> groupIds) {
        TeacherCollectionsResponse listed = collections.ofTeacher(teacherId, month, groupIds);
        if (listed.groups().isEmpty()) {
            // No da ningún grupo: un Excel no puede quedar sin hojas.
            throw new ApiException(ApiExceptionHandler.validationError(List.of("groupIds")));
        }
        ProfilePerson teacher = teachers.profile(teacherId).person();
        return file(listed.month(), listed.groups().stream()
                .map(group -> new Sheet(group.group(), name(teacher.firstName(), teacher.lastName(), group.role()),
                        group.totalAmount(), group.items()))
                .toList());
    }

    /** La hoja lleva a todos los que dan el grupo hoy. */
    public ExportedFile ofGroup(Integer groupId, String month) {
        GroupCollectionsResponse listed = collections.ofGroup(groupId, month);
        String names = listed.teachers().isEmpty() ? NO_TEACHER : listed.teachers().stream()
                .map(teacher -> name(teacher.firstName(), teacher.lastName(), teacher.role()))
                .collect(Collectors.joining(" · "));
        return file(listed.month(),
                List.of(new Sheet(listed.group(), names, listed.totalAmount(), listed.items())));
    }

    private static ExportedFile file(String month, List<Sheet> sheets) {
        return new ExportedFile("cobros-" + month + ".xlsx", CollectionExcelWriter.write(month, sheets));
    }

    private static String name(String firstName, String lastName, TeacherRole role) {
        return lastName + ", " + firstName + (role == TeacherRole.HEAD ? " (titular)" : " (ayudante)");
    }
}
