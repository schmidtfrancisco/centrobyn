import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { formatDate, monthName, todayIso } from '../../shared/format/date';
import { Account } from '../accounts/accounts.service';
import { financialAccount } from '../financial-accounts/testing';
import { IncomeDetail } from './income-detail';
import { IncomeDetailReport, IncomeLine } from './income-detail.service';

const [YEAR, MONTH] = todayIso().split('-').map(Number);
const PREFIX = todayIso().slice(0, 8);
const FIRST = `${PREFIX}01`;
const LAST = `${PREFIX}${new Date(Date.UTC(YEAR, MONTH, 0)).getUTCDate()}`;
const PERIOD = `from=${FIRST}&to=${LAST}`;

function account(id: number, numberCode: string, overrides: Partial<Account> = {}): Account {
  return {
    id,
    parentId: 1,
    numberCode,
    code: null,
    name: `Cuenta ${id}`,
    accountType: 'INCOME',
    isPostable: true,
    isActive: true,
    ...overrides,
  };
}

const PLAN = [
  account(1, '4.0', { parentId: null, name: 'Recursos', accountType: null, isPostable: false }),
  account(2, '4.1', { name: 'Cuotas sociales' }),
  account(3, '4.2', { name: 'Karate-do', isActive: false }),
  account(4, '4.3', { name: 'Sueldos', accountType: 'EXPENSE' }),
  account(5, '1.1', { parentId: null, name: 'Caja', accountType: 'ASSET' }),
];

const FINANCIAL = [
  financialAccount({ id: 10, name: 'Mercado Pago', accountType: 'WALLET' }),
  financialAccount({ id: 11, name: 'Caja anexo', isActive: false }),
  financialAccount({ id: 12, name: 'Banco Provincia', accountType: 'BANK' }),
];

function line(concept: string, overrides: Partial<IncomeLine> = {}): IncomeLine {
  return {
    date: `${PREFIX}02`,
    concept,
    receiptNumber: 'S-004521',
    amount: 18000,
    account: { id: 2, numberCode: '4.1', name: 'Cuotas sociales' },
    financialAccount: { id: 10, name: 'Mercado Pago' },
    ...overrides,
  };
}

function report(
  items: IncomeLine[],
  overrides: Partial<IncomeDetailReport> = {},
): IncomeDetailReport {
  return {
    from: FIRST,
    to: LAST,
    items,
    page: 0,
    size: 25,
    total: items.length,
    totalAmount: items.reduce((sum, { amount }) => sum + amount, 0),
    ...overrides,
  };
}

const FULL = report([
  line(`Cuota social - ${monthName(MONTH)} ${YEAR}`),
  line('Subsidio', {
    receiptNumber: null,
    amount: 500000,
    account: { id: 3, numberCode: '4.2', name: 'Karate-do' },
    financialAccount: { id: 12, name: 'Banco Provincia' },
  }),
]);

/** 60 líneas en total, de las que se ve la página pedida. */
function many(page: number, size = 25): IncomeDetailReport {
  const count = Math.max(0, Math.min(size, 60 - page * size));
  const items = Array.from({ length: count }, (_, i) => line(`Línea ${page * size + i + 1}`));
  return report(items, { page, size, total: 60, totalAmount: 60 * 18000 });
}

