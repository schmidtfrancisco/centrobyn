import { ageOn, formatDate, maskDate, parseDate, todayIso } from './date';

describe('fechas', () => {
  it('formatea y lee DD/MM/AAAA', () => {
    expect(formatDate('2026-09-04')).toBe('04/09/2026');
    expect(parseDate('4/9/2026')).toBe('2026-09-04');
    expect(parseDate('  ')).toBeNull();
  });

  it('rechaza lo que no es una fecha real', () => {
    expect(parseDate('31/02/2026')).toBe('invalid');
    expect(parseDate('2026-09-04')).toBe('invalid');
    expect(parseDate('10/10/26')).toBe('invalid');
  });

  it('pone las barras solas mientras se escribe', () => {
    expect(maskDate('24')).toBe('24');
    expect(maskDate('2409')).toBe('24/09');
    expect(maskDate('24092026')).toBe('24/09/2026');
    expect(maskDate('24/09/2026x9')).toBe('24/09/2026');
  });

  it('calcula los años cumplidos', () => {
    expect(ageOn('2008-09-11', '2026-09-10')).toBe(17);
    expect(ageOn('2008-09-10', '2026-09-10')).toBe(18);
  });

  it('hoy es la fecha de Argentina, no la de UTC', () => {
    // 02:00 UTC del 11/09 = 23:00 del 10/09 en Argentina.
    expect(todayIso(new Date('2026-09-11T02:00:00Z'))).toBe('2026-09-10');
  });
});
