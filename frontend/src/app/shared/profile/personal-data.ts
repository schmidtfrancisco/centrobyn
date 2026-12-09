import {
  LucideCake,
  LucideIdCard,
  LucideMail,
  LucideMapPin,
  LucidePhone,
  type LucideIcon,
} from '@lucide/angular';
import { ageOn, formatDate, todayIso } from '../format/date';
import { DOCUMENT_TYPE_LABELS, DocumentType, formatDocumentNumber } from '../format/person';

/** La persona de una ficha, tal como la devuelve la API. */
export interface ProfilePerson {
  id: number;
  firstName: string;
  lastName: string;
  documentType: DocumentType | null;
  documentNumber: string | null;
  birthDate: string | null;
  email: string | null;
  phone: string | null;
  address: string | null;
}

/** Un dato personal; sin `value`, se dice que falta. */
export interface PersonalDatum {
  label: string;
  icon: LucideIcon;
  value: string | null;
  note?: string;
  wide?: boolean;
}

/** Los datos personales que muestra una ficha, en orden. */
export function personalData(person: ProfilePerson): PersonalDatum[] {
  const { documentNumber, documentType, birthDate } = person;
  const age = birthDate ? ageOn(birthDate, todayIso()) : null;
  return [
    {
      label: documentNumber ? DOCUMENT_TYPE_LABELS[documentType ?? 'DNI'] : 'Documento',
      icon: LucideIdCard,
      value: documentNumber && formatDocumentNumber(documentNumber),
    },
    {
      label: 'Fecha de nacimiento',
      icon: LucideCake,
      value: birthDate && formatDate(birthDate),
      note: age === null ? undefined : `(${age} ${age === 1 ? 'año' : 'años'})`,
    },
    { label: 'Teléfono', icon: LucidePhone, value: person.phone },
    { label: 'Email', icon: LucideMail, value: person.email },
    { label: 'Dirección', icon: LucideMapPin, value: person.address, wide: true },
  ];
}
