/** Persona como se muestra en todas las pantallas: `Apellido, Nombre`. */
export function formatPerson(person: { firstName: string; lastName: string }): string {
  return `${person.lastName}, ${person.firstName}`;
}

export type DocumentType = 'DNI' | 'LC' | 'LE' | 'CI' | 'PASSPORT';

/** Nombre de cada tipo de documento en los desplegables. */
export const DOCUMENT_TYPE_LABELS: Record<DocumentType, string> = {
  DNI: 'DNI',
  LC: 'Libreta cívica',
  LE: 'Libreta de enrolamiento',
  CI: 'Cédula de identidad',
  PASSPORT: 'Pasaporte',
};

/** Abreviatura que precede al número: `DNI 31.204.660`. */
const DOCUMENT_TYPE_SHORT: Record<DocumentType, string> = {
  DNI: 'DNI',
  LC: 'LC',
  LE: 'LE',
  CI: 'CI',
  PASSPORT: 'Pasaporte',
};

/** Documento con su tipo; los números de solo dígitos van con puntos de miles. */
export function formatDocument(type: DocumentType | null, number: string): string {
  const pretty = /^\d+$/.test(number) ? number.replace(/\B(?=(\d{3})+(?!\d))/g, '.') : number;
  return `${DOCUMENT_TYPE_SHORT[type ?? 'DNI']} ${pretty}`;
}

/** Número de socio con 4 cifras, completando con ceros: `N° 0894`. Con más cifras, completo. */
export function formatMemberNumber(memberNumber: number): string {
  return `N° ${String(memberNumber).padStart(4, '0')}`;
}
