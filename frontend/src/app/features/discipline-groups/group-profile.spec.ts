import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { By } from '@angular/platform-browser';
import { RouterTestingHarness } from '@angular/router/testing';
import { BillableConcept } from '../billable-concepts/billable-concepts.service';
import { todayIso } from '../../shared/format/date';
import { DisciplineGroup } from './discipline-groups.service';
import { EnrollmentFormDialog } from '../enrollments/enrollment-form-dialog';
import { GroupProfilePage } from './group-profile';

const SWIMMING = {
  id: 4,
  name: 'Natación',
  icon: 'tabler:swimming',
  colorHex: '#17B7D1',
  isActive: true,
};

function group(overrides: Partial<DisciplineGroup> = {}): DisciplineGroup {
  return {
    id: 7,
    discipline: SWIMMING,
    name: 'Pre-competitivo',
    minAge: 9,
    maxAge: 13,
    gender: 'MIXED',
    capacity: 10,
    isActive: true,
    incomeAccount: { id: 3, numberCode: '4.1.02', name: 'Cuotas de actividades' },
    billingMonths: [3, 4, 12],
    activeEnrollments: 8,
    ...overrides,
  };
}

function concept(id: number, overrides: Partial<BillableConcept> = {}): BillableConcept {
  return {
    id,
    chargeType: 'ACTIVITY',
    code: null,
    name: null,
    fullName: '',
    isDefault: false,
    isActive: true,
    group: { id: 7, name: 'Pre-competitivo', discipline: { id: 4, name: 'Natación' } },
    category: null,
    account: null,
    currentPrice: null,
    ...overrides,
  };
}

const CONCEPTS = [
  concept(1, { isDefault: true, currentPrice: 8200 }),
  concept(2, { name: 'Socio pleno', category: { id: 1, name: 'Pleno' }, currentPrice: 7400 }),
  concept(3, { name: 'Medio mes' }),
  concept(4, { name: 'Matrícula vieja', currentPrice: 100, isActive: false }),
];

const CONCEPTS_URL = '/api/billable-concepts?type=ACTIVITY&disciplineGroupId=7';

