import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { monthName, todayIso } from '../../shared/format/date';
import { CollectionFollowUp } from './collection-follow-up';
import { CollectorSummary, FollowUp, Visit } from './collection-follow-up.service';

@Component({ template: '' })
class Blank {}

const MONTH = todayIso().slice(0, 7);
const [YEAR, MONTH_NUMBER] = MONTH.split('-').map(Number);

function summary(
  id: number,
  name: string,
  overrides: Partial<CollectorSummary> = {},
): CollectorSummary {
  return {
    collector: { id, name, isActive: true },
    assigned: 23,
    pending: 4,
    collected: 10,
    collectedAmount: 133200,
    alreadyPaid: 2,
    willPayLater: 3,
    notHome: 2,
    refused: 1,
    moved: 1,
    unrendered: 42000,
    ...overrides,
  };
}

const FOLLOW_UP: FollowUp = {
  month: MONTH,
  collectors: [
    summary(4, 'Ibáñez, Carlos'),
    summary(7, 'Quiroga, Ramón Alberto', {
      collector: { id: 7, name: 'Quiroga, Ramón Alberto', isActive: false },
      assigned: 19,
      collected: 9,
      collectedAmount: 118200,
      pending: 5,
      refused: 2,
      moved: 0,
      unrendered: 18500,
    }),
  ],
};

function visit(id: number, name: string, overrides: Partial<Visit> = {}): Visit {
  return {
    id,
    collector: { id: 4, name: 'Ibáñez, Carlos' },
    member: { id: 100 + id, memberNumber: 1000 + id, name, phone: '351 612-4480' },
    debt: 18000,
    result: 'PENDING',
    visitedOn: null,
    notes: null,
    payment: null,
    ...overrides,
  };
}

const VISITS: Visit[] = [
  visit(1, 'Álvarez, Pablo Martín', {
    member: { id: 101, memberNumber: 1188, name: 'Álvarez, Pablo Martín', phone: null },
  }),
  visit(2, 'Benítez, Marta Susana', { notes: 'Se anuló el cobro, volver a pasar', debt: 13200 }),
  visit(3, 'Sánchez, Carina Andrea', { debt: 0 }),
  visit(4, 'Acosta, Nélida Rosa', {
    result: 'COLLECTED',
    visitedOn: `${MONTH}-04`,
    payment: { id: 55, receiptNumber: 'C-000341', amount: 18000 },
    debt: 1500.5,
  }),
  visit(5, 'Fernández, Oscar Raúl', { result: 'ALREADY_PAID', visitedOn: `${MONTH}-04` }),
];

