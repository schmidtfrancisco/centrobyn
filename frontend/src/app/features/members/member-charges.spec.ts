import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MemberCharges, formatPeriod } from './member-charges';
import {
  ChargeHistoryPage,
  HistoryCharge,
  PendingCharge,
  PendingCharges,
} from './member-charges.service';
import { MemberProfile } from './members.service';

const PENDING_URL = '/api/members/5/charges/pending';
const HISTORY_URL = '/api/members/5/charges/history';

function member(overrides: Partial<MemberProfile> = {}): MemberProfile {
  return {
    id: 5,
    memberNumber: 1078,
    status: 'ACTIVE',
    joinedOn: '2020-03-01',
    leftOn: null,
    isMinor: false,
    person: {
      id: 50,
      firstName: 'Rodrigo Emanuel',
      lastName: 'Sosa Bianchi',
      documentType: 'DNI',
      documentNumber: '48312905',
      birthDate: '2000-05-05',
      email: null,
      phone: null,
      address: null,
    },
    category: { id: 1, name: 'Activo mayor', isActive: true },
    familyGroup: null,
    ...overrides,
  };
}

function pendingCharge(
  id: number,
  year: number,
  month: number,
  description: string,
  amount: number,
  dueDate: string,
): PendingCharge {
  return { id, period: { year, month }, description, amount, dueDate, inDebit: false };
}

const NOVEMBER = pendingCharge(1, 2025, 11, 'Cuota social', 11500, '2025-11-10');
const AUGUST = pendingCharge(2, 2026, 8, 'Cuota social', 11500, '2026-08-10');
const RAFFLE = pendingCharge(3, 2026, 9, 'Rifa aniversario', 11600, '2026-09-20');

const DEBT: PendingCharges = {
  items: [NOVEMBER, AUGUST, RAFFLE],
  totalDue: 34600,
  billedTo: null,
  suggestedPayer: null,
};
const UP_TO_DATE: PendingCharges = { items: [], totalDue: 0, billedTo: null, suggestedPayer: null };

function paid(id: number, month: number, amount: number, paidOn: string): HistoryCharge {
  return {
    id,
    period: { year: 2026, month },
    description: 'Cuota social',
    amount,
    status: 'PAID',
    paidOn,
    paymentId: 900 + id,
    cancelledOn: null,
    cancelledReason: null,
  };
}

const CANCELLED: HistoryCharge = {
  id: 20,
  period: { year: 2026, month: 4 },
  description: 'Cuota social',
  amount: 10900,
  status: 'CANCELLED',
  paidOn: null,
  paymentId: null,
  cancelledOn: '2026-04-14',
  cancelledReason: 'Duplicado por error de emisión',
};

function historyPage(items: HistoryCharge[], page: number, total: number): ChargeHistoryPage {
  return { items, page, size: 5, total };
}

describe('formatPeriod', () => {
  it('formatea el período como mes y año', () => {
    expect(formatPeriod({ year: 2026, month: 9 })).toBe('09/2026');
  });
});

