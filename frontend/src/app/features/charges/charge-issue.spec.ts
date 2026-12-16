import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { todayIso } from '../../shared/format/date';
import { MemberProfile } from '../members/members.service';
import { ChargeIssue } from './charge-issue';
import { ChargePreview, PeriodPreview } from './charge-issue.service';

@Component({ template: '' })
class Blank {}

const YEAR = Number(todayIso().slice(0, 4));

function member(overrides: Partial<MemberProfile> = {}): MemberProfile {
  return {
    id: 5,
    memberNumber: 1204,
    status: 'ACTIVE',
    joinedOn: `${YEAR - 1}-03-15`,
    leftOn: null,
    isMinor: false,
    person: {
      id: 50,
      firstName: 'Rodrigo',
      lastName: 'Sosa',
      documentType: 'DNI',
      documentNumber: '45118740',
      birthDate: null,
      email: null,
      phone: null,
      address: null,
    },
    category: { id: 2, name: 'Cadete', isActive: true },
    familyGroup: null,
    ...overrides,
  };
}

function period(month: number, overrides: Partial<PeriodPreview> = {}): PeriodPreview {
  return {
    year: YEAR,
    month,
    dueDate: `${YEAR}-0${month}-10`,
    isPastDue: false,
    unavailable: [],
    ...overrides,
  };
}

function preview(periods: PeriodPreview[] = [], overrides: Partial<ChargePreview> = {}) {
  return {
    proposedDueDate: `${YEAR + 1}-01-12`,
    membership: { concept: { id: 1, name: null, currentPrice: 8500 } },
    groups: [
      {
        enrollmentId: 70,
        group: { id: 7, name: 'Sub-14', discipline: { id: 4, name: 'Vóley' } },
        proposedConceptId: 11,
        concepts: [
          { id: 11, name: 'Tarifa Cadete', currentPrice: 9800 },
          { id: 12, name: 'Media cuota', currentPrice: 4900 },
        ],
      },
    ],
    others: [
      { id: 21, name: 'Seguro deportivo', currentPrice: 3200 },
      { id: 22, name: 'Carné', currentPrice: 0 },
    ],
    periods,
    ...overrides,
  } satisfies ChargePreview;
}

function clean(node: Element | null | undefined): string {
  return (node?.textContent ?? '').replace(/\s+/g, ' ').trim();
}

