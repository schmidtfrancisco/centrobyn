package ar.org.centroblancoynegro.gestion.charges;

import java.util.Set;

/**
 * Los filtros del listado de cargos, ya validados. Se cumplen todos a la vez.
 *
 * @param text         nombre o apellido del socio; vacío o {@code null}, sin búsqueda
 * @param periodIds    siempre con al menos uno
 * @param statuses     vacío: todos
 * @param conceptIds   vacío: todos
 * @param disciplineId {@code null}: sin filtrar; con una, solo los cargos de actividad de sus grupos
 * @param categoryId   la categoría actual del socio; {@code null}, sin filtrar
 */
record ChargeSearch(String text, Set<Integer> periodIds, Set<ChargeStatus> statuses, Set<Integer> conceptIds,
                    Integer disciplineId, Integer categoryId) {
}
