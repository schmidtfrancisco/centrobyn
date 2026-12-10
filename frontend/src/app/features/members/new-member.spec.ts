import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { formatDate, todayIso } from '../../shared/format/date';
import { memberCategory } from '../member-categories/testing';
import { FamilyGroup, PersonResult } from './members.service';
import { NewMember } from './new-member';
import { SEARCH_DELAY_MS } from './person-search';

const TODAY = todayIso();
const YEAR = Number(TODAY.slice(0, 4));
/** Fecha de nacimiento de alguien de 10 años, como se escribe en el campo. */
const CHILD_BIRTH = `15/03/${YEAR - 10}`;
const CHILD_BIRTH_ISO = `${YEAR - 10}-03-15`;

const ADULT = memberCategory({ id: 1, name: 'Activo mayor', chargesEnrollment: false });
const CADETE = memberCategory({ id: 2, name: 'Cadete', chargesEnrollment: true });
const RETIRED = memberCategory({ id: 3, name: 'Vitalicio', isActive: false });

function person(overrides: Partial<PersonResult> = {}): PersonResult {
  return {
    id: 10,
    firstName: 'Gabriela Noemí',
    lastName: 'Bianchi',
    documentType: 'DNI',
    documentNumber: '31204660',
    birthDate: '1985-05-09',
    email: 'gabi@correo.com',
    phone: '351 602-7734',
    address: null,
    member: null,
    isTeacher: false,
    isGuardian: false,
    thirdParty: null,
    isCollector: false,
    user: null,
    ...overrides,
  };
}

const GROUP: FamilyGroup = {
  id: 7,
  name: 'Sosa Bianchi',
  members: [
    {
      id: 1,
      firstName: 'Lucía Belén',
      lastName: 'Sosa Bianchi',
      memberNumber: 1078,
      status: 'ACTIVE',
    },
    { id: 2, firstName: 'Gustavo', lastName: 'Sosa Bianchi', memberNumber: 894, status: 'ACTIVE' },
  ],
};

