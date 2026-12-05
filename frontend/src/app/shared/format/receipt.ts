/** Número de recibo con 6 dígitos y ceros adelante: `001241`. */
export function formatReceiptNumber(value: number): string {
  return String(value).padStart(6, '0');
}
