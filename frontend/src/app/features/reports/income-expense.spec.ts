import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { formatDate, monthName, todayIso } from '../../shared/format/date';
import { Account } from '../accounts/accounts.service';
import { IncomeExpense } from './income-expense';
import { AccountAmount, IncomeExpenseReport } from './income-expense.service';

const [YEAR, MONTH] = todayIso().split('-').map(Number);
const PREFIX = todayIso().slice(0, 8);
const FIRST = `${PREFIX}01`;
const LAST = `${PREFIX}${new Date(Date.UTC(YEAR, MONTH, 0)).getUTCDate()}`;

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
  account(1, '4.0', { parentId: null, name: 'Resultados', accountType: null, isPostable: false }),
  account(2, '4.1', { name: 'Cuotas sociales' }),
  account(3, '4.2', { name: 'Karate-do', isActive: false }),
  account(4, '4.3', { name: 'Sueldos', accountType: 'EXPENSE' }),
  account(5, '1.1', { parentId: null, name: 'Caja', accountType: 'ASSET' }),
];

const item = (id: number, amount: number): AccountAmount => {
  const { numberCode, name, isActive } = PLAN.find((a) => a.id === id)!;
  return { account: { id, numberCode, name, isActive }, amount };
};

function report(
  income: AccountAmount[],
  expenses: AccountAmount[],
  overrides: Partial<IncomeExpenseReport> = {},
): IncomeExpenseReport {
  const sum = (items: AccountAmount[]) => items.reduce((total, { amount }) => total + amount, 0);
  return {
    from: FIRST,
    to: LAST,
    income,
    expenses,
    totalIncome: sum(income),
    totalExpenses: sum(expenses),
    result: sum(income) - sum(expenses),
    ...overrides,
  };
}

const FULL = report([item(2, 3000), item(3, 500)], [item(4, 4000)]);

