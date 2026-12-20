/**
 * El período de los reportes: los campos desde y hasta se escriben en
 * `DD/MM/AAAA` y se piden en `AAAA-MM-DD`.
 */
import { formatDate, monthName, parseDate, toIso, todayIso } from '../../shared/format/date';

function lastDayOf(year: number, month: number): string {
  return toIso(year, month, new Date(Date.UTC(year, month, 0)).getUTCDate());
}

/** Del primer al último día del mes en curso, como se escriben en los campos. */
export function currentMonth(): { from: string; to: string } {
  const [year, month] = todayIso().split('-').map(Number);
  return { from: formatDate(toIso(year, month, 1)), to: formatDate(lastDayOf(year, month)) };
}

/** `AAAA-MM-DD`, o `null` si falta o no es válida. */
export function validDate(text: string): string | null {
  const date = parseDate(text);
  return date === 'invalid' ? null : date;
}

/** Una fecha a medio escribir se marca recién al salir del campo. */
export function dateError(text: string, left: boolean): string | null {
  const complete = text.length === 'DD/MM/AAAA'.length;
  if (validDate(text) !== null || (!complete && !left)) {
    return null;
  }
  return text ? 'La fecha no es válida.' : 'Ingresá una fecha.';
}

/** `Julio 2026` si es un mes completo; si no, `05/07/2026 – 20/07/2026`. */
export function describePeriod(from: string, to: string): string {
  const [year, month] = from.split('-').map(Number);
  return from === toIso(year, month, 1) && to === lastDayOf(year, month)
    ? `${monthName(month)} ${year}`
    : `${formatDate(from)} – ${formatDate(to)}`;
}
