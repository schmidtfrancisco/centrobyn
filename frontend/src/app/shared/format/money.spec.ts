import { formatAmount, formatMoney, parseMoney } from './money';

describe('formatMoney', () => {
  it('usa punto de miles y no muestra centavos en cero', () => {
    expect(formatMoney(86300)).toBe('$86.300');
    expect(formatMoney(1254780)).toBe('$1.254.780');
    expect(formatMoney(0)).toBe('$0');
    expect(formatMoney(1500)).toBe('$1.500');
  });

  it('muestra los centavos cuando no son cero', () => {
    expect(formatMoney(1200.25)).toBe('$1.200,25');
    expect(formatMoney(0.5)).toBe('$0,50');
  });

  it('marca los saldos negativos', () => {
    expect(formatMoney(-299.75)).toBe('-$299,75');
    expect(formatMoney(-0)).toBe('$0');
  });
});

describe('parseMoney', () => {
  it('entiende importes con y sin punto de miles y con coma decimal', () => {
    expect(parseMoney('8500')).toBe(8500);
    expect(parseMoney(' 8.500 ')).toBe(8500);
    expect(parseMoney('1.254.780,5')).toBe(1254780.5);
    expect(parseMoney('0,05')).toBe(0.05);
  });

  it('vacío no es lo mismo que cero', () => {
    expect(parseMoney('  ')).toBeNull();
    expect(parseMoney('0')).toBe(0);
    expect(parseMoney('-0')).toBe(0);
  });

  it('devuelve los negativos como tales', () => {
    expect(parseMoney('-500')).toBe(-500);
  });

  it('rechaza lo que no es un importe o no entra en la base', () => {
    for (const text of ['abc', '8.50', '8500.50', '1,234', '85.00', '$500', '12345678901']) {
      expect(parseMoney(text), text).toBe('invalid');
    }
  });

  it('lee de vuelta lo que escribe formatAmount', () => {
    expect(formatAmount(8500.5)).toBe('8.500,50');
    expect(parseMoney(formatAmount(8500.5))).toBe(8500.5);
  });
});
