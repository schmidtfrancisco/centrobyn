import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService, UserRole } from '../../core/auth/auth.service';
import { monthName, todayIso } from '../../shared/format/date';
import { activityConcept, membershipConcept, otherConcept } from '../billable-concepts/testing';
import { discipline } from '../disciplines/testing';
import { memberCategory } from '../member-categories/testing';
import { Charges, SEARCH_DELAY_MS } from './charges';
import { Charge, ChargeGroupTotal, ChargePage } from './charges.service';

const [YEAR, MONTH] = todayIso().split('-').map(Number);
/** El id de cada período es su mes; los del año anterior, más 100. */
const periods = (year: number, offset = 0) =>
  Array.from({ length: 12 }, (_, i) => ({
    id: offset + i + 1,
    year,
    month: i + 1,
    dueDate: `${year}-${String(i + 1).padStart(2, '0')}-10`,
    status: 'GENERATED',
  }));

const VOLLEY = { id: 7, name: 'Vóley' };
const MEMBERSHIP = { chargeType: 'MEMBERSHIP', discipline: null } as const;
const ACTIVITY = { chargeType: 'ACTIVITY', discipline: VOLLEY } as const;
const OTHER = { chargeType: 'OTHER', discipline: null } as const;

function charge(overrides: Partial<Charge> = {}): Charge {
  return {
    id: 1,
    description: 'Cuota societaria - Cadete - Agosto 2026',
    amount: 62000,
    status: 'PENDING',
    dueDate: '2026-08-10',
    hasOwnDueDate: false,
    issuedOn: '2026-08-01',
    cancelledOn: null,
    cancelledReason: null,
    inDebit: false,
    period: { id: 8, year: 2026, month: 8 },
    member: {
      id: 31,
      memberNumber: 1042,
      firstName: 'Tomás',
      lastName: 'Ferreyra',
      category: { id: 2, name: 'Cadete' },
    },
    billedTo: { id: 90, firstName: 'Tomás', lastName: 'Ferreyra' },
    concept: { id: 20, chargeType: 'MEMBERSHIP', fullName: 'Cadete' },
    group: MEMBERSHIP,
    ...overrides,
  };
}

const volley = (overrides: Partial<Charge> = {}) =>
  charge({
    id: 2,
    description: 'Vóley - Sub-14 - Media cuota - Agosto 2026',
    amount: 1000,
    group: ACTIVITY,
    ...overrides,
  });

const cancelled = (overrides: Partial<Charge> = {}) =>
  charge({
    id: 3,
    status: 'CANCELLED',
    cancelledOn: '2026-08-05',
    cancelledReason: 'Baja del socio',
    ...overrides,
  });

function page(
  items: Charge[],
  groups: ChargeGroupTotal[],
  overrides: Partial<ChargePage> = {},
): ChargePage {
  return {
    items,
    groups,
    page: 0,
    size: 50,
    total: items.length,
    totalAmount: groups.reduce((sum, group) => sum + group.totalAmount, 0),
    ...overrides,
  };
}

const ONE = page([charge()], [{ ...MEMBERSHIP, count: 1, totalAmount: 62000 }]);
const EMPTY = page([], []);

