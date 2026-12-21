import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { formatDate, monthName, todayIso } from '../../shared/format/date';
import { financialAccount } from '../financial-accounts/testing';
import { AccountStatementPage } from './account-statement';
import { AccountStatement, StatementLine } from './account-statement.service';

const [YEAR, MONTH] = todayIso().split('-').map(Number);
const PREFIX = todayIso().slice(0, 8);
const FIRST = `${PREFIX}01`;
const LAST = `${PREFIX}${new Date(Date.UTC(YEAR, MONTH, 0)).getUTCDate()}`;
const PERIOD = `from=${FIRST}&to=${LAST}`;
/** El cierre del día anterior al primero del mes. */
const BEFORE = new Date(Date.UTC(YEAR, MONTH - 1, 0));
const BEFORE_TEXT = formatDate(
  `${BEFORE.getUTCFullYear()}-${String(BEFORE.getUTCMonth() + 1).padStart(2, '0')}-${String(BEFORE.getUTCDate()).padStart(2, '0')}`,
);

const FINANCIAL = [
  financialAccount({ id: 10, name: 'Mercado Pago', accountType: 'WALLET' }),
  financialAccount({ id: 11, name: 'Caja anexo', isActive: false }),
  financialAccount({ id: 12, name: 'Banco Provincia', accountType: 'BANK' }),
];

function line(detail: string, overrides: Partial<StatementLine> = {}): StatementLine {
  return {
    date: `${PREFIX}02`,
    detail,
    reference: null,
    counterpartAccount: null,
    amountIn: 100,
    amountOut: null,
    balance: 1100,
    ...overrides,
  };
}

function statement(
  items: StatementLine[],
  overrides: Partial<AccountStatement> = {},
): AccountStatement {
  return {
    from: FIRST,
    to: LAST,
    financialAccount: { id: 12, name: 'Banco Provincia', isActive: true },
    openingBalance: 1000,
    totalIn: 0,
    totalOut: 0,
    closingBalance: 1000,
    items,
    page: 0,
    size: 25,
    total: items.length,
    ...overrides,
  };
}

const FULL = statement(
  [
    line('Cobro a socios', { reference: '004522', amountIn: 44000, balance: 45000 }),
    line('Depósito de caja', {
      counterpartAccount: { id: 10, name: 'Mercado Pago' },
      amountIn: 850000,
      balance: 895000,
    }),
    line('Transferencia', {
      counterpartAccount: { id: 10, name: 'Mercado Pago' },
      amountIn: null,
      amountOut: 200000,
      balance: 695000,
    }),
    line('Factura gas', {
      reference: 'B 0003-00189',
      amountIn: null,
      amountOut: 890000,
      balance: -195000,
    }),
  ],
  { totalIn: 894000, totalOut: 1090000, closingBalance: -195000 },
);

/** 60 líneas en total, de las que se ve la página pedida. */
function many(page: number, size = 25): AccountStatement {
  const count = Math.max(0, Math.min(size, 60 - page * size));
  const items = Array.from({ length: count }, (_, i) =>
    line(`Línea ${page * size + i + 1}`, { balance: 1000 + (page * size + i + 1) * 100 }),
  );
  return statement(items, {
    page,
    size,
    total: 60,
    totalIn: 6000,
    closingBalance: 7000,
  });
}

