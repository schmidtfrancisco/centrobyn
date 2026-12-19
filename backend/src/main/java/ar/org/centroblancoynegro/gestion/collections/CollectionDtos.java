package ar.org.centroblancoynegro.gestion.collections;

import ar.org.centroblancoynegro.gestion.teachers.TeacherRole;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Respuestas de los cobros por grupo (US-103). {@code month} es {@code AAAA-MM}. */
public final class CollectionDtos {

    private CollectionDtos() {
    }

    public record DisciplineReference(Integer id, String name) {
    }

    public record GroupReference(Integer id, String name, DisciplineReference discipline) {
    }

    /** Un grupo que el profesor da hoy. */
    public record TeacherGroup(Integer id, String name, DisciplineReference discipline, TeacherRole role) {

        GroupReference reference() {
            return new GroupReference(id, name, discipline);
        }
    }

    public record GroupTeacher(Integer id, String firstName, String lastName, TeacherRole role) {
    }

    public record CollectedPeriod(int year, int month) {
    }

    public record CollectedMember(Integer id, String firstName, String lastName) {
    }

    /**
     * Un cargo cobrado.
     *
     * @param period el mes abonado: el del cargo, no el del pago
     */
    public record CollectedCharge(Long chargeId, LocalDate paidOn, BigDecimal amount, CollectedPeriod period,
                                  CollectedMember member) {
    }

    public record GroupCollection(GroupReference group, TeacherRole role, int count, BigDecimal totalAmount,
                                  List<CollectedCharge> items) {
    }

    /**
     * @param totalAmount   la suma de los grupos pedidos
     * @param teacherGroups todos los que da hoy, pedidos o no
     * @param groups        los pedidos, cada uno con su listado
     */
    public record TeacherCollectionsResponse(String month, BigDecimal totalAmount, List<TeacherGroup> teacherGroups,
                                             List<GroupCollection> groups) {
    }

    /** @param teachers los que lo dan hoy; vacía si no tiene ninguno */
    public record GroupCollectionsResponse(String month, GroupReference group, List<GroupTeacher> teachers, int count,
                                           BigDecimal totalAmount, List<CollectedCharge> items) {
    }
}
