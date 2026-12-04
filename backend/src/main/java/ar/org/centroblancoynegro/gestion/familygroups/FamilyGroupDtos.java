package ar.org.centroblancoynegro.gestion.familygroups;

import java.util.List;

/** Respuestas de {@code /api/family-groups}. */
public final class FamilyGroupDtos {

    private FamilyGroupDtos() {
    }

    /** Un grupo con los socios que lo forman, para elegir el correcto. */
    public record FamilyGroupResponse(Integer id, String name, List<GroupMember> members) {
    }

    /** @param status {@code ACTIVE} o {@code INACTIVE}: un socio dado de baja no sale del grupo */
    public record GroupMember(Integer id, String firstName, String lastName, Integer memberNumber, String status) {
    }
}