describe('Charges', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  async function open(url = '/cargos', role: UserRole = 'STAFF'): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'cargos', component: Charges },
          { path: '**', children: [] },
        ]),
        { provide: AuthService, useValue: { user: signal({ roles: [role] }) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create(url);
    http.expectOne(`/api/billing-periods?year=${YEAR}`).flush(periods(YEAR));
    http
      .expectOne('/api/billable-concepts')
      .flush([
        otherConcept({ id: 50, fullName: 'Seguro deportivo' }),
        activityConcept({ id: 10 }),
        membershipConcept({ id: 20, isActive: false }),
      ]);
    http
      .expectOne('/api/disciplines')
      .flush([discipline({ id: 7, name: 'Vóley' }), discipline({ id: 8, name: 'Básquet' })]);
    http.expectOne('/api/member-categories').flush([memberCategory({ id: 2 })]);
  }

  async function expectList(params: string, body: ChargePage): Promise<void> {
    http.expectOne(`/api/charges?${params}`).flush(body);
    await settle();
  }

  async function render(body: ChargePage, role: UserRole = 'STAFF'): Promise<void> {
    await open('/cargos', role);
    await expectList('page=0&size=50', body);
  }

  afterEach(() => http.verify());

  const el = () => harness.fixture.nativeElement as HTMLElement;
  const text = (node: Element | null) => (node?.textContent ?? '').replace(/\s+/g, ' ').trim();
  const all = (testId: string) =>
    Array.from(el().querySelectorAll<HTMLElement>(`[data-testid="${testId}"]`));
  const find = (selector: string, label: string) =>
    Array.from(el().querySelectorAll<HTMLElement>(selector)).find((node) =>
      text(node).startsWith(label),
    );
  const option = (label: string) => find('[role="checkbox"]', label)!;

  async function click(node: HTMLElement): Promise<void> {
    node.click();
    await settle();
  }

  it('muestra los cargos agrupados, con los datos de cada uno y los totales', async () => {
    await render(
      page(
        [charge(), volley()],
        [
          { ...MEMBERSHIP, count: 1, totalAmount: 62000 },
          { ...ACTIVITY, count: 1, totalAmount: 1000 },
        ],
      ),
    );

    expect(all('charge-group').map(text)).toEqual([
      'Cuota societaria $62.000',
      'Actividades · Vóley $1.000',
    ]);
    expect(all('charge').map(text)).toEqual([
      'Ferreyra, TomásAgo 2026 Cuota societaria - Cadete $62.000 10/08/2026 Pendiente 01/08/2026 ···',
      'Ferreyra, TomásAgo 2026 Vóley - Sub-14 - Media cuota $1.000 10/08/2026 Pendiente 01/08/2026 ···',
    ]);
    expect(text(all('total-amount')[0])).toBe('Total · sin anulados $63.000');
    expect(text(all('total-count')[0])).toBe('Cargos · sin anulados 2');
    expect(text(el())).toContain('Mostrando 1–2 de 2 cargos');
  });

  it('señala a quién se le reclama, el vencimiento propio y el débito, que no se puede anular', async () => {
    await render(
      page(
        [
          charge({
            billedTo: { id: 91, firstName: 'Silvia', lastName: 'Ferreyra' },
            hasOwnDueDate: true,
            inDebit: true,
          }),
        ],
        [{ ...MEMBERSHIP, count: 1, totalAmount: 62000 }],
      ),
    );

    const [row] = all('charge');
    expect(text(row)).toContain('Reclama a: Ferreyra, Silvia');
    expect(text(row)).toContain('(vencimiento propio)');
    expect(text(row)).toContain('En débito del mes');
    expect(row.querySelector('button')).toBeNull();
  });

  it('un anulado muestra su fecha y su motivo, y no cuenta ni suma', async () => {
    await render(page([charge(), cancelled()], [{ ...MEMBERSHIP, count: 1, totalAmount: 62000 }]));

    expect(text(all('charge')[1])).toContain('Anulado 05/08/2026 · Baja del socio');
    expect(all('charge')[1].querySelector('button')).toBeNull();
    expect(text(all('charge-group')[0])).toBe('Cuota societaria 1 anulado no suma$62.000');
    expect(text(all('total-count')[0])).toContain('1');
    expect(text(el())).toContain('de 2 cargos');
  });

  it('el desglose incluye las agrupaciones que están en otra página', async () => {
    await render(
      page(
        [charge(), cancelled()],
        [
          { ...MEMBERSHIP, count: 70, totalAmount: 700 },
          { ...ACTIVITY, count: 12, totalAmount: 120 },
          { ...OTHER, count: 0, totalAmount: 0 },
        ],
        { total: 85 },
      ),
    );

    expect(all('charge-group').map(text)).toEqual([
      'Cuota societaria Los anulados no suman$700',
      'Actividades · Vóley 12 cargos en otra página$120',
      'Esporádicos Solo anulados, en otra página$0',
    ]);
  });

  it('busca después de la espera y vuelve a la primera página', async () => {
    await open('/cargos?pagina=2');
    await expectList('page=1&size=50', { ...ONE, page: 1, total: 51 });
    const input = el().querySelector('#charges-search') as HTMLInputElement;
    input.value = 'pérez';
    input.dispatchEvent(new Event('input'));
    await new Promise((resolve) => setTimeout(resolve, SEARCH_DELAY_MS + 10));

    http
      .expectOne((r) => r.params.get('search') === 'pérez' && r.params.get('page') === '0')
      .flush(ONE);
    await settle();
    expect(TestBed.inject(Router).url).toBe('/cargos?buscar=p%C3%A9rez');
  });

  it('el período arranca en el mes actual, y se suman y sacan otros de cualquier año', async () => {
    await render(ONE);
    const current = `${monthName(MONTH).slice(0, 3)} ${YEAR}`;

    await click(find('button', 'Período (1)')!);
    expect(option(current).getAttribute('aria-checked')).toBe('true');

    // Destildar el único no hace nada: siempre hay un período.
    await click(option(current));
    expect(option(current).getAttribute('aria-checked')).toBe('true');

    await click(el().querySelector('[aria-label="Año anterior"]')!);
    http.expectOne(`/api/billing-periods?year=${YEAR - 1}`).flush(periods(YEAR - 1, 100));
    await settle();
    await click(option(`Mar ${YEAR - 1}`));
    await expectList(`periodIds=${MONTH},103&page=0&size=50`, ONE);
    expect(find('button', 'Período (2)')).toBeDefined();

    await click(option(`Mar ${YEAR - 1}`));
    await expectList('page=0&size=50', ONE);
    expect(find('button', 'Período (1)')).toBeDefined();
  });

  it('combina estado, disciplina, categoría y concepto, y los limpia', async () => {
    await render(ONE);
    await click(find('button', 'Más filtros')!);

    await click(el().querySelector('#charges-status')!);
    await click(option('Pendiente'));
    await expectList('statuses=PENDING&page=0&size=50', ONE);
    await click(option('Anulado'));
    await expectList('statuses=PENDING,CANCELLED&page=0&size=50', ONE);
    expect(text(el().querySelector('#charges-status'))).toBe('2 seleccionados');

    for (const [id, value, params] of [
      ['charges-discipline', '7', 'disciplineId=7'],
      ['charges-category', '2', 'disciplineId=7&categoryId=2'],
    ]) {
      const select = el().querySelector(`#${id}`) as HTMLSelectElement;
      select.value = value;
      select.dispatchEvent(new Event('change'));
      await settle();
      await expectList(`statuses=PENDING,CANCELLED&${params}&page=0&size=50`, ONE);
    }

    await click(el().querySelector('#charges-concept')!);
    expect(
      Array.from(el().querySelectorAll('[aria-label="Conceptos"] [role="checkbox"]')).map(text),
    ).toEqual(['Cuota societaria · Cadete (inactivo)', 'Vóley · Sub-14', 'Seguro deportivo']);
    const search = el().querySelector('[aria-label="Buscar concepto"]') as HTMLInputElement;
    search.value = 'VOLEY';
    search.dispatchEvent(new Event('input'));
    await settle();
    expect(option('Seguro deportivo')).toBeUndefined();
    await click(option('Vóley'));
    await expectList(
      'statuses=PENDING,CANCELLED&conceptIds=10&disciplineId=7&categoryId=2&page=0&size=50',
      EMPTY,
    );

    expect(text(find('button', 'Más filtros')!)).toBe('Más filtros 4');
    expect(text(el().querySelector('[role="table"] [role="status"]'))).toContain(
      'Ningún cargo coincide con los filtros aplicados',
    );
    expect(text(all('total-amount')[0])).toContain('$0');

    await click(find('[role="status"] button', 'Limpiar filtros')!);
    await expectList('page=0&size=50', ONE);
    expect(TestBed.inject(Router).url).toBe('/cargos');
  });

  it('toma los filtros de la dirección', async () => {
    await open('/cargos?periodos=3,4&estados=PAID&disciplina=7&porPagina=25');
    await expectList('periodIds=3,4&statuses=PAID&disciplineId=7&page=0&size=25', ONE);

    expect(find('button', 'Período (2)')).toBeDefined();
    expect((el().querySelector('#charges-discipline') as HTMLSelectElement).value).toBe('7');
  });

  it('con una dirección que la API no acepta, arranca de cero', async () => {
    await open('/cargos?categoria=999');
    http
      .expectOne('/api/charges?categoryId=999&page=0&size=50')
      .flush({ status: 400, title: '', code: 'VALIDATION_ERROR' }, { status: 400, statusText: '' });
    await settle();
    await expectList('page=0&size=50', ONE);

    expect(all('charge')).toHaveLength(1);
  });

  it('pagina y cambia el tamaño de página', async () => {
    const many = { ...ONE, total: 63 };
    await render(many);

    await click(find('button', 'Siguiente')!);
    await expectList('page=1&size=50', { ...many, page: 1 });
    expect(text(el())).toContain('Mostrando 51–63 de 63 cargos');

    const size = el().querySelector('#charges-page-size') as HTMLSelectElement;
    size.value = '25';
    size.dispatchEvent(new Event('change'));
    await settle();
    await expectList('page=0&size=25', { ...many, size: 25 });
  });

  it('sin cargos ni filtros, dice de qué mes', async () => {
    await render(EMPTY);

    expect(text(el())).toContain(`No hay cargos en ${monthName(MONTH)} ${YEAR}`);
  });

  it('anula un cargo desde su fila y vuelve a pedir el listado', async () => {
    await render(ONE);

    await click(all('charge')[0].querySelector('button')!);
    await click(find('[role="menuitem"]', 'Anular')!);
    expect(text(el().querySelector('[data-testid="cancelling-charge"]'))).toBe(
      'Cuota societaria - Cadete Período Ago 2026$62.000',
    );
    const reason = el().querySelector('#anular-motivo') as HTMLTextAreaElement;
    reason.value = 'Cargado dos veces';
    reason.dispatchEvent(new Event('input'));
    await settle();
    await click(find('button', 'Anular cargo')!);
    http.expectOne('/api/charges/1/cancel').flush({});
    await settle();
    await expectList('page=0&size=50', EMPTY);

    expect(el().querySelector('app-charge-cancel-dialog')).toBeNull();
  });

  it('la secretaría llega a emitir, a generar y a la ficha del socio', async () => {
    await render(ONE);
    await click(find('button', 'Emitir cargos')!);

    expect(find('a', 'Emitir cargos a un socio')!.getAttribute('href')).toBe('/cargos/emitir');
    expect(find('a', 'Generar cargos del período')!.getAttribute('href')).toBe('/facturacion');
    expect(find('a', 'Ferreyra, Tomás')!.getAttribute('href')).toBe('/socios/31');

    await click(el());
    expect(find('a', 'Emitir cargos a un socio')).toBeUndefined();
  });

  it('el contador los ve, sin acciones', async () => {
    await render(ONE, 'ACCOUNTANT');

    expect(text(all('charge')[0])).toContain('Ferreyra, Tomás');
    expect(find('button', 'Emitir cargos')).toBeUndefined();
    expect(all('charge')[0].querySelector('button, a')).toBeNull();
  });

  it('sin permiso lo informa; si falla, deja reintentar', async () => {
    await open('/cargos', 'COLLECTOR');
    http.expectOne('/api/charges?page=0&size=50').flush(null, { status: 500, statusText: 'Error' });
    await settle();
    await click(find('button', 'Reintentar')!);
    http
      .expectOne('/api/charges?page=0&size=50')
      .flush({ status: 403, title: '', code: 'FORBIDDEN' }, { status: 403, statusText: '' });
    await settle();

    expect(text(el())).toContain('No tenés acceso a los cargos');
  });
});