describe('AccountStatementPage', () => {
  let fixture: ComponentFixture<AccountStatementPage>;
  let http: HttpTestingController;

  const root = () => fixture.nativeElement as HTMLElement;
  const text = () => root().textContent!.replace(/\s+/g, ' ');
  const clean = (e: Element) => e.textContent!.replace(/\s+/g, ' ').trim();
  const byTestId = (id: string) => [...root().querySelectorAll(`[data-testid="${id}"]`)].map(clean);
  const buttonWith = (label: string) =>
    [...root().querySelectorAll('button')].find((b) => b.textContent!.includes(label))!;
  const options = () => [...root().querySelectorAll('[role="option"]')];
  const cells = () =>
    [...root().querySelectorAll('[data-testid="line"]')].map((row) =>
      [...row.querySelectorAll('[role="cell"]')].map(clean),
    );

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  async function click(element: Element): Promise<void> {
    (element as HTMLElement).click();
    await settle();
  }

  async function write(id: string, value: string): Promise<void> {
    const input = root().querySelector<HTMLInputElement>(`#${id}`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await settle();
  }

  const request = (query: string) =>
    http.expectOne(`/api/reports/financial-account-statement?${query}`);

  async function expectReport(query: string, body: AccountStatement): Promise<void> {
    request(query).flush(body);
    await settle();
  }

  async function create(): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AccountStatementPage);
    http.expectOne('/api/financial-accounts').flush(FINANCIAL);
    await settle();
  }

  async function choose(name: string): Promise<void> {
    await click(root().querySelector('#financial-account-select')!);
    await click(options().find((option) => option.textContent!.includes(name))!);
  }

  async function render(body = FULL, id = 12, name = 'Banco Provincia'): Promise<void> {
    await create();
    await choose(name);
    await expectReport(`financialAccountId=${id}&${PERIOD}&page=0&size=25`, body);
  }

  afterEach(() => http.verify());

  it('al entrar pide elegir una cuenta y no pide movimientos', async () => {
    await create();

    expect(byTestId('choose')).toEqual([
      'Elegí una cuenta financieraVas a ver sus movimientos y saldos del período.',
    ]);
    expect(root().querySelector('#financial-account-select')!.textContent).toContain(
      'Elegí una cuenta',
    );
    expect(byTestId('opening')).toEqual([]);
    expect(byTestId('line')).toEqual([]);
  });

  it('ofrece todas las cuentas por nombre, con las inactivas marcadas y la elegida con su check', async () => {
    await render();
    await click(root().querySelector('#financial-account-select')!);

    expect(options().map(clean)).toEqual([
      'Banco Provincia',
      'Caja anexo Inactiva',
      'Mercado Pago',
    ]);
    expect(options().map((o) => o.getAttribute('aria-selected'))).toEqual([
      'true',
      'false',
      'false',
    ]);
  });

  it('con una cuenta, muestra el mes en curso con saldos, totales y cada línea con su saldo', async () => {
    await render();

    expect(byTestId('shown')).toEqual([`${monthName(MONTH)} ${YEAR} · Banco Provincia`]);
    expect(byTestId('opening')).toEqual([`Saldo inicial$1.000al ${BEFORE_TEXT}`]);
    expect(byTestId('total-in')).toEqual(['Entradas$894.000']);
    expect(byTestId('total-out')).toEqual(['Salidas$1.090.000']);
    expect(byTestId('closing')).toEqual([`Saldo final-$195.000al ${formatDate(LAST)}`]);

    const date = formatDate(`${PREFIX}02`);
    expect(cells()).toEqual([
      [date, 'Cobro a socios', '004522', '$44.000', '', '$45.000'],
      [
        date,
        'Depósito de caja · desde Mercado Pago',
        '—Sin comprobante',
        '$850.000',
        '',
        '$895.000',
      ],
      [date, 'Transferencia · a Mercado Pago', '—Sin comprobante', '', '$200.000', '$695.000'],
      [date, 'Factura gas', 'B 0003-00189', '', '$890.000', '-$195.000'],
    ]);
    expect(byTestId('opening-row')).toEqual([`Saldo al ${BEFORE_TEXT}$1.000`]);
    expect(byTestId('closing-row')).toEqual([`Saldo al ${formatDate(LAST)} -$195.000`]);
    expect(byTestId('range')).toEqual(['Mostrando 1–4 de 4 líneas']);
  });

  it('sin movimientos informa que el saldo no cambió, con los saldos', async () => {
    await render(statement([]));

    expect(text()).toContain('No hubo movimientos en este período');
    expect(text()).toContain(
      `El saldo no cambió entre el ${formatDate(FIRST)} y el ${formatDate(LAST)}.`,
    );
    expect(byTestId('opening')[0]).toContain('$1.000');
    expect(byTestId('closing')[0]).toContain('$1.000');
    expect(byTestId('line')).toEqual([]);
    expect(root().querySelector('nav[aria-label="Páginas"]')).toBeNull();
  });

  it('pasa de página: el saldo inicial solo arriba de la primera y el final al pie de la última', async () => {
    await render(many(0));
    expect(byTestId('line').length).toBe(25);
    expect(byTestId('opening-row').length).toBe(1);
    expect(byTestId('closing-row')).toEqual([]);

    await click(buttonWith('Siguiente'));
    await expectReport(`financialAccountId=12&${PERIOD}&page=1&size=25`, many(1));
    expect(byTestId('range')).toEqual(['Mostrando 26–50 de 60 líneas']);
    expect(cells()[0]).toEqual([
      formatDate(`${PREFIX}02`),
      'Línea 26',
      '—Sin comprobante',
      '$100',
      '',
      '$3.600',
    ]);
    expect(byTestId('opening-row')).toEqual([]);
    expect(byTestId('closing-row')).toEqual([]);
    expect(byTestId('closing')[0]).toContain('$7.000');

    await click(root().querySelector('[aria-label="Página 3"]')!);
    await expectReport(`financialAccountId=12&${PERIOD}&page=2&size=25`, many(2));
    expect(byTestId('closing-row').length).toBe(1);
    expect(buttonWith('Siguiente').disabled).toBe(true);

    await click(buttonWith('Anterior'));
    await expectReport(`financialAccountId=12&${PERIOD}&page=1&size=25`, many(1));
    expect(byTestId('line')[0]).toContain('Línea 26');
  });

  it('al elegir otro tamaño de página vuelve a la primera', async () => {
    await render(many(0));
    await click(buttonWith('Siguiente'));
    await expectReport(`financialAccountId=12&${PERIOD}&page=1&size=25`, many(1));

    const select = root().querySelector<HTMLSelectElement>('#account-statement-page-size')!;
    select.value = '50';
    select.dispatchEvent(new Event('change'));
    await settle();
    await expectReport(`financialAccountId=12&${PERIOD}&page=0&size=50`, many(0, 50));

    expect(byTestId('line').length).toBe(50);
  });

  it('al cambiar de tamaño o de página, si la tabla quedó arriba, sube a su comienzo', async () => {
    await render(many(0));
    const table = root().querySelector<HTMLElement>('[role="table"]')!;
    const scrolled = vi.fn();
    table.scrollIntoView = scrolled;
    vi.spyOn(table, 'getBoundingClientRect').mockReturnValue({ top: -900 } as DOMRect);

    const select = root().querySelector<HTMLSelectElement>('#account-statement-page-size')!;
    select.value = '50';
    select.dispatchEvent(new Event('change'));
    await settle();
    expect(scrolled).not.toHaveBeenCalled();
    await expectReport(`financialAccountId=12&${PERIOD}&page=0&size=50`, many(0, 50));
    expect(scrolled).toHaveBeenCalledWith({ block: 'start' });

    await click(buttonWith('Siguiente'));
    await expectReport(`financialAccountId=12&${PERIOD}&page=1&size=50`, many(1, 50));
    expect(scrolled).toHaveBeenCalledTimes(2);
  });

  it('si la tabla se ve desde su comienzo, no mueve el scroll', async () => {
    await render(many(0));
    const table = root().querySelector<HTMLElement>('[role="table"]')!;
    const scrolled = vi.fn();
    table.scrollIntoView = scrolled;
    vi.spyOn(table, 'getBoundingClientRect').mockReturnValue({ top: 380 } as DOMRect);

    await click(buttonWith('Siguiente'));
    await expectReport(`financialAccountId=12&${PERIOD}&page=1&size=25`, many(1));
    expect(scrolled).not.toHaveBeenCalled();
  });

  it('al cambiar la cuenta o el período vuelve a la primera página', async () => {
    await render(many(0));
    await click(buttonWith('Siguiente'));
    await expectReport(`financialAccountId=12&${PERIOD}&page=1&size=25`, many(1));

    await choose('Caja anexo');
    await expectReport(
      `financialAccountId=11&${PERIOD}&page=0&size=25`,
      statement([], { financialAccount: { id: 11, name: 'Caja anexo', isActive: false } }),
    );
    expect(byTestId('shown')[0]).toContain('Caja anexo');

    await write('report-from', '10/01/2020');
    await expectReport(`financialAccountId=11&from=2020-01-10&to=${LAST}&page=0&size=25`, {
      ...FULL,
      from: '2020-01-10',
    });
    expect(byTestId('shown')[0]).toContain(`10/01/2020 – ${formatDate(LAST)}`);
    expect(byTestId('opening')[0]).toContain('al 09/01/2020');
  });

  it('con una fecha inexistente o un rango invertido no pide nada', async () => {
    await render();
    await write('report-from', '31/02/2026');
    expect(text()).toContain('La fecha no es válida.');
    await write('report-from', '01/01/2999');
    expect(text()).toContain('No puede ser anterior a la fecha desde.');
    expect(byTestId('line').length).toBe(4);
  });

  it('limpiar filtros vuelve al mes en curso y sin cuenta', async () => {
    await render();
    await write('report-from', '10/01/2020');
    request(`financialAccountId=12&from=2020-01-10&to=${LAST}&page=0&size=25`);

    await click(buttonWith('Limpiar filtros'));
    expect(byTestId('choose').length).toBe(1);
    expect(root().querySelector<HTMLInputElement>('#report-from')!.value).toBe(formatDate(FIRST));
    expect(buttonWith('Limpiar filtros').disabled).toBe(true);
  });

  it('ignora la respuesta de un pedido viejo', async () => {
    await render();
    await choose('Mercado Pago');
    const old = request(`financialAccountId=10&${PERIOD}&page=0&size=25`);
    await choose('Caja anexo');
    await expectReport(`financialAccountId=11&${PERIOD}&page=0&size=25`, FULL);
    old.flush(statement([]));
    await settle();

    expect(byTestId('line').length).toBe(4);
  });

  it('sin permiso lo dice, sin filtros', async () => {
    await create();
    await choose('Banco Provincia');
    request(`financialAccountId=12&${PERIOD}&page=0&size=25`).flush(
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
    await choose('Banco Provincia');
    request(`financialAccountId=12&${PERIOD}&page=0&size=25`).flush(null, failure);
    await settle();
    await click(buttonWith('Reintentar'));
    await expectReport(`financialAccountId=12&${PERIOD}&page=0&size=25`, FULL);

    await write('report-from', '10/01/2020');
    request(`financialAccountId=12&from=2020-01-10&to=${LAST}&page=0&size=25`).flush(null, failure);
    await settle();
    expect(text()).toContain('No pudimos actualizar el resumen.');
    expect(byTestId('line').length).toBe(4);
  });

  // ---- Exportar (US-110) -------------------------------------------------

  const dialog = () => root().querySelector('[role="dialog"]');
  const inDialog = (label: string) =>
    [...dialog()!.querySelectorAll('button')].find((b) => clean(b).includes(label))!;
  const accountsInDialog = () =>
    [...dialog()!.querySelectorAll('[role="checkbox"]')].map(
      (box) => `${box.getAttribute('aria-checked') === 'true' ? '☑' : '☐'} ${clean(box)}`,
    );
  const exportUrl = (query: string) => `/api/reports/financial-account-statement/export?${query}`;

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

  it('exportar abre el modal con el período de la pantalla y la cuenta que se ve elegida', async () => {
    await render();

    const open = buttonWith('Exportar');
    expect(open.getAttribute('aria-haspopup')).toBe('dialog');
    await click(open);

    expect(dialog()!.getAttribute('aria-label')).toBe('Exportar resumen de cuentas');
    expect(byTestId('export-period')).toEqual([
      `Período: ${formatDate(FIRST)} – ${formatDate(LAST)}`,
    ]);
    expect(accountsInDialog()).toEqual([
      '☑ Banco Provincia',
      '☐ Caja anexo Inactiva',
      '☐ Mercado Pago',
    ]);
    expect(
      [...dialog()!.querySelectorAll('[role="radio"]')].map(
        (radio) => `${radio.getAttribute('aria-checked')} ${clean(radio)}`,
      ),
    ).toEqual(['true PDFPara imprimir o compartir', 'false ExcelPara trabajar los datos (.xlsx)']);
  });

  it('exporta las cuentas elegidas en el orden del selector y el archivo se descarga solo', async () => {
    const downloads = captureDownloads();
    await render();
    await click(buttonWith('Exportar'));

    await click(inDialog('Mercado Pago'));
    await click(inDialog('Caja anexo'));
    await click(inDialog('Excel'));
    await click(inDialog('Exportar'));

    expect(dialog()).toBeNull();
    expect(buttonWith('Generando Excel…').disabled).toBe(true);
    const name = `resumen-de-cuentas_${FIRST}_${LAST}.xlsx`;
    http
      .expectOne(exportUrl(`format=xlsx&${PERIOD}&financialAccountIds=12,11,10`))
      .flush(new Blob(['PK']), {
        headers: { 'Content-Disposition': `attachment; filename="${name}"` },
      });
    await settle();

    expect(downloads).toEqual([name]);
    expect(buttonWith('Exportar').disabled).toBe(false);
  });

  it('sin ninguna cuenta elegida no se puede exportar', async () => {
    await render();
    await click(buttonWith('Exportar'));

    await click(inDialog('Banco Provincia'));
    expect(accountsInDialog().every((account) => account.startsWith('☐'))).toBe(true);
    expect(inDialog('Exportar').disabled).toBe(true);

    await click(inDialog('Elegir todas'));
    expect(accountsInDialog().every((account) => account.startsWith('☑'))).toBe(true);
    expect(inDialog('Exportar').disabled).toBe(false);

    await click(inDialog('Quitar todas'));
    expect(inDialog('Exportar').disabled).toBe(true);
  });

  it('antes de elegir una cuenta, el modal viene sin ninguna y con el período de los filtros', async () => {
    await create();

    await click(buttonWith('Exportar'));
    expect(accountsInDialog()).toEqual([
      '☐ Banco Provincia',
      '☐ Caja anexo Inactiva',
      '☐ Mercado Pago',
    ]);
    expect(byTestId('export-period')).toEqual([
      `Período: ${formatDate(FIRST)} – ${formatDate(LAST)}`,
    ]);
    expect(inDialog('Exportar').disabled).toBe(true);
  });

  it('cancelar cierra el modal sin exportar', async () => {
    await render();
    await click(buttonWith('Exportar'));

    await click(inDialog('Cancelar'));
    expect(dialog()).toBeNull();
  });

  it('si no se pudo generar lo avisa y deja repetir la misma exportación', async () => {
    const downloads = captureDownloads();
    await render();
    await click(buttonWith('Exportar'));
    await click(inDialog('Exportar'));

    const url = exportUrl(`format=pdf&${PERIOD}&financialAccountIds=12`);
    http.expectOne(url).flush(new Blob(['']), { status: 500, statusText: 'Server Error' });
    await vi.waitFor(() => expect(root().querySelector('[role="alert"]')).not.toBeNull());
    await settle();
    expect(clean(root().querySelector('[role="alert"]')!)).toContain(
      'No se pudo generar el archivo PDF. No se descargó nada; podés volver a intentar.',
    );
    expect(downloads).toEqual([]);

    await click(buttonWith('Volver a intentar'));
    http.expectOne(url).flush(new Blob(['%PDF']));
    await settle();
    expect(downloads).toEqual([`resumen-de-cuentas_${FIRST}_${LAST}.pdf`]);
  });
});
