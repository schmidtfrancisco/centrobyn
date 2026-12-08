import {
  formatDocument,
  formatDocumentNumber,
  formatMemberNumber,
  formatPerson,
  memberNumberDigits,
  personInitials,
} from './person';

describe('personas', () => {
  it('muestra Apellido, Nombre', () => {
    expect(formatPerson({ firstName: 'Rodrigo', lastName: 'Sosa' })).toBe('Sosa, Rodrigo');
  });

  it('muestra el documento con puntos', () => {
    expect(formatDocument('DNI', '31204660')).toBe('DNI 31.204.660');
    expect(formatDocument('LE', '5123456')).toBe('LE 5.123.456');
    expect(formatDocument('PASSPORT', 'AB123')).toBe('Pasaporte AB123');
    expect(formatDocumentNumber('24905771')).toBe('24.905.771');
  });

  it('completa el número de socio con ceros hasta 4 cifras', () => {
    expect(formatMemberNumber(894)).toBe('N° 0894');
    expect(formatMemberNumber(1848)).toBe('N° 1848');
    expect(formatMemberNumber(12345)).toBe('N° 12345');
    expect(memberNumberDigits(612)).toBe('0612');
  });

  it('arma las iniciales con la primera palabra del nombre y del apellido', () => {
    expect(personInitials({ firstName: 'Rodrigo Emanuel', lastName: 'Sosa Bianchi' })).toBe('RS');
  });
});