describe('IncomeDetail', () => {
  let fixture: ComponentFixture<IncomeDetail>;
  let http: HttpTestingController;

  const root = () => fixture.nativeElement as HTMLElement;
  const text = () => root().textContent!.replace(/\s+/g, ' ');
  const byTestId = (id: string) =>
    [...root().querySelectorAll(`[data-testid="${id}"]`)].map((e) =>
      e.textContent!.replace(/\s+/g, ' ').trim(),
    );
  const buttonWith = (label: string) =>
    [...root().querySelectorAll('button')].find((b) => b.textContent!.includes(label))!;
  const checkboxes = () =>
    [...root().querySelectorAll('[role="checkbox"]')].map((e) =>
      e.textContent!.replace(/\s+/g, ' ').trim(),
    );

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  async function click(element: HTMLElement): Promise<void> {
    element.click();
    await settle();
  }

  async function write(id: string, value: string): Promise<void> {
    const input = root().querySelector<HTMLInputElement>(`#${id}`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await settle();
  }

  const request = (query: string) => http.expectOne(`/api/reports/income-detail?${query}`);

  async function expectReport(query: string, body: IncomeDetailReport): Promise<void> {
    request(query).flush(body);
    await settle();
  }

  async function create(): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(IncomeDetail);
    http.expectOne('/api/accounts').flush(PLAN);
    http.expectOne('/api/financial-accounts').flush(FINANCIAL);
    await settle();
  }

  async function render(body = FULL): Promise<void> {
    await create();
    await expectReport(`${PERIOD}&page=0&size=25`, body);
  }

  afterEach(() => http.verify());

  it('arranca con el mes en curso y muestra cada línea, sin recibo con una raya, y el total', async () => {
    await render();

    expect(byTestId('shown')).toEqual([
      `${monthName(MONTH)} ${YEAR} · Todas las cuentas · Todas las cuentas financieras`,
    ]);
    const cells = [...root().querySelectorAll('[data-testid="line"]')].map((row) =>
      [...row.querySelectorAll('[role="cell"]')].map((cell) =>
        cell.textContent!.replace(/\s+/g, ' ').trim(),
      ),
    );
    const date = formatDate(`${PREFIX}02`);
    expect(cells).toEqual([
      [
        date,
        `Cuota social - ${monthName(MONTH)} ${YEAR}`,
        '4.1Cuotas sociales',
        'Mercado Pago',
        'S-004521',
        '$18.000',
      ],
      [date, 'Subsidio', '4.2Karate-do', 'Banco Provincia', '—Sin recibo', '$500.000'],
    ]);
    expect(byTestId('total')).toEqual(['Total ingresos $518.000']);
    expect(byTestId('range')).toEqual(['Mostrando 1–2 de 2 líneas']);
  });

  it('sin líneas informa que no hay ingresos, sin tabla ni total', async () => {
    await render(report([]));

    expect(text()).toContain('No hay ingresos en este período');
    expect(byTestId('line')).toEqual([]);
    expect(byTestId('total')).toEqual([]);
    expect(root().querySelector('nav[aria-label="Páginas"]')).toBeNull();
  });

  it('el total es el de todas las páginas, no el de la que se ve', async () => {
    await render(many(0));

    expect(byTestId('line').length).toBe(25);
    expect(byTestId('total')).toEqual(['Total ingresos $1.080.000']);
    expect(byTestId('range')).toEqual(['Mostrando 1–25 de 60 líneas']);
  });

  it('pasa a la página siguiente y a la anterior', async () => {
    await render(many(0));

    await click(buttonWith('Siguiente'));
    await expectReport(`${PERIOD}&page=1&size=25`, many(1));
    expect(byTestId('range')).toEqual(['Mostrando 26–50 de 60 líneas']);
    expect(byTestId('line')[0]).toContain('Línea 26');

    await click(root().querySelector<HTMLElement>('[aria-label="Página 3"]')!);
    await expectReport(`${PERIOD}&page=2&size=25`, many(2));
    expect(byTestId('range')).toEqual(['Mostrando 51–60 de 60 líneas']);
    expect(buttonWith('Siguiente').disabled).toBe(true);

    await click(buttonWith('Anterior'));
    await expectReport(`${PERIOD}&page=1&size=25`, many(1));
    expect(byTestId('line')[0]).toContain('Línea 26');
  });

  it('al elegir otro tamaño de página vuelve a la primera', async () => {
    await render(many(0));
    await click(buttonWith('Siguiente'));
    await expectReport(`${PERIOD}&page=1&size=25`, many(1));

    const select = root().querySelector<HTMLSelectElement>('#income-detail-page-size')!;
    select.value = '50';
    select.dispatchEvent(new Event('change'));
    await settle();
    await expectReport(`${PERIOD}&page=0&size=50`, many(0, 50));

    expect(byTestId('line').length).toBe(50);
    expect(byTestId('range')).toEqual(['Mostrando 1–50 de 60 líneas']);
  });

  it('ofrece solo las cuentas imputables de ingreso, activas o no', async () => {
    await render();
    await click(root().querySelector<HTMLElement>('#account-filter')!);

    expect(checkboxes()).toEqual(['4.1Cuotas sociales', '4.2Karate-do Inactiva']);
    expect(text()).toContain('4.0Recursos');
    expect(text()).not.toContain('Sueldos');
  });

  it('ofrece todas las cuentas financieras por nombre, con las inactivas marcadas', async () => {
    await render();
    await click(root().querySelector<HTMLElement>('#financial-account-filter')!);

    expect(checkboxes()).toEqual(['Banco Provincia', 'Caja anexo Inactiva', 'Mercado Pago']);
  });

  it('al cambiar un filtro vuelve a la primera página y los combina', async () => {
    await render(many(0));
    await click(buttonWith('Siguiente'));
    await expectReport(`${PERIOD}&page=1&size=25`, many(1));

    await click(root().querySelector<HTMLElement>('#account-filter')!);
    await click(buttonWith('4.1'));
    await expectReport(`${PERIOD}&accountIds=2&page=0&size=25`, report([line('Cuota')]));
    expect(byTestId('shown')[0]).toContain('Cuotas sociales · Todas las cuentas financieras');
    expect(root().querySelector('#account-filter')!.textContent).toContain('1 cuenta');

    await click(root().querySelector<HTMLElement>('#financial-account-filter')!);
    await click(buttonWith('Mercado Pago'));
    await expectReport(
      `${PERIOD}&accountIds=2&financialAccountIds=10&page=0&size=25`,
      report([line('Cuota')]),
    );
    await click(buttonWith('Banco Provincia'));
    await expectReport(
      `${PERIOD}&accountIds=2&financialAccountIds=10,12&page=0&size=25`,
      report([line('Cuota')]),
    );
    expect(byTestId('shown')[0]).toContain('Cuotas sociales · 2 cuentas financieras');

    await click(buttonWith('Limpiar filtros'));
    await expectReport(`${PERIOD}&page=0&size=25`, FULL);
    expect(byTestId('shown')[0]).toContain('Todas las cuentas · Todas las cuentas financieras');
  });

  it('al cambiar una fecha pide el período nuevo desde la primera página', async () => {
    await render(many(0));
    await click(buttonWith('Siguiente'));
    await expectReport(`${PERIOD}&page=1&size=25`, many(1));

    await write('report-from', '10/01/2020');
    await expectReport(`from=2020-01-10&to=${LAST}&page=0&size=25`, {
      ...FULL,
      from: '2020-01-10',
    });
    expect(byTestId('shown')[0]).toContain(`10/01/2020 – ${formatDate(LAST)}`);
  });

  it('con una fecha inexistente o un rango invertido no pide nada', async () => {
    await render();
    await write('report-from', '31/02/2026');
    expect(text()).toContain('La fecha no es válida.');
    await write('report-from', '01/01/2999');
    expect(text()).toContain('No puede ser anterior a la fecha desde.');
    expect(byTestId('line').length).toBe(2);
  });

  it('si la página pedida quedó después de la última, va a la última', async () => {
    await render(many(0));
    await click(buttonWith('Siguiente'));
    request(`${PERIOD}&page=1&size=25`).flush(report([], { page: 1, total: 20 }));
    await settle();
    await expectReport(`${PERIOD}&page=0&size=25`, report([line('Única')]));

    expect(byTestId('line').length).toBe(1);
  });

  it('ignora la respuesta de un pedido viejo', async () => {
    await render();
    await click(root().querySelector<HTMLElement>('#account-filter')!);
    await click(buttonWith('4.1'));
    const old = request(`${PERIOD}&accountIds=2&page=0&size=25`);
    await click(buttonWith('4.2'));
    await expectReport(`${PERIOD}&accountIds=2,3&page=0&size=25`, FULL);
    old.flush(report([]));
    await settle();

    expect(byTestId('line').length).toBe(2);
  });

  it('sin permiso lo dice, sin filtros', async () => {
    await create();
    request(`${PERIOD}&page=0&size=25`).flush(
      { status: 403, title: 'Sin permiso', code: 'FORBIDDEN' },
      { status: 403, statusText: 'Forbidden' },
    );
    await settle();

    expect(text()).toContain('No tenés acceso a este reporte');
    expect(root().querySelector('#report-from')).toBeNull();
  });

  it('si falla la carga, deja reintentar; si falla un cambio, sigue lo anterior', async () => {
    const failure = { status: 500, statusText: 'Error' };
    await create();
    request(`${PERIOD}&page=0&size=25`).flush(null, failure);
    await settle();
    await click(buttonWith('Reintentar'));
    await expectReport(`${PERIOD}&page=0&size=25`, FULL);

    await write('report-from', '10/01/2020');
    request(`from=2020-01-10&to=${LAST}&page=0&size=25`).flush(null, failure);
    await settle();
    expect(text()).toContain('No pudimos actualizar el reporte.');
    expect(byTestId('line').length).toBe(2);
  });

  // ---- Exportar (US-110) -------------------------------------------------

  const normalized = (element: Element) => element.textContent!.replace(/\s+/g, ' ').trim();
  const menuItems = () => [...root().querySelectorAll<HTMLButtonElement>('[role="menuitem"]')];
  const exportUrl = (query: string) => `/api/reports/income-detail/export?${query}`;

  /** Captura lo que se descarga en vez de descargarlo. */
  function captureDownloads(): string[] {
    const names: string[] = [];
    URL.createObjectURL = vi.fn(() => 'blob:prueba');
    URL.revokeObjectURL = vi.fn();
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      names.push(this.download);
    });
    return names;
  }

  it('en otra página, exportar aclara que van todas las líneas y no pide la página', async () => {
    const downloads = captureDownloads();
    await render(many(0));
    await click(buttonWith('Siguiente'));
    await expectReport(`${PERIOD}&page=1&size=25`, many(1));
    await click(root().querySelector<HTMLElement>('#financial-account-filter')!);
    await click(buttonWith('Mercado Pago'));
    await expectReport(`${PERIOD}&financialAccountIds=10&page=0&size=25`, many(0));
    await click(buttonWith('Siguiente'));
    await expectReport(`${PERIOD}&financialAccountIds=10&page=1&size=25`, many(1));

    await click(buttonWith('Exportar'));
    expect(normalized(root().querySelector('[role="menu"]')!)).toContain(
      `Exporta las 60 líneas del período ${formatDate(FIRST)} – ${formatDate(LAST)}, no solo las de esta página.`,
    );
    await click(menuItems().find((item) => normalized(item).startsWith('Excel'))!);
    expect(buttonWith('Generando Excel…').disabled).toBe(true);

    const name = `ingresos-detallados_${FIRST}_${LAST}.xlsx`;
    http
      .expectOne(exportUrl(`${PERIOD}&financialAccountIds=10&format=xlsx`))
      .flush(new Blob(['PK']), {
        headers: { 'Content-Disposition': `attachment; filename="${name}"` },
      });
    await settle();
    expect(downloads).toEqual([name]);
    expect(buttonWith('Exportar').disabled).toBe(false);
  });

  it('sin líneas el menú lo explica y las opciones quedan deshabilitadas', async () => {
    await render(report([]));

    await click(buttonWith('Exportar'));
    expect(normalized(root().querySelector('[role="menu"]')!)).toContain(
      'No hay movimientos para exportar en este período.',
    );
    expect(menuItems().map((item) => item.disabled)).toEqual([true, true]);
  });

  it('si no se pudo generar lo avisa arriba de los filtros y deja volver a intentar', async () => {
    const downloads = captureDownloads();
    await render();

    await click(buttonWith('Exportar'));
    await click(menuItems().find((item) => normalized(item).startsWith('PDF'))!);
    http
      .expectOne(exportUrl(`${PERIOD}&format=pdf`))
      .flush(new Blob(['']), { status: 500, statusText: 'Server Error' });
    await vi.waitFor(() => expect(root().querySelector('[role="alert"]')).not.toBeNull());
    await settle();
    const alert = root().querySelector('[role="alert"]')!;
    expect(normalized(alert)).toContain('No se pudo generar el archivo PDF.');
    expect(
      alert.compareDocumentPosition(root().querySelector('#report-from')!) &
        Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(downloads).toEqual([]);

    await click(buttonWith('Volver a intentar'));
    http.expectOne(exportUrl(`${PERIOD}&format=pdf`)).flush(new Blob(['%PDF']));
    await settle();
    expect(downloads).toEqual([`ingresos-detallados_${FIRST}_${LAST}.pdf`]);
    expect(root().querySelector('[role="alert"]')).toBeNull();
  });
});
