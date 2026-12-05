/** Lo que se escribió en el campo CUIT, sin espacios alrededor ni guiones. */
export function taxIdDigits(value: string): string {
  return value.trim().replace(/-/g, '');
}

/** Un CUIT válido tiene exactamente 11 números, sin contar los guiones. Vacío también vale: es opcional. */
export function isValidTaxId(value: string): boolean {
  const digits = taxIdDigits(value);
  return digits === '' || /^\d{11}$/.test(digits);
}

/** CUIT con guiones: `30714523986` → `30-71452398-6`. Si no tiene 11 números, tal cual. */
export function formatTaxId(value: string): string {
  const digits = taxIdDigits(value);
  return /^\d{11}$/.test(digits)
    ? `${digits.slice(0, 2)}-${digits.slice(2, 10)}-${digits.slice(10)}`
    : value.trim();
}