describe('GroupProfilePage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  async function open(): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'grupos/:id', component: GroupProfilePage },
          { path: '**', children: [] },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create('/grupos/7');
  }

  async function render(data: DisciplineGroup, concepts = CONCEPTS): Promise<void> {
    await open();
    http.expectOne('/api/discipline-groups/7').flush(data);
    await settle();
    http.expectOne(CONCEPTS_URL).flush(concepts);
    await settle();
  }

  async function fail(status: number, code: string): Promise<void> {
    await open();
    http
      .expectOne('/api/discipline-groups/7')
      .flush({ status, title: '', code }, { status, statusText: code });
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  /** Lo que pide la solapa Inscripciones al abrirse. */
  async function flushEnrollments(): Promise<void> {
    http.expectOne('/api/discipline-groups/7/enrollments').flush([
      {
        id: 1,
        enrolledOn: '2026-03-14',
        endedOn: null,
        isActive: true,
        member: { id: 52, memberNumber: 987, firstName: 'Juana', lastName: 'Peralta' },
      },
    ]);
    await settle();
  }

  afterEach(() => http.verify());

  const clean = (element: Element | null) =>
    element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  /** Sin espacios: entre bloques vecinos el texto no los lleva. */
  const squash = (text: string) => text.replace(/\s/g, '');
  const el = () => harness.fixture.nativeElement as HTMLElement;
  const fullHeader = () => el().querySelector('[data-testid="full-header"]') as HTMLElement;
  const header = () => el().querySelector('[data-testid="compact-header"]') as HTMLElement;
  const panel = () => el().querySelector('[role="tabpanel"]') as HTMLElement;
  const dialog = () => el().querySelector('[role="dialog"]');
  const tabs = () => Array.from(el().querySelectorAll<HTMLElement>('[role="tab"]'));
  const find = (root: Element, label: string) =>
    Array.from(root.querySelectorAll<HTMLElement>('a, button')).find((e) =>
      clean(e).startsWith(label),
    );
  const actionLabels = () =>
    Array.from(panel().querySelectorAll('button')).map((e) => clean(e.querySelector('.truncate')));
  const prices = () =>
    Array.from(panel().querySelectorAll('section')).map((section) => [
      clean(section.querySelector('h2')),
      ...Array.from(section.querySelectorAll('tbody tr')).map((row) =>
        Array.from(row.querySelectorAll('td')).map(clean).join(': '),
      ),
    ]);

  async function click(root: Element, label: string): Promise<void> {
    find(root, label)!.click();
    await settle();
  }

  async function flushCollections(): Promise<void> {
    http.expectOne(`/api/discipline-groups/7/collections?month=${todayIso().slice(0, 7)}`).flush({
      month: '2026-09',
      group: { id: 7, name: 'Pre-competitivo', discipline: { id: 4, name: 'Natación' } },
      teachers: [],
      count: 0,
      totalAmount: 0,
      items: [],
    });
    await settle();
  }

  async function openTab(label: string): Promise<void> {
    tabs()
      .find((tab) => clean(tab) === label)!
      .click();
    await settle();
  }

  it('muestra los datos del grupo y los meses en que se cobra', async () => {
    await render(group());
    for (const head of [header(), fullHeader()]) {
      expect(clean(head)).toContain('Pre-competitivo');
      expect(clean(head)).toContain('Activo');
      expect(Array.from(head.querySelectorAll('dd')).map(clean)).toEqual([
        'Natación',
        '9 a 13 años',
        'Mixto',
      ]);
      expect(head.querySelector<HTMLElement>('app-discipline-icon')!.style.color).toBe(
        'rgb(23, 183, 209)',
      );
    }
    const data = Array.from(panel().querySelectorAll('dd')).map(clean);
    expect(data[0]).toBe('4.1.02 — Cuotas de actividades');
    expect(data[1]).toBe('10');
    expect(Array.from(panel().querySelectorAll('[data-billed="true"]')).map(clean)).toEqual([
      'Mar: se cobra',
      'Abr: se cobra',
      'Dic: se cobra',
    ]);
    expect(panel().querySelectorAll('[data-billed="false"]')).toHaveLength(9);
  });

  it('dice qué datos no están definidos, y sin meses cargados se cobra todo el año', async () => {
    await render(
      group({
        minAge: null,
        maxAge: null,
        gender: null,
        capacity: null,
        incomeAccount: null,
        billingMonths: [],
      }),
    );
    expect(Array.from(header().querySelectorAll('dd')).map(clean)).toEqual([
      'Natación',
      'Sin límite',
      'Sin definir',
    ]);
    const data = Array.from(panel().querySelectorAll('dd')).map(clean);
    expect(data.slice(0, 2)).toEqual(['Sin asignar', 'Sin límite']);
    expect(panel().querySelectorAll('[data-billed="true"]')).toHaveLength(12);
  });

  it('muestra los precios vigentes, los que faltan cargar y no los conceptos inactivos', async () => {
    await render(group());
    expect(prices()).toEqual([
      ['Precios vigentes', 'General: $8.200', 'Socio pleno · Pleno: $7.400'],
      ['Conceptos adicionales', 'Medio mes: Sin precio cargado'],
    ]);
  });

  it('si fallan los precios, el resto se ve y se puede reintentar', async () => {
    await open();
    http.expectOne('/api/discipline-groups/7').flush(group());
    await settle();
    http.expectOne(CONCEPTS_URL).flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(clean(panel())).toContain('4.1.02');
    await click(panel(), 'Reintentar');
    http.expectOne(CONCEPTS_URL).flush(CONCEPTS);
    await settle();
    expect(prices()[0]).toContain('General: $8.200');
  });

  it.each([
    [8, '8 / 10', '2 lugares libres', false],
    [9, '9 / 10', '1 lugar libre', false],
    [10, '10 / 10', 'Cupo completo', false],
    [12, '12 / 10', 'Excedido por 2', true],
  ])('con %i inscriptos sobre 10 muestra la ocupación', async (enrolled, text, legend, over) => {
    await render(group({ activeEnrollments: enrolled }));
    expect(squash(clean(fullHeader()))).toContain(squash(`Ocupación ${text} ${legend}`));
    expect(squash(clean(header()))).toContain(squash(`Ocupación ${text}`));
    // En la vista principal se tiene que ver sin cambiar de solapa.
    expect(clean(header()).includes('Excedido')).toBe(over);
    expect(header().querySelectorAll('span.text-warning').length > 0).toBe(over);
  });

  it('sin cupo muestra los inscriptos sin ninguna referencia de límite', async () => {
    await render(group({ capacity: null, activeEnrollments: 6 }));
    for (const head of [header(), fullHeader()]) {
      expect(squash(clean(head))).toContain('Ocupación6inscriptosHorarios');
      expect(clean(head)).not.toContain('límite');
      expect(clean(head)).not.toContain('/');
    }
  });

  it('la vista principal no tiene nada editable', async () => {
    await render(group());
    expect(el().querySelectorAll('input, select, textarea, [contenteditable]')).toHaveLength(0);
    expect(Array.from(panel().querySelectorAll('a, button')).map(clean)).toEqual([
      'Ver conceptos y precios',
    ]);
  });

  it('tiene una solapa por sección, con sus acciones en cada una', async () => {
    await render(group());
    expect(tabs().map(clean)).toEqual([
      'Datos',
      'Horarios',
      'Profesores',
      'Inscripciones',
      'Cobros',
      'Acciones',
    ]);
    await openTab('Horarios');
    expect(find(panel(), 'Agregar horario')).toBeTruthy();
    await openTab('Profesores');
    expect(find(panel(), 'Vincular profesor')).toBeTruthy();
    await openTab('Inscripciones');
    await flushEnrollments();
    expect(find(panel(), 'Inscribir socio')).toBeTruthy();
    await openTab('Cobros');
    await flushCollections();
    expect(clean(panel())).toContain('Cobros del grupo');
    expect(clean(panel())).toContain('Sin cobros en este mes.');
    expect(find(panel(), 'Exportar')).toBeTruthy();
  });

  it('el total de Inscripciones coincide siempre con la ocupación', async () => {
    await render(group({ activeEnrollments: 8 }));
    await openTab('Inscripciones');
    expect(clean(panel())).toContain('8 inscripciones activas');
    // Desde que se abrió la ficha, alguien más dio bajas.
    await flushEnrollments();
    expect(clean(panel())).toContain('1 inscripción activa');
    expect(squash(clean(fullHeader()))).toContain('Ocupación1/109lugareslibres');
  });

  it('desde Inscripciones se inscribe con el grupo cargado', async () => {
    await render(group());
    await openTab('Inscripciones');
    await flushEnrollments();
    await click(panel(), 'Inscribir socio');
    http.expectOne(CONCEPTS_URL).flush(CONCEPTS);
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Inscribir a un grupo');
    expect(clean(dialog())).toContain('Natación — Pre-competitivo');
  });

  it('al inscribir a alguien se actualizan el listado y la ocupación', async () => {
    await render(group({ activeEnrollments: 1 }));
    await openTab('Inscripciones');
    await flushEnrollments();
    await click(panel(), 'Inscribir socio');
    http.expectOne(CONCEPTS_URL).flush(CONCEPTS);
    harness.fixture.debugElement
      .query(By.directive(EnrollmentFormDialog))
      .componentInstance.enrolled.emit();
    await settle();
    await flushEnrollments();
    http.expectOne('/api/discipline-groups/7').flush(group({ activeEnrollments: 2 }));
    await settle();
    expect(squash(clean(fullHeader()))).toContain('Ocupación2/10');
  });

  it('ofrece todas las acciones de un grupo activo, y las destacadas en el encabezado', async () => {
    await render(group());
    expect(find(header(), 'Inscribir socio')).toBeTruthy();
    expect(find(header(), 'Editar')).toBeTruthy();
    await openTab('Acciones');
    expect(actionLabels()).toEqual([
      'Inscribir un socio',
      'Administrar conceptos y precios',
      'Editar',
      'Asignar profesor',
      'Asignar cuenta contable',
      'Administrar meses de cobro',
      'Cerrar inscripciones en bloque',
      'Desactivar',
    ]);
  });

  it('un grupo inactivo se ve completo, se puede reactivar y en ningún lado inscribir', async () => {
    await render(group({ isActive: false }));
    expect(clean(header())).toContain('Inactivo');
    expect(clean(header())).not.toContain('está desactivada');
    expect(prices()).toHaveLength(2);
    for (const label of tabs().map(clean).slice(1)) {
      await openTab(label);
      if (label === 'Inscripciones') {
        await flushEnrollments();
      }
      if (label === 'Cobros') {
        await flushCollections();
      }
      expect(find(el(), 'Inscribir')).toBeUndefined();
    }
    expect(actionLabels()).toEqual([
      'Administrar conceptos y precios',
      'Editar',
      'Asignar profesor',
      'Asignar cuenta contable',
      'Administrar meses de cobro',
      'Reactivar',
    ]);
  });

  it('un grupo activo de una disciplina desactivada tampoco está vigente, y dice por qué', async () => {
    await render(group({ discipline: { ...SWIMMING, isActive: false } }));
    expect(clean(header())).toContain('Inactivo');
    expect(clean(header())).toContain('La disciplina Natación está desactivada.');
    expect(prices()).toHaveLength(2);
    await openTab('Acciones');
    expect(find(el(), 'Inscribir')).toBeUndefined();
    // El grupo en sí sigue activo: no hay nada que reactivar.
    expect(actionLabels()).not.toContain('Reactivar');
    expect(actionLabels()).toContain('Desactivar');
  });

  it('las acciones de otras historias abren su modal provisorio con el grupo cargado', async () => {
    await render(group());
    await click(panel(), 'Ver conceptos y precios');
    expect(dialog()!.getAttribute('aria-label')).toBe('Conceptos y precios');
    expect(clean(dialog())).toContain('Natación · Pre-competitivo');
    const close = Array.from(dialog()!.querySelectorAll('button')).find(
      (button) => clean(button) === 'Cerrar',
    )!;
    close.click();
    await settle();
    expect(dialog()).toBeNull();
  });

  async function openEdit(): Promise<void> {
    await click(header(), 'Editar');
    http.expectOne('/api/accounts').flush([]);
    http.expectOne('/api/discipline-groups/7').flush(group());
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Editar grupo');
  }

  it('«Editar» abre el modal de edición y al guardar actualiza la ficha', async () => {
    await render(group());
    await openEdit();
    const name = Array.from(dialog()!.querySelectorAll('input')).find(
      (input) => input.value === 'Pre-competitivo',
    )!;
    name.value = 'Competitivo';
    name.dispatchEvent(new Event('input'));
    await settle();
    dialog()!.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await settle();
    http
      .expectOne({ method: 'PUT', url: '/api/discipline-groups/7' })
      .flush(group({ name: 'Competitivo' }));
    await settle();
    expect(dialog()).toBeNull();
    expect(clean(header().querySelector('h1'))).toBe('Competitivo');
  });

  it('desde la edición se pasa al modal de los meses de cobro', async () => {
    await render(group());
    await openEdit();
    await click(dialog()!, 'Editar meses de cobro');
    expect(dialog()!.getAttribute('aria-label')).toBe('Administrar meses de cobro');
  });

  it('el encabezado va achicado en Datos, y en las otras solapas al bajar', async () => {
    await render(group());
    expect(fullHeader().hasAttribute('inert')).toBe(true);
    expect(header().hasAttribute('inert')).toBe(false);
    await openTab('Acciones');
    expect(fullHeader().hasAttribute('inert')).toBe(false);
    panel().scrollTop = 40;
    panel().dispatchEvent(new Event('scroll'));
    await settle();
    expect(fullHeader().hasAttribute('inert')).toBe(true);
  });

  it.each([
    [404, 'GROUP_NOT_FOUND', 'No encontramos el grupo'],
    [400, 'VALIDATION_ERROR', 'No encontramos el grupo'],
    [403, 'FORBIDDEN', 'No tenés acceso a la ficha del grupo'],
  ])('con un %i %s no muestra la ficha', async (status, code, message) => {
    await fail(status, code);
    expect(clean(el())).toContain(message);
    expect(tabs()).toHaveLength(0);
  });

  it('si falla la carga, deja reintentar', async () => {
    await fail(500, 'INTERNAL');
    await click(el(), 'Reintentar');
    http.expectOne('/api/discipline-groups/7').flush(group());
    await settle();
    http.expectOne(CONCEPTS_URL).flush(CONCEPTS);
    await settle();
    expect(clean(header())).toContain('Pre-competitivo');
  });
});
