package ar.org.centroblancoynegro.gestion.disciplinegroups;

/**
 * Filtros del listado de grupos; se combinan entre sí.
 *
 * @param search          parte del nombre del grupo; {@code null} o vacío, todos
 * @param disciplineId    {@code null}: todas las disciplinas
 * @param gender          {@code null}: todos, también los que no lo tienen definido
 * @param withCapacity    solo los que tienen lugar o no tienen cupo
 * @param includeInactive suma los grupos inactivos y los de disciplinas inactivas
 */
public record DisciplineGroupFilter(String search, Integer disciplineId, GroupGender gender,
                                    boolean withCapacity, boolean includeInactive) {
}
