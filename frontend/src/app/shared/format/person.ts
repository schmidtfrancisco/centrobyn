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

/** Número de documento sin su tipo; los de solo dígitos van con puntos de miles: `31.204.660`. */
export function formatDocumentNumber(number: string): string {
  return /^\d+$/.test(number) ? number.replace(/\B(?=(\d{3})+(?!\d))/g, '.') : number;
}

/** Documento con su tipo: `DNI 31.204.660`. */
export function formatDocument(type: DocumentType | null, number: string): string {
  return `${DOCUMENT_TYPE_SHORT[type ?? 'DNI']} ${formatDocumentNumber(number)}`;
}

/** Cifras del número de socio, para cuando la etiqueta ya dice "N° de socio": `0894`. */
export function memberNumberDigits(memberNumber: number): string {
  return String(memberNumber).padStart(4, '0');
}

/** Número de socio con 4 cifras, completando con ceros: `N° 0894`. Con más cifras, completo. */
export function formatMemberNumber(memberNumber: number): string {
  return `N° ${memberNumberDigits(memberNumber)}`;
}

/** Iniciales del avatar: primera letra del nombre y del apellido (`Sosa Bianchi, Rodrigo` → `RS`). */
export function personInitials(person: { firstName: string; lastName: string }): string {
  return `${person.firstName.trim().charAt(0)}${person.lastName.trim().charAt(0)}`.toUpperCase();
}
