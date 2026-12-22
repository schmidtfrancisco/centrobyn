import {
  ageOn,
  formatDate,
  formatDateTime,
  formatTimeOrDay,
  maskDate,
  parseDate,
  todayIso,
} from './date';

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

  it('admite años anteriores a 1900 cuando el campo lo permite', () => {
    expect(parseDate('01/02/0001', 1)).toBe('0001-02-01');
    expect(parseDate('29/02/0004', 1)).toBe('0004-02-29');
    expect(parseDate('01/02/0001')).toBe('invalid');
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

  it('muestra un instante con fecha y hora en la zona del club', () => {
    // 20:40 UTC son las 17:40 en Buenos Aires.
    expect(formatDateTime('2026-08-12T20:40:00Z')).toBe('12/08/2026 17:40');
    // 02:30 UTC del 13 todavía es el 12 en el club.
    expect(formatDateTime('2026-08-13T02:30:00Z')).toBe('12/08/2026 23:30');
  });

  it('muestra solo la hora si el instante es de hoy en el club', () => {
    const now = new Date('2026-12-05T15:00:00Z');
    expect(formatTimeOrDay('2026-12-05T21:45:00Z', now)).toBe('18:45');
    expect(formatTimeOrDay('2026-12-06T21:45:00Z', now)).toBe('06/12 18:45');
  });
});
