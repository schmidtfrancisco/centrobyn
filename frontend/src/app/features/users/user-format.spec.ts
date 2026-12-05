import { formatRoles, userPersonMeta } from './user-format';

describe('formato de usuarios', () => {
  it('nombra los roles en castellano, separados por un punto medio', () => {
    expect(formatRoles(['STAFF', 'COLLECTOR'])).toBe('Secretaría · Cobrador');
    expect(formatRoles(['ADMIN', 'GATEKEEPER', 'ACCOUNTANT'])).toBe(
      'Administrador · Portero · Contador',
    );
  });

  it('describe a la persona por su documento y si es socia', () => {
    expect(
      userPersonMeta({
        documentType: 'DNI',
        documentNumber: '38402915',
        member: { memberNumber: 1291 },
      }),
    ).toBe('DNI 38.402.915 · Socio N° 1291');
    expect(userPersonMeta({ documentType: null, documentNumber: null, member: null })).toBe(
      'Sin documento · No es socio',
    );
  });
});