describe('ChargeIssue', () => {
  let fixture: ComponentFixture<ChargeIssue>;
  let http: HttpTestingController;
  let el: HTMLElement;

  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  };

  async function open(memberId: string | null = '5'): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: '**', component: Blank }]),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { queryParamMap: convertToParamMap(memberId ? { socio: memberId } : {}) },
          },
        },
      ],
    });
    fixture = TestBed.createComponent(ChargeIssue);
    http = TestBed.inject(HttpTestingController);
    el = fixture.nativeElement;
    await settle();
    flushYear(YEAR);
    await settle();
  }

  function flushYear(year: number, months = 12): void {
    http.expectOne(`/api/billing-periods?year=${year}`).flush(
      Array.from({ length: months }, (_, i) => ({
        id: i + 1,
        year,
        month: i + 1,
        dueDate: `${year}-01-10`,
        status: 'OPEN',
      })),
    );
  }

  const previewRequest = (): TestRequest =>
    http.expectOne((request) => request.url === '/api/members/5/charges/preview');

  async function flushPreview(body: ChargePreview): Promise<TestRequest> {
    const request = previewRequest();
    request.flush(body);
    await settle();
    return request;
  }

  /** Con el socio de la ficha y sus conceptos cargados. */
  async function openWithMember(body = preview()): Promise<void> {
    await open();
    http.expectOne('/api/members/5').flush(member());
    await settle();
    http.match((request) => request.url.endsWith('/enrollments')).forEach((r) => r.flush([]));
    await flushPreview(body);
  }

  const button = (text: string) =>
    [...el.querySelectorAll('button')].find(
      (b) => clean(b) === text || b.getAttribute('aria-label') === text,
    )!;
  const checkbox = (text: string) =>
    [...el.querySelectorAll<HTMLButtonElement>('[role="checkbox"]')].find((b) =>
      clean(b).includes(text),
    )!;
  const tableRows = () => [...el.querySelectorAll('table tr')].map((row) => clean(row));
  const alert = () => clean(el.querySelector('[role="alert"]'));

  async function click(target: HTMLElement): Promise<void> {
    target.click();
    await settle();
  }

  /** Elige el mes y responde la previa. */
  async function chooseMonth(name: string, body: ChargePreview): Promise<TestRequest> {
    await click(button(name));
    return flushPreview(body);
  }

  it('desde la ficha trae al socio sin poder cambiarlo, y lo habitual ya seleccionado', async () => {
    await openWithMember();
    expect(clean(el.querySelector('[data-testid="chosen-member"]'))).toContain('Sosa, Rodrigo');
    expect(button('Cambiar')).toBeUndefined();
    expect(checkbox('Cuota societaria · Cadete').getAttribute('aria-checked')).toBe('true');
    expect(checkbox('Vóley · Sub-14').getAttribute('aria-checked')).toBe('true');
    expect(checkbox('Seguro deportivo').getAttribute('aria-checked')).toBe('false');
    expect(checkbox('Carné').disabled).toBe(true);
    expect(clean(el)).toContain('Precio vigente $0: no se puede emitir');
    expect(button('Confirmar emisión').disabled).toBe(true);
  });

  it('la previa muestra mes por mes lo que se emite y cambia con la selección', async () => {
    await openWithMember();
    await click(button('Marzo'));
    previewRequest().flush(preview([period(3)]));
    await click(button('Abril'));
    const request = await flushPreview(
      preview([
        period(3, {
          unavailable: [{ chargeType: 'MEMBERSHIP', enrollmentId: null, reason: 'ALREADY_ISSUED' }],
        }),
        period(4),
      ]),
    );
    expect(request.request.params.get('periods')).toBe(`${YEAR}-03,${YEAR}-04`);
    const rows = tableRows();
    expect(rows[1]).toContain('Ya emitido');
    expect(rows[1]).toContain('$9.800');
    expect(clean(el.querySelector('[data-testid="grand-total"]'))).toContain('28.100');

    await click(button('Media cuota'));
    expect(clean(el.querySelector('[data-testid="grand-total"]'))).toContain('18.300');
    await click(checkbox('Vóley'));
    await click(checkbox('Cuota societaria'));
    expect(clean(el)).toContain('Elegí al menos un concepto.');
    expect(button('Confirmar emisión').disabled).toBe(true);
  });

  it('emite lo seleccionado y muestra el resultado', async () => {
    await openWithMember();
    await chooseMonth('Marzo', preview([period(3)]));
    await click(checkbox('Seguro deportivo'));
    await click(button('Media cuota'));
    await click(button('Confirmar emisión'));
    const request = http.expectOne('/api/members/5/charges');
    expect(request.request.body).toEqual({
      periods: [{ year: YEAR, month: 3 }],
      membership: true,
      groups: [{ enrollmentId: 70, conceptId: 12 }],
      otherConceptIds: [21],
      dueDate: null,
    });
    expect(button('Emitiendo cargos…').disabled).toBe(true);
    request.flush([
      {
        id: 1,
        year: YEAR,
        month: 3,
        chargeType: 'MEMBERSHIP',
        enrollmentId: null,
        conceptId: 1,
        description: 'Cuota societaria - Cadete - Marzo',
        amount: 8500,
        incomeAccountId: 1,
        billedToPersonId: 50,
        dueDate: `${YEAR}-03-10`,
        status: 'PENDING',
      },
    ]);
    await settle();
    expect(clean(el.querySelector('[role="status"]'))).toContain('Cargo emitido');
    expect(clean(el)).toContain('Cuota societaria - Cadete - Marzo');
  });

  it('el vencimiento propio se habilita solo con meses vencidos, con el propuesto', async () => {
    await openWithMember();
    const field = () => el.querySelector<HTMLInputElement>('#issue-due-date')!;
    expect(field().disabled).toBe(true);
    await chooseMonth('Marzo', preview([period(3, { isPastDue: true })]));
    expect(field().disabled).toBe(false);
    expect(field().value).toBe(`12/01/${YEAR + 1}`);

    field().value = '99/99/2026';
    field().dispatchEvent(new Event('input'));
    await settle();
    expect(button('Confirmar emisión').disabled).toBe(true);

    field().value = `20/01/${YEAR + 1}`;
    field().dispatchEvent(new Event('input'));
    await settle();
    await click(button('Confirmar emisión'));
    expect(http.expectOne('/api/members/5/charges').request.body.dueDate).toBe(`${YEAR + 1}-01-20`);
  });

  it('no deja elegir meses anteriores al ingreso ni de un año sin abrir', async () => {
    await openWithMember();
    const select = el.querySelector<HTMLSelectElement>('#issue-year')!;
    const go = async (year: number, months: number) => {
      select.value = String(year);
      select.dispatchEvent(new Event('change'));
      await settle();
      flushYear(year, months);
      await settle();
    };
    await go(YEAR - 1, 12);
    expect(button('Febrero').disabled).toBe(true);
    expect(button('Marzo').disabled).toBe(false);
    await go(YEAR + 1, 0);
    expect(button('Marzo').disabled).toBe(true);
    expect(clean(el.querySelector('[data-testid="year-closed"]'))).toContain(
      `El año ${YEAR + 1} todavía no está abierto`,
    );
  });

  it('lo que no se puede emitir en ningún mes no se puede seleccionar, y dice por qué', async () => {
    await openWithMember();
    await chooseMonth(
      'Marzo',
      preview([
        period(3, {
          unavailable: [
            { chargeType: 'MEMBERSHIP', enrollmentId: null, reason: 'ALREADY_ISSUED' },
            { chargeType: 'ACTIVITY', enrollmentId: 70, reason: 'NOT_BILLED_MONTH' },
          ],
        }),
      ]),
    );
    expect(checkbox('Cuota societaria').disabled).toBe(true);
    expect(clean(el.querySelector('[data-testid="membership-option"]'))).toContain('Ya emitido');
    expect(clean(el.querySelector('[data-testid="group-option"]'))).toContain('No se cobra');
  });

  it('al vitalicio no le ofrece la cuota', async () => {
    await openWithMember(
      preview([], { membership: { concept: { id: 1, name: null, currentPrice: 0 } } }),
    );
    expect(checkbox('Cuota societaria').disabled).toBe(true);
    expect(clean(el.querySelector('[data-testid="membership-option"]'))).toContain('no paga cuota');
  });

  it('si faltan datos dice cuáles y vuelve a pedir la previa', async () => {
    await openWithMember();
    await chooseMonth('Marzo', preview([period(3)]));
    await click(button('Confirmar emisión'));
    http.expectOne('/api/members/5/charges').flush(
      {
        status: 409,
        title: 'Faltan datos',
        code: 'MISSING_BILLING_DATA',
        details: {
          missing: [
            { reason: 'NO_ACCOUNT', conceptId: 11 },
            { reason: 'NO_GUARDIAN', conceptId: null },
          ],
        },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
    await flushPreview(preview([period(3)]));
    expect(alert()).toContain('No se emitió ningún cargo');
    expect(alert()).toContain('Vóley · Sub-14 · Tarifa Cadete no tiene una cuenta');
    expect(alert()).toContain('no tiene un responsable primario');
    expect(button('Confirmar emisión').disabled).toBe(false);
  });

  it('solo vale la última previa pedida', async () => {
    await openWithMember();
    await click(button('Marzo'));
    const first = previewRequest();
    await click(button('Abril'));
    await flushPreview(preview([period(3), period(4)]));
    first.flush(preview([period(3)]));
    await settle();
    expect(tableRows()).toHaveLength(4);
  });

  it('a un socio dado de baja no se le puede emitir', async () => {
    await open();
    http.expectOne('/api/members/5').flush(member({ status: 'INACTIVE' }));
    await settle();
    expect(alert()).toContain('dado de baja');
    http.expectNone((request) => request.url.endsWith('/preview'));
    expect(button('Confirmar emisión').disabled).toBe(true);
  });

  it('sin socio ofrece buscarlo, y cancelar vuelve a cargos', async () => {
    await open(null);
    expect(el.querySelector('#issue-member')).toBeTruthy();
    expect(clean(el)).toContain('Elegí un socio, al menos un mes y un concepto.');
    await click(button('Cancelar'));
    expect(TestBed.inject(Router).url).toBe('/cargos');
  });
});
