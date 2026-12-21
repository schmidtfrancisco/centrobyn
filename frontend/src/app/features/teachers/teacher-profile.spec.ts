import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ageOn, todayIso } from '../../shared/format/date';
import { TeacherCollections } from '../collections/collections.service';
import { TeacherProfilePage } from './teacher-profile';
import { TeacherProfile } from './teachers.service';

const VOLLEY = { id: 3, name: 'Vóley', icon: 'tabler:ball-volleyball', colorHex: '#E8145F' };
const SWIMMING = { id: 4, name: 'Natación', icon: 'tabler:swimming', colorHex: '#17B7D1' };

const PERSON: TeacherProfile['person'] = {
  id: 50,
  firstName: 'Mariano Andrés',
  lastName: 'Villalba',
  documentType: 'DNI',
  documentNumber: '31442087',
  birthDate: '1985-05-22',
  email: 'mariano.villalba@correo.com.ar',
  phone: '351 15 618-4402',
  address: 'Av. Colón 2310',
};

function profile(overrides: Partial<TeacherProfile> = {}): TeacherProfile {
  return {
    id: 5,
    isActive: true,
    hiredOn: '2021-03-01',
    notes: 'Disponible martes y jueves.',
    person: PERSON,
    thirdParty: { id: 31, legalName: 'Villalba Mariano', isActive: true },
    otherRoles: ['MEMBER', 'GUARDIAN'],
    ...overrides,
  };
}

const COLLECTIONS: TeacherCollections = {
  month: '2026-09',
  totalAmount: 89900,
  teacherGroups: [
    { id: 1, name: 'Sub-14 masculino', discipline: { id: 3, name: 'Vóley' }, role: 'HEAD' },
    { id: 2, name: 'Pre-competitivo', discipline: { id: 4, name: 'Natación' }, role: 'ASSISTANT' },
  ],
  groups: [],
};

