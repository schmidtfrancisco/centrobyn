/**
 * El período de los reportes: los campos desde y hasta se escriben en
 * `DD/MM/AAAA` y se piden en `AAAA-MM-DD`.
 */
import { parseDate } from '../../shared/format/date';

export { currentMonth, describePeriod } from '../../shared/format/date';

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
