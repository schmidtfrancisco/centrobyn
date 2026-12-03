import {
  NamedAgeRange,
  formatAgeRange,
  overlapMessage,
  overlappingCategories,
  rangesOverlap,
} from './age-range';

const range = (minAge: number | null, maxAge: number | null) => ({ minAge, maxAge });

describe('formatAgeRange', () => {
  it('muestra el rango según qué límites tiene', () => {
    expect(formatAgeRange(range(13, 17))).toBe('13 a 17 años');
    expect(formatAgeRange(range(14, 14))).toBe('14 años');
    expect(formatAgeRange(range(65, null))).toBe('65 años en adelante');
    expect(formatAgeRange(range(null, 12))).toBe('hasta 12 años');
    expect(formatAgeRange(range(null, 1))).toBe('hasta 1 año');
    expect(formatAgeRange(range(null, null))).toBeNull();
  });
});

describe('rangesOverlap', () => {
  it('se superponen si comparten al menos una edad, incluidos los extremos', () => {
    expect(rangesOverlap(range(13, 17), range(14, 20))).toBe(true);
    expect(rangesOverlap(range(13, 17), range(17, 20))).toBe(true);
    expect(rangesOverlap(range(13, 17), range(18, 20))).toBe(false);
  });

  it('solo mínimo vale desde esa edad en adelante; solo máximo, hasta esa edad', () => {
    expect(rangesOverlap(range(65, null), range(18, 64))).toBe(false);
    expect(rangesOverlap(range(65, null), range(60, 70))).toBe(true);
    expect(rangesOverlap(range(null, 12), range(12, 17))).toBe(true);
    expect(rangesOverlap(range(null, 12), range(13, null))).toBe(false);
    expect(rangesOverlap(range(null, 30), range(20, null))).toBe(true);
  });

  it('una categoría sin límite de edad no participa', () => {
    expect(rangesOverlap(range(null, null), range(0, 120))).toBe(false);
    expect(rangesOverlap(range(0, 120), range(null, null))).toBe(false);
  });
});

describe('overlappingCategories', () => {
  const categories: NamedAgeRange[] = [
    { id: 1, name: 'Cadete', minAge: 13, maxAge: 17, isActive: true },
    { id: 2, name: 'Adherente', minAge: 13, maxAge: 64, isActive: false },
    { id: 3, name: 'Activo mayor', minAge: 18, maxAge: 64, isActive: true },
  ];

  it('solo cuenta las otras categorías activas', () => {
    expect(overlappingCategories(range(14, 20), categories, null).map((c) => c.id)).toEqual([1, 3]);
    expect(overlappingCategories(range(14, 16), categories, 1)).toEqual([]);
  });

  it('nombra cada categoría con su rango', () => {
    expect(overlapMessage([categories[0]])).toBe(
      'Este rango se superpone con Cadete (13 a 17 años).',
    );
    expect(overlapMessage([categories[0], categories[2]])).toBe(
      'Este rango se superpone con Cadete (13 a 17 años) y Activo mayor (18 a 64 años).',
    );
  });
});