describe('MemberCharges', () => {
  let fixture: ComponentFixture<MemberCharges>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let issued: number;

  async function render(pending: PendingCharges, profile = member()): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MemberCharges);
    fixture.componentRef.setInput('member', profile);
    issued = 0;
    fixture.componentInstance.issue.subscribe(() => issued++);
    el = fixture.nativeElement as HTMLElement;
    await settle();
    const request = http.expectOne(PENDING_URL);
    // Consultar no modifica nada.
    expect(request.request.method).toBe('GET');
    request.flush(pending);
    await settle();
  }

  afterEach(() => http.verify());

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  const clean = (node: Element | null) => node?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const button = (label: string, root: ParentNode = el) =>
    Array.from(root.querySelectorAll<HTMLButtonElement>('button')).find((b) => clean(b) === label);
  const table = (label: string) =>
    el.querySelector<HTMLTableElement>(`table[aria-label="${label}"]`);
  const rows = (label: string) =>
    Array.from(table(label)?.querySelectorAll('tbody tr') ?? []).map((row) =>
      Array.from(row.querySelectorAll('td')).map(clean),
    );
  const dialog = () => el.querySelector('[role="dialog"]');

  /** Prende el histórico y responde la primera página. */
  async function showHistory(page: ChargeHistoryPage): Promise<void> {
    el.querySelector<HTMLButtonElement>('[role="switch"]')!.click();
    await settle();
    await answerHistory('desc', 0, page);
  }

  async function answerHistory(
    direction: string,
    page: number,
    response: ChargeHistoryPage,
  ): Promise<void> {
    const request = http.expectOne((r) => r.url === HISTORY_URL);
    expect(request.request.method).toBe('GET');
    expect(request.request.params.get('direction')).toBe(direction);
    expect(request.request.params.get('page')).toBe(String(page));
    request.flush(response);
    await settle();
  }

  it('muestra todos los pendientes con período, concepto, vencimiento e importe, y el total', async () => {
    await render(DEBT);
    expect(rows('Cargos pendientes')).toEqual([
      ['11/2025', 'Cuota social', '10/11/2025', '$11.500', '···'],
      ['08/2026', 'Cuota social', '10/08/2026', '$11.500', '···'],
      ['09/2026', 'Rifa aniversario', '20/09/2026', '$11.600', '···'],
    ]);
    expect(clean(el.querySelector('tfoot'))).toBe('Total adeudado $34.600');
    expect(el.querySelector('[data-testid="up-to-date"]')).toBeNull();
    // El histórico no se pide hasta que se elige verlo.
    expect(http.match((r) => r.url === HISTORY_URL)).toHaveLength(0);
    expect(table('Histórico de cargos')).toBeNull();
  });

  it('a un socio sin pendientes le informa que está al día', async () => {
    await render(UP_TO_DATE);
    const empty = el.querySelector('[data-testid="up-to-date"]')!;
    expect(clean(empty.querySelector('div'))).toBe('Está al día');
    expect(clean(empty.querySelector('p'))).toBe('No tiene cargos pendientes.');
    expect(table('Cargos pendientes')).toBeNull();
  });

  it('a un mayor no le muestra a nombre de quién quedan los cargos', async () => {
    await render(DEBT);
    expect(el.querySelector('[data-testid="billed-to"]')).toBeNull();
  });

  it('a un menor le muestra el responsable primario a cuyo nombre quedan los cargos', async () => {
    await render(
      {
        ...UP_TO_DATE,
        billedTo: {
          id: 70,
          firstName: 'Gabriela Noemí',
          lastName: 'Bianchi',
          relationship: 'Madre',
        },
      },
      member({ isMinor: true }),
    );
    expect(clean(el.querySelector('[data-testid="billed-to"]'))).toBe(
      'Cargos a nombre de Bianchi, Gabriela Noemí · Madre, responsable primario',
    );
  });

  it('sin vínculo cargado, dice solo que es el responsable primario', async () => {
    await render({
      ...UP_TO_DATE,
      billedTo: { id: 70, firstName: 'Ana', lastName: 'Ríos', relationship: null },
    });
    expect(clean(el.querySelector('[data-testid="billed-to"]'))).toBe(
      'Cargos a nombre de Ríos, Ana · Responsable primario',
    );
  });

  it('emitir cargos avisa a la ficha', async () => {
    await render(UP_TO_DATE);
    button('Emitir cargos')!.click();
    await settle();
    expect(issued).toBe(1);
  });

  it('un pendiente se puede anular desde su menú, con el socio y el cargo cargados', async () => {
    await render(DEBT);
    table('Cargos pendientes')!
      .querySelectorAll<HTMLButtonElement>('[aria-haspopup="menu"]')[2]
      .click();
    await settle();
    const menu = el.querySelector<HTMLElement>('[role="menu"]')!;
    expect(Array.from(menu.querySelectorAll('[role="menuitem"]')).map(clean)).toEqual([
      'Anular cargo',
    ]);
    button('Anular cargo', menu)!.click();
    await settle();
    expect(el.querySelector('[role="menu"]')).toBeNull();
    expect(dialog()!.getAttribute('aria-label')).toBe('Anular cargo');
    expect(clean(dialog())).toContain('Sosa Bianchi, Rodrigo Emanuel Socio N° 1078');
    expect(clean(dialog())).toContain('Rifa aniversario Período 09/2026$11.600');
  });

  /** Abre la anulación del primer pendiente y la confirma, sin responderla. */
  async function confirmCancel() {
    el.querySelector<HTMLButtonElement>('[aria-haspopup="menu"]')!.click();
    await settle();
    button('Anular cargo', el.querySelector('[role="menu"]')!)!.click();
    await settle();
    const reason = el.querySelector<HTMLTextAreaElement>('#anular-motivo')!;
    reason.value = 'Duplicado';
    reason.dispatchEvent(new Event('input'));
    await settle();
    button('Anular cargo', dialog()!)!.click();
    await settle();
    return http.expectOne('/api/charges/1/cancel');
  }

  it('al anular, el cargo sale de los pendientes y pasa al histórico', async () => {
    await render(DEBT);
    await showHistory(historyPage([], 0, 0));
    (await confirmCancel()).flush({});
    await settle();
    expect(dialog()).toBeNull();
    http.expectOne(PENDING_URL).flush({ ...DEBT, items: [AUGUST, RAFFLE], totalDue: 23100 });
    await answerHistory('desc', 0, historyPage([CANCELLED], 0, 1));
    expect(rows('Cargos pendientes').map((row) => row[0])).toEqual(['08/2026', '09/2026']);
    expect(clean(el.querySelector('tfoot'))).toBe('Total adeudado $23.100');
    expect(rows('Histórico de cargos')).toHaveLength(1);
  });

  it('si ya no estaba pendiente, lo informa y actualiza la lista de atrás', async () => {
    await render(DEBT);
    (await confirmCancel()).flush(
      { status: 409, title: '', code: 'CHARGE_NOT_PENDING', details: { status: 'PAID' } },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
    http.expectOne(PENDING_URL).flush({ ...DEBT, items: [AUGUST, RAFFLE], totalDue: 23100 });
    await settle();
    expect(rows('Cargos pendientes')).toHaveLength(2);
    expect(clean(dialog())).toContain('Este cargo ya no está pendiente');
    expect(clean(dialog())).toContain('Cuota social Período 11/2025$11.500');
  });

  it('un cargo en el débito del mes no se puede anular y dice por qué', async () => {
    await render({ ...DEBT, items: [NOVEMBER, { ...AUGUST, inDebit: true }] });
    expect(rows('Cargos pendientes')).toEqual([
      ['11/2025', 'Cuota social', '10/11/2025', '$11.500', '···'],
      ['08/2026', 'Cuota social', '10/08/2026 En débito del mes', '$11.500', ''],
    ]);
    expect(el.querySelectorAll('[aria-haspopup="menu"]')).toHaveLength(1);
  });

  it('el histórico muestra pagados con su fecha de pago y anulados con fecha y motivo', async () => {
    await render(DEBT);
    await showHistory(
      historyPage(
        [paid(10, 7, 11500, '2026-08-05'), CANCELLED, paid(11, 4, 10900, '2026-04-09')],
        0,
        3,
      ),
    );
    expect(rows('Histórico de cargos')).toEqual([
      ['07/2026', 'Cuota social', 'Pagado', 'Pagado el 05/08/2026', '$11.500', 'Ver recibo'],
      [
        '04/2026',
        'Cuota social',
        'Anulado',
        'Anulado el 14/04/2026 · Duplicado por error de emisión',
        '$10.900',
        '',
      ],
      ['04/2026', 'Cuota social', 'Pagado', 'Pagado el 09/04/2026', '$10.900', 'Ver recibo'],
    ]);
    expect(clean(el.querySelector('[aria-live="polite"]'))).toBe('Mostrando 1–3 de 3 cargos');
    // Con una sola página no hay paginador.
    expect(el.querySelector('nav')).toBeNull();
    // Los pendientes siguen a la vista.
    expect(rows('Cargos pendientes')).toHaveLength(3);
  });

  it('solo un cargo pagado permite ver el recibo del pago que lo cubrió', async () => {
    await render(DEBT);
    await showHistory(historyPage([paid(10, 7, 11500, '2026-08-05'), CANCELLED], 0, 2));
    const history = table('Histórico de cargos')!;
    expect(
      Array.from(history.querySelectorAll('button')).filter((b) => clean(b) === 'Ver recibo'),
    ).toHaveLength(1);
    expect(table('Cargos pendientes')!.textContent).not.toContain('Ver recibo');
    button('Ver recibo', history)!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Recibo del pago');
    expect(clean(dialog())).toContain('07/2026 · Cuota social · $11.500');
  });

  it('pagina el histórico de a 5 sin volver a pedir los pendientes', async () => {
    await render(DEBT);
    const first = [1, 2, 3, 4, 5].map((i) => paid(10 + i, 13 - i, 100, '2026-01-05'));
    await showHistory(historyPage(first, 0, 12));
    expect(clean(el.querySelector('[aria-live="polite"]'))).toBe('Mostrando 1–5 de 12 cargos');
    expect(button('Anterior')!.disabled).toBe(true);
    expect(Array.from(el.querySelectorAll('nav [aria-label^="Página"]')).map(clean)).toEqual([
      '1',
      '2',
      '3',
    ]);

    button('Siguiente')!.click();
    await settle();
    const second = [6, 7, 8, 9, 10].map((i) => paid(10 + i, 13 - i, 100, '2026-01-05'));
    await answerHistory('desc', 1, historyPage(second, 1, 12));
    expect(clean(el.querySelector('[aria-live="polite"]'))).toBe('Mostrando 6–10 de 12 cargos');

    button('3', el.querySelector('nav')!)!.click();
    await settle();
    await answerHistory('desc', 2, historyPage([paid(30, 2, 100, '2026-01-05')], 2, 12));
    expect(clean(el.querySelector('[aria-live="polite"]'))).toBe('Mostrando 11–11 de 12 cargos');
    expect(button('Siguiente')!.disabled).toBe(true);

    expect(http.match(PENDING_URL)).toHaveLength(0);
    expect(rows('Cargos pendientes')).toHaveLength(3);
  });

  it('el histórico viene del período más reciente y se puede invertir el orden', async () => {
    await render(UP_TO_DATE);
    const items = [1, 2, 3, 4, 5].map((i) => paid(10 + i, 13 - i, 100, '2026-01-05'));
    await showHistory(historyPage(items, 0, 7));
    el.querySelector<HTMLButtonElement>('nav [aria-label="Página 2"]')!.click();
    await settle();
    await answerHistory('desc', 1, historyPage(items.slice(0, 2), 1, 7));

    const sort = el.querySelector<HTMLButtonElement>('th[aria-sort] button')!;
    expect(sort.closest('th')!.getAttribute('aria-sort')).toBe('descending');
    sort.click();
    await settle();
    // Cambiar el orden vuelve a la primera página.
    await answerHistory('asc', 0, historyPage(items, 0, 7));
    expect(el.querySelector('th[aria-sort]')!.getAttribute('aria-sort')).toBe('ascending');
  });

  it('un socio sin pagados ni anulados lo informa en el histórico', async () => {
    await render(DEBT);
    await showHistory(historyPage([], 0, 0));
    expect(clean(el.querySelector('[data-testid="no-history"]'))).toContain(
      'Sin cargos pagados ni anulados',
    );
  });

  it('al ocultar el histórico y volver a mostrarlo arranca de nuevo en la primera página', async () => {
    await render(UP_TO_DATE);
    const items = [1, 2, 3, 4, 5].map((i) => paid(10 + i, 13 - i, 100, '2026-01-05'));
    await showHistory(historyPage(items, 0, 7));
    el.querySelector<HTMLButtonElement>('th[aria-sort] button')!.click();
    await settle();
    await answerHistory('asc', 0, historyPage(items, 0, 7));

    el.querySelector<HTMLButtonElement>('[role="switch"]')!.click();
    await settle();
    expect(table('Histórico de cargos')).toBeNull();
    await showHistory(historyPage(items, 0, 7));
  });

  it('si fallan los pendientes ofrece reintentar', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MemberCharges);
    fixture.componentRef.setInput('member', member());
    el = fixture.nativeElement as HTMLElement;
    await settle();
    http.expectOne(PENDING_URL).flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(clean(el.querySelector('[role="alert"]'))).toContain(
      'No pudimos cargar los cargos pendientes.',
    );
    button('Reintentar')!.click();
    await settle();
    http.expectOne(PENDING_URL).flush(DEBT);
    await settle();
    expect(rows('Cargos pendientes')).toHaveLength(3);
  });
});
