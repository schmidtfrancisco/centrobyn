/** Rango de edad de una categoría. Sin mínimo vale desde cualquier edad; sin máximo, sin tope. */
export interface AgeRange {
  minAge: number | null;
  maxAge: number | null;
}

/** Una categoría con nombre y rango, para avisar superposiciones. */
export interface NamedAgeRange extends AgeRange {
  id: number;
  name: string;
  isActive: boolean;
}

const years = (n: number) => (n === 1 ? 'año' : 'años');

/**
 * `13 a 17 años`, `65 años en adelante`, `hasta 12 años`. `null` si no tiene
 * límite de edad (el listado muestra «Sin límite»).
 */
export function formatAgeRange({ minAge, maxAge }: AgeRange): string | null {
  if (minAge !== null && maxAge !== null) {
    return minAge === maxAge
      ? `${minAge} ${years(minAge)}`
      : `${minAge} a ${maxAge} ${years(maxAge)}`;
  }
  if (minAge !== null) {
    return `${minAge} ${years(minAge)} en adelante`;
  }
  if (maxAge !== null) {
    return `hasta ${maxAge} ${years(maxAge)}`;
  }
  return null;
}

/** Si comparten al menos una edad. Una categoría sin límite de edad no se superpone con nada. */
export function rangesOverlap(a: AgeRange, b: AgeRange): boolean {
  const unlimited = (r: AgeRange) => r.minAge === null && r.maxAge === null;
  if (unlimited(a) || unlimited(b)) {
    return false;
  }
  const low = (r: AgeRange) => r.minAge ?? 0;
  const high = (r: AgeRange) => r.maxAge ?? Infinity;
  return low(a) <= high(b) && low(b) <= high(a);
}

/** Las otras categorías activas cuyo rango comparte al menos una edad con `range`. */
export function overlappingCategories<T extends NamedAgeRange>(
  range: AgeRange,
  categories: T[],
  ownId: number | null,
): T[] {
  return categories.filter(
    (category) => category.isActive && category.id !== ownId && rangesOverlap(range, category),
  );
}

/** `Este rango se superpone con Cadete (13 a 17 años) y Mayor (18 años en adelante).` */
export function overlapMessage(categories: NamedAgeRange[]): string {
  const names = categories.map((c) => `${c.name} (${formatAgeRange(c)})`);
  const list =
    names.length <= 1 ? names.join('') : `${names.slice(0, -1).join(', ')} y ${names.at(-1)}`;
  return `Este rango se superpone con ${list}.`;
}
