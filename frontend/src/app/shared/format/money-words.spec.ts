import { moneyInWords } from './money-words';

describe('moneyInWords', () => {
  it.each([
    [0.5, 'cero con 50/100'],
    [1, 'uno'],
    [21, 'veintiuno'],
    [100, 'cien'],
    [101, 'ciento uno'],
    [1000, 'mil'],
    [4900, 'cuatro mil novecientos'],
    [8500.5, 'ocho mil quinientos con 50/100'],
    [17000, 'diecisiete mil'],
    [21000, 'veintiún mil'],
    [31745, 'treinta y un mil setecientos cuarenta y cinco'],
    [100000, 'cien mil'],
    [1_000_000, 'un millón'],
    [1_200_016, 'un millón doscientos mil dieciséis'],
    [21_000_001, 'veintiún millones uno'],
    [1_500_000_000, 'mil quinientos millones'],
  ])('%d → %s', (amount, words) => {
    expect(moneyInWords(amount)).toBe(words);
  });
});
