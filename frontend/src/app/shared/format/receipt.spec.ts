import { formatReceiptNumber } from './receipt';

describe('formatReceiptNumber', () => {
  it('completa con ceros hasta 6 dígitos', () => {
    expect(formatReceiptNumber(1)).toBe('000001');
    expect(formatReceiptNumber(1521)).toBe('001521');
  });

  it('no corta los números más largos', () => {
    expect(formatReceiptNumber(1234567)).toBe('1234567');
  });
});