describe('NewMember', () => {
  let fixture: ComponentFixture<NewMember>;
  let http: HttpTestingController;
  let el: HTMLElement;

  async function render(): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(NewMember);
    fixture.detectChanges();
    http.expectOne('/api/member-categories').flush([ADULT, CADETE, RETIRED]);
    http.expectOne('/api/members/next-number').flush({ memberNumber: 1848 });
    await settle();
    el = fixture.nativeElement as HTMLElement;
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const text = () => el.textContent!.replace(/\s+/g, ' ');
  const input = (selector: string) => el.querySelector(selector) as HTMLInputElement;
  const button = (label: string) =>
    Array.from(el.querySelectorAll('button')).find((b) =>
      b.textContent!.replace(/\s+/g, ' ').includes(label),
    ) as HTMLButtonElement;
  const confirmButton = () => el.querySelector('button[type="submit"]') as HTMLButtonElement;

  async function type(selector: string, value: string): Promise<void> {
    const field = input(selector);
    field.value = value;
    field.dispatchEvent(new Event('input'));
    field.dispatchEvent(new Event('blur'));
    await settle();
  }

  async function choose(selector: string, value: string): Promise<void> {
    const select = el.querySelector(selector) as HTMLSelectElement;
    select.value = value;
    select.dispatchEvent(new Event('change'));
    await settle();
  }

  async function click(label: string): Promise<void> {
    button(label).click();
    await settle();
  }

  /** Escribe en un buscador y responde la búsqueda. */
  async function search(
    selector: string,
    value: string,
    url: string,
    results: unknown[],
  ): Promise<void> {
    await type(selector, value);
    await new Promise((resolve) => setTimeout(resolve, SEARCH_DELAY_MS + 20));
    http.expectOne((r) => r.urlWithParams === url).flush(results);
    await settle();
  }

  async function fillNewPerson(birth = '01/05/1990'): Promise<void> {
    await click('Crear persona nueva');
    await fillNewPersonFields(birth);
  }

  async function fillNewPersonFields(birth = '01/05/1990'): Promise<void> {
    await type('#ns-nombre', 'Rodrigo Emanuel');
    await type('#ns-apellido', 'Sosa Bianchi');
    await type('#ns-numdoc', '48312905');
    await type('#ns-nac', birth);
  }

  async function confirm(): Promise<void> {
    confirmButton().click();
    await settle();
  }

  async function respondWithProblem(
    status: number,
    code: string,
    details?: Record<string, unknown>,
  ) {
    http
      .expectOne({ method: 'POST', url: '/api/members' })
      .flush(
        { status, title: 'Error', code, ...(details ? { details } : {}) },
        { status, statusText: 'Error' },
      );
    await settle();
  }

  // ---- Valores iniciales ---------------------------------------------------

  it('propone la fecha de hoy y el número siguiente, y solo ofrece categorías activas', async () => {
    await render();
    expect(input('#ns-alta').value).toBe(formatDate(TODAY));
    expect(input('#ns-nsocio').value).toBe('1848');
    const options = Array.from(el.querySelectorAll('#ns-cat option')).map((o) =>
      o.textContent!.trim(),
    );
    expect(options).toEqual(['Elegí una categoría', 'Activo mayor', 'Cadete']);
  });

  it('el número de socio no acepta letras ni símbolos', async () => {
    await render();
    await type('#ns-nsocio', '18a4-8');
    expect(input('#ns-nsocio').value).toBe('1848');
  });

  // ---- Alta de una persona nueva -------------------------------------------

  it('da de alta a una persona nueva adulta, sin responsable ni grupo', async () => {
    await render();
    await fillNewPerson();
    await type('#ns-email', 'rodri@correo.com');
    http.expectOne('/api/people/search?email=rodri@correo.com').flush([]);
    await settle();
    await choose('#ns-cat', '1');
    await type('#ns-alta', '01/08/2026');
    await type('#ns-nsocio', '2001');
    expect(text()).not.toContain('Responsable');
    await confirm();

    const request = http.expectOne({ method: 'POST', url: '/api/members' });
    expect(request.request.body).toEqual({
      personId: null,
      person: {
        firstName: 'Rodrigo Emanuel',
        lastName: 'Sosa Bianchi',
        documentType: 'DNI',
        documentNumber: '48312905',
        birthDate: '1990-05-01',
        email: 'rodri@correo.com',
        phone: null,
        address: null,
      },
      categoryId: 1,
      joinedOn: '2026-08-01',
      memberNumber: 2001,
      guardian: null,
      familyGroup: null,
    });
    request.flush({
      id: 5,
      memberNumber: 2001,
      status: 'ACTIVE',
      joinedOn: '2026-08-01',
      person: { id: 50, firstName: 'Rodrigo Emanuel', lastName: 'Sosa Bianchi' },
      category: { id: 1, name: 'Activo mayor' },
      familyGroup: null,
    });
    await settle();
    expect(text()).toContain('Socio dado de alta');
    expect(text()).toContain('Sosa Bianchi, Rodrigo Emanuel · N° 2001 · Activo mayor');
  });

  it('sin los datos mínimos no confirma y marca los campos que faltan', async () => {
    await render();
    await click('Crear persona nueva');
    await type('#ns-nsocio', '');
    await confirm();

    http.expectNone({ method: 'POST', url: '/api/members' });
    expect(text()).toContain('Ingresá el nombre.');
    expect(text()).toContain('Ingresá el apellido.');
    expect(text()).toContain('Ingresá el número de documento.');
    expect(text()).toContain('Ingresá la fecha de nacimiento.');
    expect(text()).toContain('Elegí una categoría.');
    expect(text()).toContain('Ingresá el número de socio.');
  });

  it('una fecha de alta futura no se puede confirmar', async () => {
    await render();
    await type('#ns-alta', `01/01/${YEAR + 1}`);
    expect(text()).toContain('La fecha de alta no puede ser posterior a hoy.');
  });

  it('avisa si el mail ya lo tiene otra persona y ofrece usarla, sin bloquear', async () => {
    await render();
    await fillNewPerson();
    await type('#ns-email', 'laura@correo.com');
    http
      .expectOne('/api/people/search?email=laura@correo.com')
      .flush([person({ id: 30, firstName: 'Laura', lastName: 'Fernández' })]);
    await settle();

    expect(text()).toContain(
      'Ya existe una persona con este mail: Fernández, Laura. ¿Usar esa persona',
    );
    expect(confirmButton().disabled).toBe(false);
    await click('Usar esta persona');
    expect(text()).toContain('Fernández, Laura');
    expect(input('#ns-nombre')).toBeNull();
  });

  it('documento repetido: dice quién lo tiene y ofrece seleccionarla', async () => {
    await render();
    await fillNewPerson();
    await choose('#ns-cat', '1');
    await confirm();
    await respondWithProblem(409, 'DUPLICATE_DOCUMENT', {
      fields: ['person.documentNumber'],
      person: {
        id: 40,
        firstName: 'María Elena',
        lastName: 'Gauna',
        member: { id: 4, memberNumber: 204 },
      },
    });

    expect(text()).toContain('Este documento ya pertenece a Gauna, María Elena (N° 0204)');
    expect(confirmButton().disabled).toBe(true);
    await click('Seleccionar esta persona');
    http.expectOne('/api/people/search?q=48312905').flush([
      person({
        id: 40,
        firstName: 'María Elena',
        lastName: 'Gauna',
        member: { id: 4, memberNumber: 204, status: 'ACTIVE' },
      }),
    ]);
    await settle();
    expect(text()).toContain('Esta persona ya es socia (N° 0204).');
  });

  const stepDone = (id: string) =>
    el.querySelector(`section[aria-labelledby="${id}"] .bg-success-bg`) !== null;

  it('marca el paso 1 como listo cuando la persona nueva tiene todos los datos', async () => {
    await render();
    await click('Crear persona nueva');
    expect(stepDone('ns-step-person')).toBe(false);
    await fillNewPersonFields();
    expect(stepDone('ns-step-person')).toBe(true);
    await type('#ns-nombre', '');
    expect(stepDone('ns-step-person')).toBe(false);
  });

  it('marca el paso 3 como listo cuando el responsable nuevo tiene todos los datos', async () => {
    await render();
    await fillNewPerson(CHILD_BIRTH);
    await click('Crear persona nueva');
    await type('#r-nombre', 'Gabriela Noemí');
    await type('#r-apellido', 'Bianchi');
    await type('#r-numdoc', '31204660');
    await type('#r-nac', '09/05/1985');
    await type('#r-tel', '351 602-7734');
    expect(stepDone('ns-step-guardian')).toBe(false);
    await type('#r-email', 'gabi@correo.com');
    http.expectOne('/api/people/search?email=gabi@correo.com').flush([]);
    await settle();
    expect(stepDone('ns-step-guardian')).toBe(true);
  });

  // ---- Persona existente ---------------------------------------------------

  it('en el buscador, quien ya es socio no se puede elegir y el dado de baja se reactiva desde su ficha', async () => {
    await render();
    await search('#ns-buscar', 'sosa', '/api/people/search?q=sosa', [
      person({
        id: 1,
        firstName: 'Marcelo',
        lastName: 'Sosa',
        member: { id: 11, memberNumber: 1156, status: 'ACTIVE' },
      }),
      person({
        id: 2,
        firstName: 'Héctor',
        lastName: 'Gauna',
        member: { id: 12, memberNumber: 412, status: 'INACTIVE' },
      }),
      person({ id: 3, isTeacher: true }),
    ]);

    const rows = Array.from(el.querySelectorAll('ul[aria-label="Personas encontradas"] li'));
    expect(rows).toHaveLength(3);
    expect(rows[0].textContent).toContain('Ya es socio');
    expect(rows[0].textContent).toContain('N° 1156');
    expect(rows[0].querySelector('button')).toBeNull();
    expect(rows[1].textContent).toContain('Socio dado de baja');
    expect(rows[1].textContent).toContain('reactivalo desde su ficha');
    expect(rows[2].textContent).toContain('Profesor');
    expect(rows[2].textContent).toContain('DNI 31.204.660 · 09/05/1985');
  });

  it('reutiliza una persona existente y completa solo los datos que le faltan', async () => {
    await render();
    await search('#ns-buscar', 'ferreyra', '/api/people/search?q=ferreyra', [
      person({
        id: 8,
        firstName: 'Ramón',
        lastName: 'Ferreyra',
        documentNumber: null,
        birthDate: null,
      }),
    ]);
    await click('Seleccionar');

    expect(text()).toContain('Sin documento · Sin fecha de nacimiento');
    expect(text()).toContain('A esta persona le faltan datos para ser socio.');
    await choose('#ns-tipodoc', 'LE');
    await type('#ns-numdoc', '5123456');
    await type('#ns-nac', '02/03/1950');
    await choose('#ns-cat', '1');
    await confirm();

    const body = http.expectOne({ method: 'POST', url: '/api/members' }).request.body;
    expect(body.personId).toBe(8);
    expect(body.person).toEqual({
      firstName: null,
      lastName: null,
      documentType: 'LE',
      documentNumber: '5123456',
      birthDate: '1950-03-02',
      email: null,
      phone: null,
      address: null,
    });
  });

  it('si el servidor dice que la persona ya es socia dada de baja, indica reactivarla', async () => {
    await render();
    await search('#ns-buscar', 'gauna', '/api/people/search?q=gauna', [person({ id: 9 })]);
    await click('Seleccionar');
    await choose('#ns-cat', '1');
    await confirm();
    await respondWithProblem(409, 'PERSON_ALREADY_MEMBER', {
      member: { id: 12, memberNumber: 412, status: 'INACTIVE' },
    });

    expect(text()).toContain('reactivalo desde su ficha');
    expect(confirmButton().disabled).toBe(true);
  });

  // ---- Menor, responsable y grupo -------------------------------------------

  it('un menor necesita responsable', async () => {
    await render();
    await fillNewPerson(CHILD_BIRTH);
    await choose('#ns-cat', '1');
    expect(text()).toContain('Responsable');
    await confirm();

    http.expectNone({ method: 'POST', url: '/api/members' });
    expect(text()).toContain('Un socio menor de edad necesita un responsable.');
  });

  it('con responsable existente, sugiere su grupo y manda responsable y grupo', async () => {
    await render();
    await fillNewPerson(CHILD_BIRTH);
    await choose('#ns-cat', '1');
    await search('#ns-resp', 'bianchi', '/api/people/search?q=bianchi', [person({ id: 10 })]);
    await click('Seleccionar');
    http.expectOne('/api/family-groups?guardianPersonId=10').flush([GROUP]);
    await settle();

    expect(text()).toContain('Sosa Bianchi');
    expect(text()).toContain('Sugerido');
    expect(text()).toContain(
      'Sosa Bianchi, Lucía Belén (N° 1078) · Sosa Bianchi, Gustavo (N° 0894)',
    );
    await confirm();

    const body = http.expectOne({ method: 'POST', url: '/api/members' }).request.body;
    expect(body.person.birthDate).toBe(CHILD_BIRTH_ISO);
    expect(body.guardian).toEqual({ personId: 10, person: null, relationship: 'Madre' });
    expect(body.familyGroup).toEqual({ id: 7, name: null });
  });

  it('se puede quitar el grupo sugerido y confirmar sin grupo', async () => {
    await render();
    await fillNewPerson(CHILD_BIRTH);
    await choose('#ns-cat', '1');
    await search('#ns-resp', 'bianchi', '/api/people/search?q=bianchi', [person({ id: 10 })]);
    await click('Seleccionar');
    http.expectOne('/api/family-groups?guardianPersonId=10').flush([GROUP]);
    await settle();
    // El primer «Quitar» es el del responsable; el último, el del grupo.
    const quitar = Array.from(el.querySelectorAll('button')).filter((b) =>
      b.textContent!.includes('Quitar'),
    );
    quitar[quitar.length - 1].click();
    await settle();
    await confirm();

    expect(
      http.expectOne({ method: 'POST', url: '/api/members' }).request.body.familyGroup,
    ).toBeNull();
  });

  it('crea el responsable sin salir del alta: teléfono y mail obligatorios', async () => {
    await render();
    await fillNewPerson(CHILD_BIRTH);
    await choose('#ns-cat', '1');
    await click('Crear persona nueva');
    await type('#r-nombre', 'Gabriela Noemí');
    await type('#r-apellido', 'Bianchi');
    await type('#r-numdoc', '31204660');
    await type('#r-nac', '09/05/1985');
    await confirm();

    http.expectNone({ method: 'POST', url: '/api/members' });
    expect(text()).toContain('Ingresá el email.');
    expect(text()).toContain('Ingresá el teléfono.');

    await type('#r-email', 'gabi@correo.com');
    http.expectOne('/api/people/search?email=gabi@correo.com').flush([]);
    await settle();
    await type('#r-tel', '351 602-7734');
    await confirm();
    expect(http.expectOne({ method: 'POST', url: '/api/members' }).request.body.guardian).toEqual({
      personId: null,
      person: {
        firstName: 'Gabriela Noemí',
        lastName: 'Bianchi',
        documentType: 'DNI',
        documentNumber: '31204660',
        birthDate: '1985-05-09',
        email: 'gabi@correo.com',
        phone: '351 602-7734',
      },
      relationship: 'Madre',
    });
  });

  it('crea un grupo nuevo con el nombre propuesto a partir del apellido, editable', async () => {
    await render();
    await fillNewPerson();
    await choose('#ns-cat', '1');
    await click('Crear grupo familiar nuevo');
    expect(input('#ns-grupo-nombre').value).toBe('Familia Sosa Bianchi');
    await type('#ns-grupo-nombre', 'Los Sosa');
    await confirm();

    expect(
      http.expectOne({ method: 'POST', url: '/api/members' }).request.body.familyGroup,
    ).toEqual({
      id: null,
      name: 'Los Sosa',
    });
  });

  it('muestra los socios de cada grupo al buscar', async () => {
    await render();
    await search('#ns-grupo', 'sosa', '/api/family-groups?search=sosa', [GROUP]);
    expect(text()).toContain('Sosa Bianchi, Lucía Belén (N° 1078)');
  });

  // ---- Inscripción ---------------------------------------------------------

  it('avisa el cargo de inscripción a nombre del responsable de un menor', async () => {
    await render();
    await fillNewPerson(CHILD_BIRTH);
    await choose('#ns-cat', '2');
    http.expectOne('/api/members/enrollment-fee').flush({ amount: 4500 });
    await settle();
    await search('#ns-resp', 'bianchi', '/api/people/search?q=bianchi', [person({ id: 10 })]);
    await click('Seleccionar');
    http.expectOne('/api/family-groups?guardianPersonId=10').flush([]);
    await settle();

    expect(text()).toContain(
      'Se va a generar un cargo de inscripción de $4.500 a nombre de Bianchi, Gabriela Noemí.',
    );
  });

  it('sin concepto de inscripción configurado no deja confirmar', async () => {
    await render();
    await choose('#ns-cat', '2');
    http.expectOne('/api/members/enrollment-fee').flush(
      {
        status: 409,
        title: 'Error',
        code: 'ENROLLMENT_NOT_CONFIGURED',
        details: { reason: 'NOT_SET' },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();

    expect(text()).toContain('falta configurar el concepto de inscripción del club');
    expect(text()).toContain('Ir a Configuración del club');
    expect(confirmButton().disabled).toBe(true);
  });

  it('informa si no hay período abierto, número repetido o categoría desactivada', async () => {
    await render();
    await fillNewPerson();
    await choose('#ns-cat', '1');

    await confirm();
    await respondWithProblem(409, 'NO_OPEN_PERIOD', { year: 2026, month: 9 });
    expect(text()).toContain('el período de Septiembre 2026 no existe o ya se generó');

    await confirm();
    await respondWithProblem(409, 'DUPLICATE_VALUE', { fields: ['memberNumber'] });
    expect(text()).toContain('Ya existe un socio con este número.');

    await type('#ns-nsocio', '1849');
    await confirm();
    await respondWithProblem(409, 'CATEGORY_INACTIVE');
    expect(text()).toContain('Esta categoría se desactivó. Elegí otra.');
    http.expectOne('/api/member-categories').flush([ADULT, CADETE]);
    await settle();
  });
});
