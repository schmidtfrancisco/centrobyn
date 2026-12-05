import { formatTaxId, isValidTaxId, taxIdDigits } from './tax-id';

describe('CUIT', () => {
  it('se muestra con guiones', () => {
    expect(formatTaxId('30714523986')).toBe('30-71452398-6');
    expect(formatTaxId(' 30-71452398-6 ')).toBe('30-71452398-6');
  });

  it('si no tiene 11 números, queda como se escribió', () => {
    expect(formatTaxId('3071452398')).toBe('3071452398');
  });

  it('tiene que tener exactamente 11 números, con o sin guiones', () => {
    expect(isValidTaxId('30714523986')).toBe(true);
    expect(isValidTaxId('30-71452398-6')).toBe(true);
    expect(isValidTaxId('')).toBe(true);
    expect(isValidTaxId('30-7145239-6')).toBe(false);
    expect(isValidTaxId('3071452398A')).toBe(false);
    expect(isValidTaxId('30 71452398 6')).toBe(false);
  });

  it('se guarda solo con los números', () => {
    expect(taxIdDigits(' 30-71452398-6 ')).toBe('30714523986');
  });
});