describe('IncomeExpense', () => {
  let fixture: ComponentFixture<IncomeExpense>;
  let http: HttpTestingController;

  const root = () => fixture.nativeElement as HTMLElement;
  const text = () => root().textContent!.replace(/\s+/g, ' ');
  const byTestId = (id: string) =>
    [...root().querySelectorAll(`[data-testid="${id}"]`)].map((e) =>
      e.textContent!.replace(/\s+/g, ' ').trim(),
    );
  const titles = () => [...root().querySelectorAll('h2')].map((e) => e.textContent);
  const buttonWith = (label: string) =>
    [...root().querySelectorAll('button')].find((b) => b.textContent!.includes(label))!;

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

  const request = (query: string) => http.expectOne(`/api/reports/income-expense?${query}`);

  async function expectReport(query: string, body: IncomeExpenseReport): Promise<void> {
    request(query).flush(body);
    await settle();
  }

  async function create(): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(IncomeExpense);
    http.expectOne('/api/accounts').flush(PLAN);
    await settle();
  }

  async function render(body = FULL): Promise<void> {
    await create();
    await expectReport(`from=${FIRST}&to=${LAST}`, body);
  }

  async function openAccounts(): Promise<void> {
    await click(root().querySelector<HTMLElement>('#account-filter')!);
  }

  afterEach(() => http.verify());

  it('arranca con el mes en curso y muestra los dos bloques, los totales y el resultado', async () => {
    await render();

    expect(byTestId('shown')).toEqual([`${monthName(MONTH)} ${YEAR} · Todas las cuentas`]);
    expect(titles()).toEqual(['Recursos', 'Gastos']);
    expect(byTestId('account')).toEqual([
      '4.1 Cuotas sociales$3.000',
      '4.2 Karate-do Inactiva $500',
      '4.3 Sueldos$4.000',
    ]);
    expect(byTestId('block-total')).toEqual(['Total recursos$3.500', 'Total gastos$4.000']);
    expect(byTestId('result')).toEqual(['Resultado-$500']);
    expect(root().querySelector('[data-testid="result"] .text-danger')).not.toBeNull();
  });

  it('sin movimientos lo informa, sin tablas ni totales', async () => {
    await render(report([], []));

    expect(text()).toContain('No hay movimientos en este período');
    expect(titles()).toEqual([]);
    expect(byTestId('result')).toEqual([]);
  });

  it('con un solo lado con movimientos, el otro bloque dice que no hay', async () => {
    await render(report([item(2, 3000)], []));

    expect(titles()).toEqual(['Recursos', 'Gastos']);
    expect(text()).toContain('No hay gastos en este período.');
  });

  it('ofrece las imputables de ingreso y de gasto, activas o no; las que agrupan no se tildan', async () => {
    await render();
    await openAccounts();

    const options = [...root().querySelectorAll('[role="checkbox"]')].map((e) =>
      e.textContent!.replace(/\s+/g, ' ').trim(),
    );
    expect(options).toEqual(['4.1Cuotas sociales', '4.2Karate-do Inactiva', '4.3Sueldos']);
    expect(text()).toContain('4.0Resultados');
    expect(text()).not.toContain('Caja');
  });

  it('al elegir cuentas pide solo esas, y sin cuentas de gasto no muestra ese bloque', async () => {
    await render();
    await openAccounts();

    await click(buttonWith('4.1'));
    await expectReport(`from=${FIRST}&to=${LAST}&accountIds=2`, report([item(2, 3000)], []));
    expect(titles()).toEqual(['Recursos']);
    expect(byTestId('shown')[0]).toContain('Cuotas sociales');

    await click(buttonWith('4.3'));
    await expectReport(`from=${FIRST}&to=${LAST}&accountIds=2,4`, report([item(2, 3000)], []));
    expect(titles()).toEqual(['Recursos', 'Gastos']);
    expect(byTestId('shown')[0]).toContain('2 cuentas');

    await click(buttonWith('Limpiar filtros'));
    await expectReport(`from=${FIRST}&to=${LAST}`, FULL);
    expect(byTestId('shown')[0]).toContain('Todas las cuentas');
  });

  it('busca por número o nombre, sin importar acentos ni mayúsculas', async () => {
    await render();
    await openAccounts();
    const search = root().querySelector<HTMLInputElement>('app-account-filter input')!;
    search.value = 'SUÉL';
    search.dispatchEvent(new Event('input'));
    await settle();

    expect(root().querySelectorAll('[role="checkbox"]').length).toBe(1);
    expect(text()).not.toContain('4.0Resultados');
  });

  it('al cambiar una fecha pide el período nuevo', async () => {
    await render();
    await write('report-from', '10/01/2020');
    await expectReport(`from=2020-01-10&to=${LAST}`, { ...FULL, from: '2020-01-10' });

    expect(byTestId('shown')[0]).toContain(`10/01/2020 – ${formatDate(LAST)}`);
  });

  it('con una fecha a medio escribir, inexistente o un rango invertido no pide nada', async () => {
    await render();
    await write('report-from', '10/01');
    expect(text()).not.toContain('La fecha no es válida.');
    await write('report-from', '31/02/2026');
    expect(text()).toContain('La fecha no es válida.');
    await write('report-from', '01/01/2999');
    expect(text()).toContain('No puede ser anterior a la fecha desde.');
    expect(byTestId('account').length).toBe(3);
  });

  it('cada calendario no deja elegir más allá de la otra fecha', async () => {
    await render();
    await write('report-from', `10${formatDate(FIRST).slice(2)}`);
    request(`from=${PREFIX}10&to=${LAST}`).flush(FULL);
    await write('report-to', `20${formatDate(FIRST).slice(2)}`);
    request(`from=${PREFIX}10&to=${PREFIX}20`).flush(FULL);
    await settle();

    const disabledDays = async (label: string) => {
      await click(
        root().querySelector<HTMLElement>(`[aria-label="Elegir ${label} en el calendario"]`)!,
      );
      const days = [
        ...root().querySelectorAll<HTMLButtonElement>(
          `[aria-label="Calendario de ${label}"] .grid button`,
        ),
      ];
      return days.filter((day) => day.disabled).map((day) => Number(day.textContent));
    };
    const until = await disabledDays('la fecha hasta');
    expect([until[0], until.at(-1)]).toEqual([1, 9]);
    const since = await disabledDays('la fecha desde');
    expect(since[0]).toBe(21);
  });

  it('ignora la respuesta de un pedido viejo', async () => {
    await render();
    await openAccounts();
    await click(buttonWith('4.1'));
    const old = request(`from=${FIRST}&to=${LAST}&accountIds=2`);
    await click(buttonWith('4.3'));
    await expectReport(`from=${FIRST}&to=${LAST}&accountIds=2,4`, FULL);
    old.flush(report([], []));
    await settle();

    expect(byTestId('account').length).toBe(3);
  });

  it('sin permiso lo dice, sin filtros', async () => {
    await create();
    request(`from=${FIRST}&to=${LAST}`).flush(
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
    request(`from=${FIRST}&to=${LAST}`).flush(null, failure);
    await settle();
    await click(buttonWith('Reintentar'));
    await expectReport(`from=${FIRST}&to=${LAST}`, FULL);

    await write('report-from', '10/01/2020');
    request(`from=2020-01-10&to=${LAST}`).flush(null, failure);
    await settle();
    expect(text()).toContain('No pudimos actualizar el reporte.');
    expect(byTestId('account').length).toBe(3);
  });

  // ---- Exportar (US-110) -------------------------------------------------

  const normalized = (element: Element) => element.textContent!.replace(/\s+/g, ' ').trim();
  const menuItems = () => [...root().querySelectorAll<HTMLButtonElement>('[role="menuitem"]')];
  const alert = () => root().querySelector('[role="alert"]');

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

  async function chooseExport(label: 'PDF' | 'Excel'): Promise<void> {
    await click(buttonWith('Exportar'));
    await click(menuItems().find((item) => normalized(item).startsWith(label))!);
  }

  const exportUrl = (query: string) => `/api/reports/income-expense/export?${query}`;

  it('exportar dice cuántas cuentas y de qué período, y ofrece PDF y Excel', async () => {
    await render();

    await click(buttonWith('Exportar'));
    const menu = root().querySelector('[role="menu"]')!;
    expect(normalized(menu)).toContain(
      `Exporta las 3 cuentas del período ${formatDate(FIRST)} – ${formatDate(LAST)}.`,
    );
    expect(menuItems().map((item) => normalized(item.querySelector('.font-semibold')!))).toEqual([
      'PDF',
      'Excel',
    ]);
    expect(menuItems().every((item) => !item.disabled)).toBe(true);
  });

  it('exporta lo que se ve, con las cuentas elegidas, y el archivo se descarga solo', async () => {
    const downloads = captureDownloads();
    await render();
    await openAccounts();
    await click(buttonWith('4.1'));
    await expectReport(`from=${FIRST}&to=${LAST}&accountIds=2`, report([item(2, 3000)], []));

    await chooseExport('Excel');
    expect(buttonWith('Generando Excel…').disabled).toBe(true);
    expect(root().querySelector('[role="menu"]')).toBeNull();

    const name = `ingresos-y-egresos_${FIRST}_${LAST}.xlsx`;
    http
      .expectOne(exportUrl(`from=${FIRST}&to=${LAST}&accountIds=2&format=xlsx`))
      .flush(new Blob(['PK']), {
        headers: { 'Content-Disposition': `attachment; filename="${name}"` },
      });
    await settle();

    expect(downloads).toEqual([name]);
    expect(buttonWith('Exportar').disabled).toBe(false);
  });

  it('sin movimientos el menú lo explica y no deja exportar', async () => {
    await render(report([], []));

    await click(buttonWith('Exportar'));
    expect(normalized(root().querySelector('[role="menu"]')!)).toContain(
      'No hay movimientos para exportar en este período.',
    );
    expect(menuItems().map((item) => item.disabled)).toEqual([true, true]);
  });

  it('si no se pudo generar lo avisa, no descarga nada y deja repetir la misma exportación', async () => {
    const downloads = captureDownloads();
    await render();

    await chooseExport('PDF');
    http
      .expectOne(exportUrl(`from=${FIRST}&to=${LAST}&format=pdf`))
      .flush(new Blob(['']), { status: 500, statusText: 'Server Error' });
    await vi.waitFor(() => expect(alert()).not.toBeNull());
    await settle();
    expect(normalized(alert()!)).toContain(
      'No se pudo generar el archivo PDF. No se descargó nada; podés volver a intentar.',
    );
    expect(downloads).toEqual([]);

    // Aunque los filtros cambien, se repite la que falló.
    await write('report-from', '10/01/2020');
    request(`from=2020-01-10&to=${LAST}`).flush(FULL);
    await settle();
    await click(buttonWith('Volver a intentar'));
    expect(alert()).toBeNull();
    http.expectOne(exportUrl(`from=${FIRST}&to=${LAST}&format=pdf`)).flush(new Blob(['%PDF']));
    await settle();
    expect(downloads).toEqual([`ingresos-y-egresos_${FIRST}_${LAST}.pdf`]);
  });

  it('si al exportar ya no hay movimientos lo avisa y actualiza el reporte', async () => {
    await render();

    await chooseExport('PDF');
    http
      .expectOne(exportUrl(`from=${FIRST}&to=${LAST}&format=pdf`))
      .flush(new Blob([JSON.stringify({ status: 409, title: '', code: 'NOTHING_TO_EXPORT' })]), {
        status: 409,
        statusText: 'Conflict',
      });
    await vi.waitFor(() => request(`from=${FIRST}&to=${LAST}`).flush(report([], [])));
    await settle();

    expect(normalized(alert()!)).toContain('No hay movimientos para exportar en este período.');
    expect(buttonWith('Volver a intentar')).toBeUndefined();
  });

  it('sin permiso no ofrece exportar', async () => {
    await create();
    request(`from=${FIRST}&to=${LAST}`).flush(
      { status: 403, title: 'Sin permiso', code: 'FORBIDDEN' },
      { status: 403, statusText: 'Forbidden' },
    );
    await settle();

    expect(buttonWith('Exportar')).toBeUndefined();
  });
});
