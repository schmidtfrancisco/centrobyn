import { SUGGESTED_COLORS, hexToHsv, hsvToHex, isHardToSee, normalizeHex } from './color';

describe('color', () => {
  it('pasa de hexadecimal a HSV y vuelve al mismo color', () => {
    for (const hex of [...SUGGESTED_COLORS, '#0E7490', '#000000', '#FFFFFF', '#FF00FF']) {
      expect(hsvToHex(hexToHsv(hex))).toBe(hex);
    }
    expect(hexToHsv('#00FF00')).toEqual({ h: 120, s: 1, v: 1 });
  });

  it('normaliza el código escrito y descarta lo que no es un color', () => {
    expect(normalizeHex(' 0e7490 ')).toBe('#0E7490');
    expect(normalizeHex('#0e7490')).toBe('#0E7490');
    expect(normalizeHex('#FFF')).toBeNull();
    expect(normalizeHex('verde')).toBeNull();
  });

  it('avisa solo de los colores que se ven poco sobre blanco', () => {
    expect(isHardToSee('#FDE047')).toBe(true);
    expect(isHardToSee('#7DD3FC')).toBe(true);
    expect(SUGGESTED_COLORS.some(isHardToSee)).toBe(false);
  });
});
