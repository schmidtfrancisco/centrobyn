package ar.org.centroblancoynegro.gestion.members;

/**
 * Lo que se pidió en el listado de socios, ya validado.
 *
 * @param text       nombre, apellido, documento o número de socio; vacío o {@code null}, sin búsqueda
 * @param status     {@code null} para activos e inactivos
 * @param categoryId {@code null} para todas las categorías
 */
record MemberSearch(String text, MemberStatus status, Integer categoryId, MemberSort sort, boolean descending) {
}
