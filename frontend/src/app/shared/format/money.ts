/**
 * Importe en pesos con punto de miles: `$86.300`. Los centavos se muestran
 * solo cuando no son cero (`$1.200,25`). Negativo: `-$300`.
 */
export function formatMoney(value: number): string {
  const cents = Math.round(Math.abs(value) * 100);
  const integer = Math.floor(cents / 100)
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  const decimals = cents % 100 === 0 ? '' : ',' + String(cents % 100).padStart(2, '0');
  return `${value < 0 && cents > 0 ? '-' : ''}$${integer}${decimals}`;
}

/** Importe para un campo que ya muestra el signo $: `8.500`, `8.500,50`. */
export function formatAmount(value: number): string {
  return formatMoney(value).replace('$', '');
}

/** Lo que entra en la base: diez cifras enteras y dos decimales. */
const MAX_INTEGER_DIGITS = 10;

/**
 * Importe escrito a mano, con o sin punto de miles y con coma decimal
 * (`8500`, `8.500`, `8.500,50`). Vacío es `null`, que no es lo mismo que `0`.
 * Un negativo se devuelve como tal: quien llama decide si lo acepta.
 */
export function parseMoney(text: string): number | null | 'invalid' {
  const value = text.trim();
  if (!value) {
    return null;
  }
  const match = /^(-?)(\d+|\d{1,3}(?:\.\d{3})+)(?:,(\d{1,2}))?$/.exec(value);
  if (!match) {
    return 'invalid';
  }
  const integer = match[2].replaceAll('.', '').replace(/^0+(?=\d)/, '');
  if (integer.length > MAX_INTEGER_DIGITS) {
    return 'invalid';
  }
  const amount = Number(`${integer}.${match[3] ?? '0'}`);
  return match[1] && amount !== 0 ? -amount : amount;
}
