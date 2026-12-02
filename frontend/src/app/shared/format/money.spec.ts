import { formatMoney } from './money';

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
