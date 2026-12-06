/** Colores que se sugieren para una disciplina; se puede elegir cualquier otro. */
export const SUGGESTED_COLORS = [
  '#1D4ED8',
  '#0369A1',
  '#0F766E',
  '#15803D',
  '#A16207',
  '#C2410C',
  '#B91C1C',
  '#BE185D',
  '#7E22CE',
  '#525252',
];

/** Tono de 0 a 360; saturación y brillo de 0 a 1. */
export interface Hsv {
  h: number;
  s: number;
  v: number;
}

/** `#RRGGBB` en mayúsculas, con o sin `#` al escribirlo; `null` si no es un color. */
export function normalizeHex(text: string): string | null {
  const match = /^#?([0-9a-f]{6})$/i.exec(text.trim());
  return match ? `#${match[1].toUpperCase()}` : null;
}

/** Rojo, verde y azul, de 0 a 1. */
function toRgb(hex: string): [number, number, number] {
  const value = parseInt(hex.slice(1), 16);
  return [(value >> 16) / 255, ((value >> 8) & 255) / 255, (value & 255) / 255];
}

export function hexToHsv(hex: string): Hsv {
  const [r, g, b] = toRgb(hex);
  const v = Math.max(r, g, b);
  const range = v - Math.min(r, g, b);
  let h = 0;
  if (range > 0) {
    if (v === r) {
      h = ((g - b) / range + 6) % 6;
    } else if (v === g) {
      h = (b - r) / range + 2;
    } else {
      h = (r - g) / range + 4;
    }
  }
  return { h: h * 60, s: v === 0 ? 0 : range / v, v };
}

export function hsvToHex({ h, s, v }: Hsv): string {
  const channel = (n: number) => {
    const k = (n + h / 60) % 6;
    const value = v - v * s * Math.max(0, Math.min(k, 4 - k, 1));
    return Math.round(value * 255)
      .toString(16)
      .padStart(2, '0');
  };
  return `#${channel(5)}${channel(3)}${channel(1)}`.toUpperCase();
}

/** Contraste mínimo de un ícono contra el fondo (WCAG). */
const MIN_CONTRAST = 3;

/** Si un ícono de este color casi no se ve sobre blanco (contraste menor a 3:1). */
export function isHardToSee(hex: string): boolean {
  const [r, g, b] = toRgb(hex).map((c) =>
    c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4,
  );
  const luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
  return 1.05 / (luminance + 0.05) < MIN_CONTRAST;
}
