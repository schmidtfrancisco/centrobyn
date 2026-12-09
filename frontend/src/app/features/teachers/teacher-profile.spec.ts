import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ageOn, todayIso } from '../../shared/format/date';
import { TeacherProfilePage } from './teacher-profile';
import { TeacherProfile } from './teachers.service';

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
    ...overrides,
  };
}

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
    expect(find(panel(), 'Exportar')).toBeTruthy();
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

  it('las demás acciones abren su modal con el profesor cargado', async () => {
    await render(profile());
    find(header(), 'Editar')!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Editar profesor');
    expect(clean(dialog())).toContain('Villalba, Mariano Andrés');
    Array.from(dialog()!.querySelectorAll('button'))
      .find((b) => clean(b) === 'Cerrar')!
      .click();
    await settle();
    expect(dialog()).toBeNull();

    await openTab('Acciones');
    find(panel(), 'Desactivar')!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Desactivar profesor');
  });

  it('achica el encabezado al bajar y lo repone al cambiar de solapa', async () => {
    await render(profile());
    panel().scrollTop = 40;
    panel().dispatchEvent(new Event('scroll'));
    await settle();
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
    expect(clean(header())).toContain('Villalba, Mariano Andrés');
  });
});
