const UNITS = [
  '',
  'uno',
  'dos',
  'tres',
  'cuatro',
  'cinco',
  'seis',
  'siete',
  'ocho',
  'nueve',
  'diez',
  'once',
  'doce',
  'trece',
  'catorce',
  'quince',
  'dieciséis',
  'diecisiete',
  'dieciocho',
  'diecinueve',
  'veinte',
  'veintiuno',
  'veintidós',
  'veintitrés',
  'veinticuatro',
  'veinticinco',
  'veintiséis',
  'veintisiete',
  'veintiocho',
  'veintinueve',
];
const TENS = [
  '',
  '',
  '',
  'treinta',
  'cuarenta',
  'cincuenta',
  'sesenta',
  'setenta',
  'ochenta',
  'noventa',
];
const HUNDREDS = [
  '',
  'ciento',
  'doscientos',
  'trescientos',
  'cuatrocientos',
  'quinientos',
  'seiscientos',
  'setecientos',
  'ochocientos',
  'novecientos',
];

/** De 1 a 999. */
function belowThousand(value: number): string {
  if (value === 100) {
    return 'cien';
  }
  const rest = value % 100;
  const tens =
    rest < 30
      ? UNITS[rest]
      : TENS[Math.floor(rest / 10)] + (rest % 10 ? ` y ${UNITS[rest % 10]}` : '');
  return [HUNDREDS[Math.floor(value / 100)], tens].filter(Boolean).join(' ');
}

/** «uno» se acorta delante de otra palabra: «veintiún mil», «treinta y un millones». */
function shorten(words: string): string {
  return words.replace(/veintiuno$/, 'veintiún').replace(/uno$/, 'un');
}

/** De 1 a 999.999. */
function belowMillion(value: number): string {
  const thousands = Math.floor(value / 1000);
  const rest = value % 1000;
  return [
    thousands === 0 ? '' : thousands === 1 ? 'mil' : `${shorten(belowThousand(thousands))} mil`,
    rest === 0 ? '' : belowThousand(rest),
  ]
    .filter(Boolean)
    .join(' ');
}

/**
 * Importe en letras para el recibo: `17000` → `diecisiete mil`. Los centavos
 * van solo si los hay: `ocho mil quinientos con 50/100`.
 */
export function moneyInWords(amount: number): string {
  const cents = Math.round(amount * 100);
  const integer = Math.floor(cents / 100);
  const millions = Math.floor(integer / 1_000_000);
  const rest = integer % 1_000_000;
  const words =
    [
      millions === 0
        ? ''
        : millions === 1
          ? 'un millón'
          : `${shorten(belowMillion(millions))} millones`,
      rest === 0 ? '' : belowMillion(rest),
    ]
      .filter(Boolean)
      .join(' ') || 'cero';
  return cents % 100 === 0 ? words : `${words} con ${String(cents % 100).padStart(2, '0')}/100`;
}
