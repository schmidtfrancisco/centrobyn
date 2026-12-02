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
