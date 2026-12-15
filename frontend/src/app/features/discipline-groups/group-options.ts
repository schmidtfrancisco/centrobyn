import { GroupGender } from './discipline-groups.service';

export const GENDERS: { value: GroupGender; label: string }[] = [
  { value: 'MIXED', label: 'Mixto' },
  { value: 'FEMALE', label: 'Femenino' },
  { value: 'MALE', label: 'Masculino' },
];

/** Los meses de cobro, del 1 al 12. */
export const MONTHS = [
  ['Ene', 'Enero'],
  ['Feb', 'Febrero'],
  ['Mar', 'Marzo'],
  ['Abr', 'Abril'],
  ['May', 'Mayo'],
  ['Jun', 'Junio'],
  ['Jul', 'Julio'],
  ['Ago', 'Agosto'],
  ['Sep', 'Septiembre'],
  ['Oct', 'Octubre'],
  ['Nov', 'Noviembre'],
  ['Dic', 'Diciembre'],
].map(([label, name], index) => ({ value: index + 1, label, name }));
