/** Persona como se muestra en todas las pantallas: `Apellido, Nombre`. */
export function formatPerson(person: { firstName: string; lastName: string }): string {
  return `${person.lastName}, ${person.firstName}`;
}
