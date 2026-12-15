package ar.org.centroblancoynegro.gestion.disciplinegroups;

import ar.org.centroblancoynegro.gestion.web.ApiException;
import ar.org.centroblancoynegro.gestion.web.ApiProblem;

import java.util.Map;

/** Qué grupos están vigentes: los activos de disciplinas activas. */
public final class CurrentGroups {

    private CurrentGroups() {
    }

    /** Se verifica al confirmar porque pudo cambiar después de abrir el formulario. */
    public static void check(DisciplineGroup group) {
        if (!group.isActive()) {
            throw inactive("El grupo está desactivado", "GROUP");
        }
        if (!group.getDiscipline().isActive()) {
            throw inactive("La disciplina del grupo está desactivada", "DISCIPLINE");
        }
    }

    private static ApiException inactive(String title, String reason) {
        return new ApiException(new ApiProblem(409, title, "GROUP_INACTIVE", Map.of("reason", reason)));
    }
}