describe('CollectionFollowUp', () => {
  let fixture: ComponentFixture<CollectionFollowUp>;
  let http: HttpTestingController;

  const root = () => fixture.nativeElement as HTMLElement;
  const text = () => root().textContent!.replace(/\s+/g, ' ');
  const clean = (e: Element) => e.textContent!.replace(/\s+/g, ' ').trim();
  /** El texto de cada nodo, separado por un espacio: celdas y renglones vecinos no se pegan. */
  const words = (e: Element): string => {
    const walker = document.createTreeWalker(e, NodeFilter.SHOW_TEXT);
    const parts: string[] = [];
    while (walker.nextNode()) {
      const part = walker.currentNode.textContent!.replace(/\s+/g, ' ').trim();
      if (part) {
        parts.push(part);
      }
    }
    return parts.join(' ');
  };
  const byTestId = (id: string) => [...root().querySelectorAll(`[data-testid="${id}"]`)].map(clean);
  const buttonWith = (label: string) =>
    [...root().querySelectorAll('button')].find((b) => clean(b).includes(label))!;
  const rows = () =>
    [...root().querySelectorAll('[data-testid="visit"]')].map((row) =>
      [...row.querySelectorAll('[role="cell"]')].map(words),
    );

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  async function click(element: HTMLElement): Promise<void> {
    element.click();
    await settle();
  }

  async function choose(id: string, value: string): Promise<void> {
    const select = root().querySelector<HTMLSelectElement>(`#${id}`)!;
    select.value = value;
    select.dispatchEvent(new Event('change'));
    await settle();
  }

  async function write(value: string): Promise<void> {
    const input = root().querySelector<HTMLInputElement>('#follow-up-search')!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await settle();
  }

  async function expectSummaries(month: string, body: FollowUp): Promise<void> {
    http.expectOne(`/api/collection-follow-up?month=${month}`).flush(body);
    await settle();
  }

  async function expectVisits(query: string, items: Visit[], month = MONTH): Promise<void> {
    http.expectOne(`/api/collection-follow-up/visits?${query}`).flush({ month, items });
    await settle();
  }

  async function render(followUp = FOLLOW_UP, items = VISITS): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'socios/:id', component: Blank },
          { path: 'cobradores/cartera', component: Blank },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CollectionFollowUp);
    await settle();
    await expectSummaries(MONTH, followUp);
    if (followUp.collectors.length) {
      await expectVisits(
        `month=${MONTH}&collectorId=${followUp.collectors[0].collector.id}`,
        items,
      );
    }
  }

  afterEach(() => http.verify());

  it('arranca en el mes en curso con el primer cobrador, su resumen y lo sin rendir', async () => {
    await render();

    expect(root().querySelector<HTMLSelectElement>('#follow-up-month')!.value).toBe(
      String(MONTH_NUMBER),
    );
    expect(root().querySelector<HTMLSelectElement>('#follow-up-year')!.value).toBe(String(YEAR));
    expect(root().querySelector<HTMLSelectElement>('#follow-up-collector')!.value).toBe('4');
    expect(byTestId('figure')).toEqual([
      'Socios 23',
      'Cobrados 10 · $133.200',
      'Ya habían pagado 2',
      'Van a pagar después 3',
      'No estaban 2',
      'No quisieron pagar 1',
      'Se mudaron 1',
      'Pendientes 4',
      'Sin rendir $42.000',
    ]);
  });

  it('muestra cada visita con socio, número, deuda, resultado, nota, fecha y teléfono', async () => {
    await render();

    expect(rows()).toEqual([
      [
        'Álvarez, Pablo Martín N° 1188',
        '$18.000',
        'Pendiente',
        '— Sin visitar',
        '— Sin teléfono',
        '',
        '',
      ],
      [
        'Benítez, Marta Susana N° 1002',
        '$13.200',
        'Pendiente Se anuló el cobro, volver a pasar',
        '— Sin visitar',
        '351 612-4480',
        '',
        '',
      ],
      [
        'Sánchez, Carina Andrea N° 1003',
        'Sin deuda',
        'Pendiente',
        '— Sin visitar',
        '351 612-4480',
        '',
        '',
      ],
      [
        'Acosta, Nélida Rosa N° 1004',
        '$1.500,50',
        'Cobrado',
        `04/${String(MONTH_NUMBER).padStart(2, '0')}/${YEAR}`,
        '351 612-4480',
        'Ver recibo',
        '',
      ],
      [
        'Fernández, Oscar Raúl N° 1005',
        '$18.000',
        'Ya había pagado',
        `04/${String(MONTH_NUMBER).padStart(2, '0')}/${YEAR}`,
        '351 612-4480',
        '',
        '',
      ],
    ]);
    expect(byTestId('visit-count')).toEqual(['5 visitas']);
  });

  it('el nombre lleva a la ficha del socio', async () => {
    await render();
    const link = root().querySelector<HTMLAnchorElement>('[data-testid="visit"] a')!;
    expect(link.getAttribute('href')).toBe('/socios/101');
  });

  it('una visita cobrada abre su recibo con el número y el importe', async () => {
    await render();

    await click(buttonWith('Ver recibo'));

    const dialog = root().querySelector('[role="dialog"]')!;
    expect(dialog.getAttribute('aria-label')).toBe('Recibo N° C-000341');
    expect(clean(dialog)).toContain('Acosta, Nélida Rosa · N° 1004');
    expect(clean(dialog)).toContain('$18.000');
    await click(buttonWith('Cerrar'));
    expect(root().querySelector('[role="dialog"]')).toBeNull();
  });

  it('cambiar de cobrador trae su cartera', async () => {
    await render();

    await choose('follow-up-collector', '7');
    await expectVisits(`month=${MONTH}&collectorId=7`, [visit(9, 'Gómez, Liliana')]);

    expect(byTestId('figure')[0]).toBe('Socios 19');
    expect(byTestId('figure')[8]).toBe('Sin rendir $18.500');
    expect(rows().map((row) => row[0])).toEqual(['Gómez, Liliana N° 1009']);
  });

  it('elegir un período anterior pide ese mes y conserva el cobrador si tuvo cartera', async () => {
    await render();
    const previous = MONTH_NUMBER === 1 ? 12 : MONTH_NUMBER - 1;
    const year = MONTH_NUMBER === 1 ? YEAR - 1 : YEAR;
    const month = `${year}-${String(previous).padStart(2, '0')}`;

    if (MONTH_NUMBER === 1) {
      await choose('follow-up-year', String(year));
      await expectSummaries(`${year}-01`, FOLLOW_UP);
      await expectVisits(`month=${year}-01&collectorId=4`, VISITS, `${year}-01`);
    }
    await choose('follow-up-month', String(previous));
    await expectSummaries(month, {
      month,
      collectors: [FOLLOW_UP.collectors[1], FOLLOW_UP.collectors[0]],
    });
    await expectVisits(`month=${month}&collectorId=4`, VISITS, month);

    expect(root().querySelector<HTMLSelectElement>('#follow-up-collector')!.value).toBe('4');
  });

  it('filtra por uno o varios resultados', async () => {
    await render();

    await click(buttonWith('Resultado: todos'));
    await click(buttonWith('Cobrado'));
    await expectVisits(`month=${MONTH}&collectorId=4&results=COLLECTED`, [VISITS[3]]);
    await click(buttonWith('Pendiente'));
    await expectVisits(
      `month=${MONTH}&collectorId=4&results=COLLECTED,PENDING`,
      VISITS.slice(0, 4),
    );

    expect(buttonWith('Resultado (2)')).toBeTruthy();
  });

  it('«A quién volver» trae solo los que van a pagar después y los que no estaban', async () => {
    await render();

    await click(buttonWith('A quién volver'));
    await expectVisits(`month=${MONTH}&collectorId=4&results=WILL_PAY_LATER,NOT_HOME`, [
      visit(6, 'Medina, Jorge', { result: 'WILL_PAY_LATER', visitedOn: `${MONTH}-06` }),
    ]);

    expect(rows()[0][2]).toBe('Va a pagar después');
    expect(rows()[0][4]).toBe('351 612-4480');
    expect(buttonWith('A quién volver').getAttribute('aria-pressed')).toBe('true');
  });

  it('buscar un socio trae sus visitas de cualquier cobrador, sin el resumen', async () => {
    await render();

    await write('Gómez');
    await expectVisits(`month=${MONTH}&search=G%C3%B3mez`, [
      visit(9, 'Gómez, Raúl Esteban', {
        result: 'COLLECTED',
        payment: { id: 1, receiptNumber: 'C-1', amount: 1 },
      }),
      visit(10, 'Gómez, Liliana', {
        collector: { id: 7, name: 'Quiroga, Ramón Alberto' },
        result: 'NOT_HOME',
      }),
    ]);

    expect(byTestId('summary')).toEqual([]);
    expect(byTestId('search-note')[0]).toContain('«Gómez», de cualquier cobrador');
    expect(rows().map((row) => row[0])).toEqual(['Ibáñez, Carlos', 'Quiroga, Ramón Alberto']);
  });

  it('sin resultados lo informa y limpia los filtros', async () => {
    await render();

    await write('Luna');
    await expectVisits(`month=${MONTH}&search=Luna`, []);

    expect(byTestId('no-visits')[0]).toContain(
      'Ningún registro coincide con los filtros aplicados',
    );
    expect(byTestId('visit')).toEqual([]);
    await click(buttonWith('Limpiar filtros'));
    await expectVisits(`month=${MONTH}&collectorId=4`, VISITS);
    expect(byTestId('visit')).toHaveLength(5);
  });

  it('«Comparar todos» muestra el resumen de cada cobrador, activo o no', async () => {
    await render();

    await click(buttonWith('Comparar todos'));

    expect([...root().querySelectorAll('[data-testid="collector-row"]')].map(words)).toEqual([
      'Ibáñez, Carlos 23 10 · $133.200 2 3 2 1 1 4 $42.000',
      'Quiroga, Ramón Alberto Inactivo 19 9 · $118.200 2 3 2 2 0 5 $18.500',
    ]);
    expect(root().querySelector<HTMLSelectElement>('#follow-up-collector')!.disabled).toBe(true);
    expect(byTestId('visit')).toEqual([]);

    // Desde la comparación se abre la cartera de un cobrador.
    await click(buttonWith('Quiroga, Ramón Alberto'));
    await expectVisits(`month=${MONTH}&collectorId=7`, []);
    expect(byTestId('figure')[0]).toBe('Socios 19');
  });

  it('sin carteras en el período lo informa', async () => {
    await render({ month: MONTH, collectors: [] });

    expect(byTestId('no-portfolios')[0]).toContain(
      `No hay carteras en ${monthName(MONTH_NUMBER)} ${YEAR}`,
    );
    expect(byTestId('visit')).toEqual([]);
  });

  it('lleva a armar la cartera con el mes y el cobrador', async () => {
    await render();
    const link = [...root().querySelectorAll('a')].find((a) => clean(a) === 'Armar cartera')!;
    expect(link.getAttribute('href')).toBe(`/cobradores/cartera?mes=${MONTH}&cobrador=4`);

    await click(link);
    expect(TestBed.inject(Router).url).toBe(`/cobradores/cartera?mes=${MONTH}&cobrador=4`);
  });

  it('sin permiso lo informa', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CollectionFollowUp);
    await settle();
    http
      .expectOne(`/api/collection-follow-up?month=${MONTH}`)
      .flush(
        { status: 403, title: 'Prohibido', code: 'FORBIDDEN' },
        { status: 403, statusText: 'Forbidden' },
      );
    await settle();

    expect(text()).toContain('No tenés acceso al seguimiento de cobradores');
  });
});