describe('TeacherProfilePage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  async function open(): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'profesores/:id', component: TeacherProfilePage },
          { path: '**', children: [] },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create('/profesores/5');
  }

  async function render(teacher: TeacherProfile): Promise<void> {
    await open();
    http.expectOne('/api/teachers/5').flush(teacher);
    await settle();
    http.expectOne('/api/teachers/5/collections').flush(COLLECTIONS);
    await settle();
  }

  /** Lo que pide la solapa Cobros por grupo al abrirse. */
  async function flushCollections(data = COLLECTIONS): Promise<void> {
    http.expectOne('/api/disciplines').flush([]);
    http.expectOne(`/api/teachers/5/collections?month=${todayIso().slice(0, 7)}`).flush(data);
    await settle();
  }

  async function fail(status: number, code: string): Promise<void> {
    await open();
    http
      .expectOne('/api/teachers/5')
      .flush({ status, title: '', code }, { status, statusText: code });
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  afterEach(() => http.verify());

  const clean = (element: Element | null) =>
    element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const el = () => harness.fixture.nativeElement as HTMLElement;
  const header = () => el().querySelector('[data-testid="full-header"]') as HTMLElement;
  const compactHeader = () => el().querySelector('[data-testid="compact-header"]') as HTMLElement;
  const panel = () => el().querySelector('[role="tabpanel"]') as HTMLElement;
  const tabs = () => Array.from(el().querySelectorAll<HTMLElement>('[role="tab"]'));
  const dialog = () => el().querySelector('[role="dialog"]');
  const find = (root: Element, label: string) =>
    Array.from(root.querySelectorAll<HTMLElement>('a, button')).find((e) =>
      clean(e).startsWith(label),
    );

  async function openTab(label: string): Promise<void> {
    tabs()
      .find((tab) => clean(tab) === label)!
      .click();
    await settle();
  }

  /** Los títulos de las acciones de la solapa, en orden. */
  const actionLabels = () =>
    Array.from(panel().querySelectorAll('a, button')).map((e) =>
      clean(e.querySelector('.truncate')),
    );

  it('muestra los datos personales, el estado, la contratación y las notas', async () => {
    await render(profile());
    const head = clean(header());
    expect(head).toContain('MV');
    expect(head).toContain('Villalba, Mariano Andrés');
    expect(head).toContain('Activo');
    expect(head).toContain('Contratado desde 01/03/2021');

    const age = ageOn('1985-05-22', todayIso());
    expect(Array.from(panel().querySelectorAll('dt')).map(clean)).toEqual([
      'DNI',
      'Fecha de nacimiento',
      'Teléfono',
      'Email',
      'Dirección',
    ]);
    expect(
      Array.from(panel().querySelectorAll('dd')).map((dd) => clean(dd).replace(/\s/g, '')),
    ).toEqual([
      '31.442.087',
      `22/05/1985(${age}años)`,
      '35115618-4402',
      'mariano.villalba@correo.com.ar',
      'Av.Colón2310',
    ]);
    expect(clean(panel())).toContain('Disponible martes y jueves.');
  });

  it('dice qué datos faltan, y sin fecha de contratación no la muestra', async () => {
    await render(
      profile({
        hiredOn: null,
        notes: null,
        person: {
          ...PERSON,
          documentType: null,
          documentNumber: null,
          birthDate: null,
          email: null,
          phone: null,
          address: null,
        },
      }),
    );
    expect(clean(el())).not.toContain('Contratado desde');
    expect(Array.from(panel().querySelectorAll('dd')).map(clean)).toEqual(
      Array(5).fill('Sin cargar'),
    );
    expect(clean(panel())).toContain('Sin notas');
  });

  it('la vista principal no tiene nada editable', async () => {
    await render(profile());
    expect(el().querySelectorAll('input, select, textarea, [contenteditable]')).toHaveLength(0);
    expect(panel().querySelectorAll('a, button')).toHaveLength(0);
  });

  it('tiene una solapa por sección, con sus acciones en cada una', async () => {
    await render(profile());
    expect(tabs().map(clean)).toEqual([
      'Datos',
      'Grupos',
      'Sueldos',
      'Cobros por grupo',
      'Acciones',
    ]);
    await openTab('Grupos');
    expect(find(panel(), 'Asignar a un grupo')).toBeTruthy();
    await openTab('Sueldos');
    expect(find(panel(), 'Registrar pago de sueldo')).toBeTruthy();
    await openTab('Cobros por grupo');
    await flushCollections();
    expect(find(panel(), 'Exportar')).toBeTruthy();
  });

  // ---- US-103: cobrado este mes ---------------------------------------------

  const collected = () => clean(el().querySelector('[data-testid="collected"]'));

  it('muestra lo cobrado en el mes en todos los grupos que da, y lo actualiza con la solapa', async () => {
    await render(profile());
    expect(collected()).toContain('Cobrado este mes');
    expect(collected()).toContain('$89.900');
    expect(collected()).toContain('Septiembre 2026 · los 2 grupos que da');
    await openTab('Cobros por grupo');
    await flushCollections({ ...COLLECTIONS, totalAmount: 78400 });
    expect(collected()).toContain('$78.400');
  });

  it('si no se puede calcular lo cobrado, la ficha se ve igual', async () => {
    await open();
    http.expectOne('/api/teachers/5').flush(profile());
    await settle();
    expect(collected()).toContain('Calculando…');
    http
      .expectOne('/api/teachers/5/collections')
      .flush(null, { status: 500, statusText: 'INTERNAL' });
    await settle();
    expect(collected()).toContain('No pudimos calcularlo');
    expect(clean(header())).toContain('Villalba, Mariano Andrés');
  });

  it('ofrece todas las acciones de un profesor activo, y editar en el encabezado', async () => {
    await render(profile());
    expect(find(header(), 'Editar')).toBeTruthy();
    await openTab('Acciones');
    expect(actionLabels()).toEqual([
      'Registrar pago de sueldo',
      'Asignar a un grupo',
      'Editar',
      'Desactivar',
    ]);
  });

  it('a un profesor inactivo le ofrece reactivarlo, y en ningún lado asignarlo ni desactivarlo', async () => {
    await render(profile({ isActive: false }));
    expect(clean(header())).toContain('Inactivo');
    expect(find(header(), 'Editar')).toBeTruthy();
    for (const tab of tabs().map(clean)) {
      await openTab(tab);
      if (tab === 'Cobros por grupo') {
        await flushCollections();
      }
      expect(clean(el())).not.toContain('Asignar');
      expect(clean(el())).not.toContain('Desactivar');
    }
    expect(actionLabels()).toEqual(['Registrar pago de sueldo', 'Editar', 'Reactivar']);
  });

  it('registrar un sueldo lleva al registro de gastos con el tercero cargado', async () => {
    await render(profile());
    await openTab('Sueldos');
    expect(find(panel(), 'Registrar pago')!.getAttribute('href')).toBe(
      '/movimientos/nuevo-gasto?tercero=31',
    );
    await openTab('Acciones');
    find(panel(), 'Registrar pago')!.click();
    await settle();
    expect(TestBed.inject(Router).url).toBe('/movimientos/nuevo-gasto?tercero=31');
  });

  it.each([
    ['no es tercero', null],
    ['es un tercero inactivo', { id: 31, legalName: 'Villalba Mariano', isActive: false }],
  ])('si %s, registrar un sueldo no precarga a nadie', async (_, thirdParty) => {
    await render(profile({ thirdParty }));
    await openTab('Acciones');
    expect(find(panel(), 'Registrar pago')!.getAttribute('href')).toBe('/movimientos/nuevo-gasto');
  });

  it('las acciones de otras historias abren su modal provisorio con el profesor cargado', async () => {
    await render(profile());
    await openTab('Acciones');
    find(panel(), 'Asignar a un grupo')!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Asignar a un grupo');
    expect(clean(dialog())).toContain('Villalba, Mariano Andrés');
    button(dialog()!, 'Cerrar').click();
    await settle();
    expect(dialog()).toBeNull();
  });

  // ---- US-25: editar, desactivar y reactivar ------------------------------

  const button = (root: Element, label: string) =>
    Array.from(root.querySelectorAll<HTMLButtonElement>('button')).find((b) => clean(b) === label)!;
  const field = (id: string) => dialog()!.querySelector<HTMLInputElement>('#' + id)!;

  async function type(id: string, value: string): Promise<void> {
    const input = field(id);
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await settle();
  }

  it('«Editar» abre el modal con los datos cargados y avisa los otros roles de la persona', async () => {
    await render(profile());
    find(header(), 'Editar')!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Editar profesor');
    expect(field('tp-nombre').value).toBe('Mariano Andrés');
    expect(field('tp-apellido').value).toBe('Villalba');
    expect(field('tp-numdoc').value).toBe('31442087');
    expect(field('tp-nac').value).toBe('22/05/1985');
    expect(field('tp-ingreso').value).toBe('01/03/2021');
    expect(dialog()!.querySelector<HTMLTextAreaElement>('#tp-notas')!.value).toBe(
      'Disponible martes y jueves.',
    );
    expect(clean(dialog()!.querySelector('[role="status"]'))).toBe(
      'Estos datos son de la persona, no solo del profesor. Si los cambiás, también cambian en ' +
        'sus otros roles en el club: socio y responsable de un socio.',
    );
    button(dialog()!, 'Cancelar').click();
    await settle();
    expect(dialog()).toBeNull();
  });

  it('si la persona solo es profesor, la edición no muestra el aviso', async () => {
    await render(profile({ otherRoles: [] }));
    await openTab('Acciones');
    find(panel(), 'Editar')!.click();
    await settle();
    expect(dialog()!.querySelector('[role="status"]')).toBeNull();
  });

  it('guardar la edición manda los datos corregidos y actualiza la ficha', async () => {
    await render(profile());
    find(header(), 'Editar')!.click();
    await settle();
    await type('tp-apellido', 'Villalba Ruiz');
    await type('tp-ingreso', '15/03/2021');
    button(dialog()!, 'Guardar cambios').click();
    await settle();

    const request = http.expectOne({ method: 'PUT', url: '/api/teachers/5' });
    expect(request.request.body).toEqual({
      person: {
        firstName: 'Mariano Andrés',
        lastName: 'Villalba Ruiz',
        documentType: 'DNI',
        documentNumber: '31442087',
        birthDate: '1985-05-22',
        email: 'mariano.villalba@correo.com.ar',
        phone: '351 15 618-4402',
        address: 'Av. Colón 2310',
      },
      hiredOn: '2021-03-15',
      notes: 'Disponible martes y jueves.',
    });
    request.flush(
      profile({ hiredOn: '2021-03-15', person: { ...PERSON, lastName: 'Villalba Ruiz' } }),
    );
    await settle();
    expect(dialog()).toBeNull();
    expect(clean(header())).toContain('Villalba Ruiz, Mariano Andrés');
    expect(clean(header())).toContain('Contratado desde 15/03/2021');
  });

  it('la edición rechaza un documento que ya tiene otra persona', async () => {
    await render(profile());
    find(header(), 'Editar')!.click();
    await settle();
    await type('tp-numdoc', '27631044');
    button(dialog()!, 'Guardar cambios').click();
    await settle();
    http.expectOne({ method: 'PUT', url: '/api/teachers/5' }).flush(
      {
        status: 409,
        title: '',
        code: 'DUPLICATE_DOCUMENT',
        details: {
          fields: ['person.documentNumber'],
          person: { id: 77, firstName: 'Claudia Beatriz', lastName: 'Pereyra' },
        },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
    expect(clean(dialog())).toContain(
      'Ya existe una persona con DNI 27.631.044: Pereyra, Claudia Beatriz.',
    );
    // Se está editando a alguien que ya existe: no se ofrece usar a la otra persona.
    expect(clean(dialog())).not.toContain('Usar esta persona');
    expect(button(dialog()!, 'Guardar cambios').disabled).toBe(true);
  });

  it('la edición no deja guardar una fecha de ingreso futura', async () => {
    await render(profile());
    find(header(), 'Editar')!.click();
    await settle();
    await type('tp-ingreso', '01/01/2999');
    expect(clean(dialog())).toContain('La fecha de ingreso no puede ser posterior a hoy.');
    expect(clean(dialog())).not.toContain('Desde cuándo dicta en el club.');
    expect(button(dialog()!, 'Guardar cambios').disabled).toBe(true);
  });

  it('desactivar pide confirmación, nombra los otros roles y deja la ficha inactiva', async () => {
    await render(profile());
    await openTab('Acciones');
    find(panel(), 'Desactivar')!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Desactivar profesor');
    expect(clean(dialog())).toContain(
      'Villalba, Mariano Andrés deja de ofrecerse para armar grupos. Sus datos se conservan y se puede reactivar cuando haga falta.',
    );
    expect(clean(dialog())).toContain(
      'Sigue siendo socio y responsable de un socio: esos roles no cambian.',
    );
    button(dialog()!, 'Desactivar').click();
    await settle();
    http
      .expectOne({ method: 'POST', url: '/api/teachers/5/deactivate' })
      .flush(profile({ isActive: false }));
    await settle();
    expect(dialog()).toBeNull();
    expect(clean(header())).toContain('Inactivo');
    expect(actionLabels()).toEqual(['Registrar pago de sueldo', 'Editar', 'Reactivar']);
  });

  it('sin otros roles, la desactivación no los menciona', async () => {
    await render(profile({ otherRoles: [] }));
    await openTab('Acciones');
    find(panel(), 'Desactivar')!.click();
    await settle();
    expect(clean(dialog())).not.toContain('Sigue siendo');
  });

  it('si dicta grupos activos, la desactivación se rechaza y los lista', async () => {
    await render(profile());
    await openTab('Acciones');
    find(panel(), 'Desactivar')!.click();
    await settle();
    button(dialog()!, 'Desactivar').click();
    await settle();
    http.expectOne({ method: 'POST', url: '/api/teachers/5/deactivate' }).flush(
      {
        status: 409,
        title: '',
        code: 'TEACHER_HAS_ACTIVE_GROUPS',
        details: {
          groups: [
            { id: 1, name: 'Sub-14 masculino', role: 'HEAD', discipline: VOLLEY },
            {
              id: 2,
              name: 'Pre-competitivo',
              role: 'ASSISTANT',
              discipline: SWIMMING,
            },
          ],
        },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('No se puede desactivar');
    expect(Array.from(dialog()!.querySelectorAll('li')).map(clean)).toEqual([
      'Vóley · Sub-14 masculino (Titular)',
      'Natación · Pre-competitivo (Ayudante)',
    ]);
    // Cada grupo con el ícono y el color de su disciplina.
    expect(
      Array.from(dialog()!.querySelectorAll<HTMLElement>('li app-discipline-icon')).map(
        (icon) => icon.style.color,
      ),
    ).toEqual(['rgb(232, 20, 95)', 'rgb(23, 183, 209)']);
    expect(button(dialog()!, 'Desactivar')).toBeUndefined();
    button(dialog()!, 'Cerrar').click();
    await settle();
    expect(dialog()).toBeNull();
    expect(clean(header())).toContain('Activo');
  });

  it('reactivar pide confirmación y deja la ficha activa', async () => {
    await render(profile({ isActive: false }));
    await openTab('Acciones');
    find(panel(), 'Reactivar')!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Reactivar profesor');
    expect(clean(dialog())).toContain(
      'Villalba, Mariano Andrés vuelve a ofrecerse para armar grupos. Sus asignaciones anteriores siguen como estaban.',
    );
    button(dialog()!, 'Reactivar').click();
    await settle();
    http
      .expectOne({ method: 'POST', url: '/api/teachers/5/reactivate' })
      .flush(profile({ isActive: true }));
    await settle();
    expect(dialog()).toBeNull();
    expect(clean(header())).toContain('Activo');
  });

  it('muestra el encabezado completo en Datos y Acciones, y el achicado en las otras solapas', async () => {
    await render(profile());
    expect(header().hasAttribute('inert')).toBe(false);
    expect(compactHeader().hasAttribute('inert')).toBe(true);

    await openTab('Grupos');
    expect(header().hasAttribute('inert')).toBe(true);
    expect(compactHeader().hasAttribute('inert')).toBe(false);
    expect(find(compactHeader(), 'Editar')).toBeTruthy();

    await openTab('Acciones');
    expect(header().hasAttribute('inert')).toBe(false);
    expect(compactHeader().hasAttribute('inert')).toBe(true);
  });

  it.each([
    [404, 'TEACHER_NOT_FOUND'],
    [400, 'VALIDATION_ERROR'],
  ])('avisa si el profesor no existe (%i %s)', async (status, code) => {
    await fail(status, code);
    expect(clean(el())).toContain('No encontramos al profesor');
  });

  it('rechaza a quien no es de secretaría ni administración', async () => {
    await fail(403, 'FORBIDDEN');
    expect(clean(el())).toContain('No tenés acceso a la ficha del profesor');
    expect(tabs()).toHaveLength(0);
  });

  it('si falla la carga, deja reintentar', async () => {
    await fail(500, 'INTERNAL');
    find(el(), 'Reintentar')!.click();
    await settle();
    http.expectOne('/api/teachers/5').flush(profile());
    await settle();
    http.expectOne('/api/teachers/5/collections').flush(COLLECTIONS);
    await settle();
    expect(clean(header())).toContain('Villalba, Mariano Andrés');
  });
});
