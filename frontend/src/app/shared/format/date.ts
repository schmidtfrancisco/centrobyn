/** Zona de las fechas de negocio del club. */
export const CLUB_TIME_ZONE = 'America/Argentina/Buenos_Aires';

const MONTHS = [
  'Enero',
  'Febrero',
  'Marzo',
  'Abril',
  'Mayo',
  'Junio',
  'Julio',
  'Agosto',
  'Septiembre',
  'Octubre',
  'Noviembre',
  'Diciembre',
];

/** Nombre completo del mes (1 a 12): `Septiembre`. */
export function monthName(month: number): string {
  return MONTHS[month - 1];
}

/** Hoy en la zona del club, como `AAAA-MM-DD`. */
export function todayIso(now: Date = new Date()): string {
  // en-CA formatea como AAAA-MM-DD.
  return new Intl.DateTimeFormat('en-CA', { timeZone: CLUB_TIME_ZONE }).format(now);
}

/** `2026-09-24` → `24/09/2026`. */
export function formatDate(iso: string): string {
  const [year, month, day] = iso.split('-');
  return `${day}/${month}/${year}`;
}

/**
 * Fecha escrita como DD/MM/AAAA → `AAAA-MM-DD`. Vacía es `null`; algo que no
 * es una fecha real (31/02/2026) es `'invalid'`.
 */
export function parseDate(text: string): string | null | 'invalid' {
  const value = text.trim();
  if (!value) {
    return null;
  }
  const match = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(value);
  if (!match) {
    return 'invalid';
  }
  const [day, month, year] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = new Date(Date.UTC(year, month - 1, day));
  if (
    year < 1900 ||
    date.getUTCFullYear() !== year ||
    date.getUTCMonth() !== month - 1 ||
    date.getUTCDate() !== day
  ) {
    return 'invalid';
  }
  return toIso(year, month, day);
}

export function toIso(year: number, month: number, day: number): string {
  return `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

/**
 * Lo que se va escribiendo en un campo de fecha: solo dígitos, con las barras
 * puestas solas (`24092026` → `24/09/2026`).
 */
export function maskDate(raw: string): string {
  const digits = raw.replace(/\D/g, '').slice(0, 8);
  if (digits.length <= 2) {
    return digits;
  }
  if (digits.length <= 4) {
    return `${digits.slice(0, 2)}/${digits.slice(2)}`;
  }
  return `${digits.slice(0, 2)}/${digits.slice(2, 4)}/${digits.slice(4)}`;
}

/** Años cumplidos a una fecha (las dos como `AAAA-MM-DD`). */
export function ageOn(birthIso: string, onIso: string): number {
  const [by, bm, bd] = birthIso.split('-').map(Number);
  const [y, m, d] = onIso.split('-').map(Number);
  return y - by - (m < bm || (m === bm && d < bd) ? 1 : 0);
}
