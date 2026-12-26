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
export function parseDate(text: string, minYear = 1900): string | null | 'invalid' {
  const value = text.trim();
  if (!value) {
    return null;
  }
  const match = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(value);
  if (!match) {
    return 'invalid';
  }
  const [day, month, year] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = new Date(0);
  date.setUTCFullYear(year, month - 1, day);
  if (
    year < minYear ||
    date.getUTCFullYear() !== year ||
    date.getUTCMonth() !== month - 1 ||
    date.getUTCDate() !== day
  ) {
    return 'invalid';
  }
  return toIso(year, month, day);
}

export function toIso(year: number, month: number, day: number): string {
  return `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

function lastDayOf(year: number, month: number): string {
  return toIso(year, month, new Date(Date.UTC(year, month, 0)).getUTCDate());
}

/** Del primer al último día del mes en curso, como se escriben en los campos. */
export function currentMonth(): { from: string; to: string } {
  const [year, month] = todayIso().split('-').map(Number);
  return { from: formatDate(toIso(year, month, 1)), to: formatDate(lastDayOf(year, month)) };
}

/** `Julio 2026` si es un mes completo; si no, `05/07/2026 – 20/07/2026`. */
export function describePeriod(from: string, to: string): string {
  const [year, month] = from.split('-').map(Number);
  return from === toIso(year, month, 1) && to === lastDayOf(year, month)
    ? `${monthName(month)} ${year}`
    : `${formatDate(from)} – ${formatDate(to)}`;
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

/** Días de una fecha a otra (las dos como `AAAA-MM-DD`); negativos si la segunda es anterior. */
export function daysBetween(fromIso: string, untilIso: string): number {
  return (Date.parse(untilIso) - Date.parse(fromIso)) / 86_400_000;
}

/** Años cumplidos a una fecha (las dos como `AAAA-MM-DD`). */
export function ageOn(birthIso: string, onIso: string): number {
  const [by, bm, bd] = birthIso.split('-').map(Number);
  const [y, m, d] = onIso.split('-').map(Number);
  return y - by - (m < bm || (m === bm && d < bd) ? 1 : 0);
}

const CLUB_DATE_TIME = new Intl.DateTimeFormat('es-AR', {
  timeZone: CLUB_TIME_ZONE,
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
});

/** Las partes de un instante en la zona del club, con dos cifras. */
function clubParts(instant: string): Record<'day' | 'month' | 'year' | 'hour' | 'minute', string> {
  const parts = Object.fromEntries(
    CLUB_DATE_TIME.formatToParts(new Date(instant)).map((part) => [part.type, part.value]),
  );
  return {
    day: parts['day'],
    month: parts['month'],
    year: parts['year'],
    hour: parts['hour'],
    minute: parts['minute'],
  };
}

/** Instante → `12/08/2026 17:40`, en la hora del club. */
export function formatDateTime(instant: string): string {
  const p = clubParts(instant);
  return `${p.day}/${p.month}/${p.year} ${p.hour}:${p.minute}`;
}

/** Instante → `18:45` si es hoy en el club; si no, `13/12 18:45`. */
export function formatTimeOrDay(instant: string, now: Date = new Date()): string {
  const p = clubParts(instant);
  const today = todayIso(now);
  const time = `${p.hour}:${p.minute}`;
  return `${p.year}-${p.month}-${p.day}` === today ? time : `${p.day}/${p.month} ${time}`;
}
