import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { formatDate, todayIso } from '../../shared/format/date';
import { FinancialAccount } from '../financial-accounts/financial-accounts.service';
import { PendingCharge, PendingCharges } from '../members/member-charges.service';
import { MemberListItem, MemberProfile } from '../members/members.service';
import { PaymentRegister } from './payment-register';
import { CheckRequest, Payment, PaymentMethod } from './payments.service';

const TODAY = todayIso();
const YEAR = Number(TODAY.slice(0, 4));

const MEMBER: MemberProfile = {
  id: 5,
  memberNumber: 1042,
  status: 'ACTIVE',
  joinedOn: '2020-03-15',
  leftOn: null,
  isMinor: false,
  person: {
    id: 50,
    firstName: 'Tomás',
    lastName: 'Domínguez',
    documentType: 'DNI',
    documentNumber: '38214660',
    birthDate: `${YEAR - 34}-01-01`,
    email: null,
    phone: null,
    address: null,
  },
  category: { id: 1, name: 'Activo', isActive: true },
  familyGroup: null,
};
const MYSELF = { id: 50, firstName: 'Tomás', lastName: 'Domínguez' };
const GUARDIAN = { id: 60, firstName: 'Gabriela', lastName: 'Bianchi' };

function charge(id: number, month: number, amount: number, inDebit = false): PendingCharge {
  const name = ['', '', '', '', '', '', '', 'Julio', 'Agosto', 'Septiembre'][month];
  return {
    id,
    period: { year: 2026, month },
    description: `Cuota societaria - Activo - ${name} 2026`,
    amount,
    dueDate: `2026-0${month}-10`,
    inDebit,
  };
}

const JULY = charge(1, 7, 8500);
const AUGUST = charge(2, 8, 8500.5);
const SEPTEMBER = charge(3, 9, 8500, true);

function pending(
  items = [JULY, AUGUST, SEPTEMBER],
  suggestedPayer: PendingCharges['suggestedPayer'] = MYSELF,
): PendingCharges {
  return { items, totalDue: 0, billedTo: null, suggestedPayer };
}

const METHODS: PaymentMethod[] = [
  { id: 1, code: 'CASH', name: 'Efectivo', isActive: true, financialAccountType: 'CASH' },
  { id: 2, code: 'TRANSFER', name: 'Transferencia', isActive: true, financialAccountType: 'BANK' },
  { id: 3, code: 'CHECK', name: 'Cheque', isActive: true, financialAccountType: 'CHECKS' },
  { id: 4, code: 'OLD', name: 'Viejo', isActive: false, financialAccountType: 'CASH' },
  { id: 5, code: 'OTHER', name: 'Otro', isActive: true, financialAccountType: null },
];

const ACCOUNTS = [
  { id: 10, name: 'Caja Secretaría', accountType: 'CASH', isActive: true },
  { id: 11, name: 'Banco Nación', accountType: 'BANK', isActive: true },
  { id: 12, name: 'Caja vieja', accountType: 'CASH', isActive: false },
  { id: 13, name: 'Cheques en cartera', accountType: 'CHECKS', isActive: true },
] as FinancialAccount[];

const PAYMENT: Payment = {
  id: 900,
  receiptNumber: 'S-001248',
  paidOn: TODAY,
  totalAmount: 17000.5,
  payer: MYSELF,
  paymentMethod: { id: 1, name: 'Efectivo' },
  financialAccount: { id: 10, name: 'Caja Secretaría' },
  receivedBy: { id: 3, firstName: 'María', lastName: 'Gauna' },
  charges: [
    { id: 1, description: JULY.description, amount: 8500 },
    { id: 2, description: AUGUST.description, amount: 8500.5 },
  ],
  emailedTo: 'tomas@correo.test',
  check: null,
};

/** Hoy más esos días, como `AAAA-MM-DD`. */
function inDays(days: number): string {
  return new Date(Date.parse(TODAY) + days * 86_400_000).toISOString().slice(0, 10);
}

const CHECK: CheckRequest = {
  number: '4417823',
  bank: 'Banco Nación',
  amount: 17000.5,
  issueDate: inDays(-5),
  dueDate: TODAY,
  isElectronic: false,
  issuerName: null,
  issuerTaxId: null,
};

/** El texto visible, con un espacio entre elementos contiguos. */
function clean(node: Element | null | undefined): string {
  if (!node) {
    return '';
  }
  const walker = document.createTreeWalker(node, NodeFilter.SHOW_TEXT);
  const parts: string[] = [];
  while (walker.nextNode()) {
    parts.push(walker.currentNode.textContent ?? '');
  }
  return parts.join(' ').replace(/\s+/g, ' ').trim();
}

describe('PaymentRegister', () => {
  let fixture: ComponentFixture<PaymentRegister>;
  let http: HttpTestingController;
  let el: HTMLElement;

  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  };
  const afterDelay = async () => {
    await new Promise((resolve) => setTimeout(resolve, 300));
    await fixture.whenStable();
  };

  async function open(memberId: string | null): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: { queryParamMap: convertToParamMap(memberId ? { socio: memberId } : {}) },
          },
        },
      ],
    });
    fixture = TestBed.createComponent(PaymentRegister);
    http = TestBed.inject(HttpTestingController);
    el = fixture.nativeElement;
    await settle();
    flushOptions();
    await settle();
  }

  function flushOptions(methods = METHODS, accounts = ACCOUNTS): void {
    http.expectOne('/api/payment-methods').flush(methods);
    http.expectOne('/api/financial-accounts').flush(accounts);
  }

  const pendingRequest = (): TestRequest =>
    http.expectOne((request) => request.url === '/api/members/5/charges/pending');

  async function flushMember(member = MEMBER, body = pending()): Promise<void> {
    http.expectOne('/api/members/5').flush(member);
    await settle();
    pendingRequest().flush(body);
    await settle();
  }

  async function openWithMember(member = MEMBER, body = pending()): Promise<void> {
    await open('5');
    await flushMember(member, body);
  }

  const button = (text: string, root: Element = el) =>
    [...root.querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => clean(b).startsWith(text) || b.getAttribute('aria-label') === text,
    )!;
  const checkbox = (label: string) =>
    el.querySelector<HTMLButtonElement>(`[role="checkbox"][aria-label^="${label}"]`)!;
  const selectAll = () => checkbox('Agregar todos');
  const confirmButton = () => button('Confirmar cobro');
  const addedRows = () => [...el.querySelectorAll('[data-testid="added-charge"]')].map(clean);
  const payerInput = () => el.querySelector<HTMLInputElement>('#payment-payer')!;
  const options = () => [...el.querySelectorAll('[role="option"]')].map(clean);

  async function click(target: HTMLElement): Promise<void> {
    target.click();
    await settle();
  }

  async function openSelect(id: 'method' | 'account'): Promise<void> {
    await click(el.querySelector<HTMLElement>(`button[aria-labelledby="payment-${id}-label"]`)!);
  }

  async function choose(id: 'method' | 'account', label: string): Promise<void> {
    await openSelect(id);
    const option = [...el.querySelectorAll<HTMLElement>('[role="option"]')];
    await click(option.find((o) => clean(o).startsWith(label))!);
  }

  async function typeDate(text: string): Promise<void> {
    const field = el.querySelector<HTMLInputElement>('#payment-date')!;
    field.value = text;
    field.dispatchEvent(new Event('input'));
    await settle();
  }

  async function ready(): Promise<void> {
    await openWithMember();
    await click(selectAll());
    await choose('method', 'Efectivo');
    await choose('account', 'Caja Secretaría');
  }

  async function confirm(): Promise<TestRequest> {
    await click(confirmButton());
    return http.expectOne('/api/payments');
  }

  async function reject(code: string, status = 409, details: object = {}): Promise<void> {
    (await confirm()).flush({ code, status, details }, { status, statusText: 'Error' });
    await settle();
  }

  afterEach(() => http.verify());

  describe('cargos', () => {
    it('sin socio no se puede confirmar', async () => {
      await open(null);

      expect(clean(el)).toContain('Buscá un socio y marcá los cargos a cobrar.');
      expect(payerInput().disabled).toBe(true);
      expect(confirmButton().disabled).toBe(true);
    });

    it('muestra los pendientes, y los que están en el débito del mes no se pueden agregar', async () => {
      await openWithMember();

      expect(clean(el)).toContain('N° 1042 · DNI 38.214.660 · 34 años · 3 cargos pendientes');
      expect(clean(el.querySelector('[role="table"]'))).toContain(
        'Jul 2026 Cuota societaria - Act',
      );
      expect(checkbox('Agregar Cuota societaria - Activo — Sep 2026').disabled).toBe(true);
      expect(clean(el)).toContain('En débito del mes');
    });

    it('agrega y quita, y el total se actualiza solo', async () => {
      await openWithMember();
      await click(checkbox('Agregar Cuota societaria - Activo — Ago'));
      expect(addedRows()).toEqual(['Cuota societaria - Activo — Ago 2026 $8.500,50 Quitar']);
      expect(selectAll().getAttribute('aria-checked')).toBe('mixed');

      await click(selectAll());
      expect(addedRows().length).toBe(2);
      expect(clean(el.querySelector('[data-testid="payment-total"]'))).toBe('$17.000,50');
      expect(selectAll().getAttribute('aria-checked')).toBe('true');

      await click(button('Quitar Cuota societaria - Activo — Jul 2026'));
      expect(clean(confirmButton())).toBe('Confirmar cobro · $8.500,50');

      await click(checkbox('Agregar Cuota societaria - Activo — Ago'));
      expect(addedRows()).toEqual([]);
      expect(confirmButton().disabled).toBe(true);
    });

    it('a un socio dado de baja se le cobra igual', async () => {
      await openWithMember({ ...MEMBER, status: 'INACTIVE', leftOn: '2026-06-30' });

      expect(clean(el)).toContain('Inactivo');
      expect(clean(el)).toContain('Baja 30/06/2026');
      expect(selectAll().disabled).toBe(false);
    });

    it('si el socio no existe lo dice, y si falla la carga deja reintentar', async () => {
      await open('5');
      http
        .expectOne('/api/members/5')
        .flush({ code: 'MEMBER_NOT_FOUND' }, { status: 404, statusText: 'Not Found' });
      await settle();
      expect(clean(el)).toContain('No encontramos ese socio.');

      TestBed.resetTestingModule();
      await open('5');
      http.expectOne('/api/members/5').flush(null, { status: 500, statusText: 'Error' });
      await settle();
      await click(button('Reintentar'));
      await flushMember();
      expect(clean(el)).toContain('3 cargos pendientes');
    });
  });

  describe('búsqueda del socio', () => {
    it('incluye inactivos, dice cuántos cargos deben y elige uno', async () => {
      await open(null);
      const field = el.querySelector<HTMLInputElement>('input[aria-label="Buscar socio"]')!;
      field.value = 'domin';
      field.dispatchEvent(new Event('input'));
      await afterDelay();
      const request = http.expectOne((r) => r.url === '/api/members');
      expect(request.request.params.get('search')).toBe('domin');
      expect(request.request.params.get('status')).toBe('ALL');
      const item = {
        id: 5,
        memberNumber: 455,
        firstName: 'Tomás',
        lastName: 'Domínguez',
        documentType: 'DNI',
        documentNumber: '22871004',
        status: 'INACTIVE',
      } as MemberListItem;
      request.flush({ items: [item], page: 0, size: 25, total: 1 });
      await settle();
      pendingRequest().flush(pending([JULY]));
      await settle();

      const result = el.querySelector('ul[aria-label="Socios encontrados"]')!;
      expect(clean(result)).toContain('Domínguez, Tomás Inactivo');
      expect(clean(result)).toContain('DNI 22.871.004 · 1 cargo pendiente');

      await click(button('Ver cargos pendientes', result));
      await flushMember();
      expect(clean(el.querySelector('#payment-member'))).toBe('Domínguez, Tomás');
      expect(el.querySelector('ul[aria-label="Socios encontrados"]')).toBeNull();
    });
  });

  describe('pagador', () => {
    it('sugiere al socio mayor de edad y lo muestra en la previa', async () => {
      await openWithMember();
      await click(selectAll());

      expect(payerInput().value).toBe('Domínguez, Tomás');
      expect(clean(el)).toContain('Sugerido: es el socio y es mayor de edad.');
      expect(clean(el.querySelector('[data-testid="payment-summary"]'))).toBe(
        `A nombre de: Domínguez, Tomás Fecha: ${formatDate(TODAY)}`,
      );
    });

    const minor: MemberProfile = {
      ...MEMBER,
      isMinor: true,
      person: { ...MEMBER.person, birthDate: `${YEAR - 10}-01-01` },
    };

    it('de un menor sugiere a su responsable primario, o a nadie', async () => {
      await openWithMember(minor, pending(undefined, GUARDIAN));
      expect(payerInput().value).toBe('Bianchi, Gabriela');
      expect(clean(el)).toContain('es el responsable primario del socio, que es menor de edad.');

      TestBed.resetTestingModule();
      await openWithMember(minor, pending(undefined, null));
      expect(payerInput().value).toBe('Sin pagador');
      expect(clean(el)).toContain('El socio es menor y no tiene responsable primario.');
    });

    it('se puede elegir a otra persona registrada o dejarlo vacío', async () => {
      await openWithMember();
      await click(button('Cambiar'));
      const field = payerInput();
      field.value = 'sosa';
      field.dispatchEvent(new Event('input'));
      await afterDelay();
      http
        .expectOne((r) => r.url === '/api/people/search')
        .flush([
          {
            id: 70,
            firstName: 'Norma',
            lastName: 'Sosa',
            documentType: 'DNI',
            documentNumber: '14551209',
            member: { id: 9 },
            isGuardian: true,
          },
        ]);
      await settle();
      expect(options()).toEqual(['Sosa, Norma DNI 14.551.209 · Socio, Responsable', 'Sin pagador']);

      await click(el.querySelector<HTMLElement>('[role="option"]')!);
      expect(payerInput().value).toBe('Sosa, Norma');

      await click(button('Cambiar'));
      await click(el.querySelector<HTMLElement>('[role="option"]')!);
      expect(payerInput().value).toBe('Sin pagador');
    });

    it('si en la fecha del pago todavía era menor, vuelve a pedir la sugerencia', async () => {
      const birthday = `${YEAR - 18}-01-01`;
      await openWithMember({ ...MEMBER, person: { ...MEMBER.person, birthDate: birthday } });

      await typeDate(`31/12/${YEAR - 1}`);
      const request = pendingRequest();
      expect(request.request.params.get('paidOn')).toBe(`${YEAR - 1}-12-31`);
      request.flush(pending(undefined, GUARDIAN));
      await settle();

      expect(payerInput().value).toBe('Bianchi, Gabriela');
    });
  });

  describe('medio y cuenta', () => {
    it('solo ofrece los activos, y las cuentas del tipo que admite el medio', async () => {
      await openWithMember();
      const account = el.querySelector<HTMLButtonElement>(
        'button[aria-labelledby="payment-account-label"]',
      )!;
      expect(account.disabled).toBe(true);
      expect(clean(account)).toBe('Elegí primero el medio de pago');

      await openSelect('method');
      expect(options()).toEqual([
        'Efectivo',
        'Transferencia',
        'Cheque Los datos del cheque se cargan aparte.',
        'Otro',
      ]);
      await openSelect('method');

      await choose('method', 'Efectivo');
      await openSelect('account');
      expect(options()).toEqual(['Caja Secretaría']);
      await openSelect('account');
      expect(clean(el)).toContain('Solo cajas, según el medio elegido.');

      await choose('method', 'Otro');
      await openSelect('account');
      expect(options()).toEqual(['Caja Secretaría', 'Banco Nación']);
    });

    it('al cambiar a un medio de otro tipo se vacía la cuenta', async () => {
      await ready();
      expect(confirmButton().disabled).toBe(false);

      await choose('method', 'Transferencia');

      expect(clean(el)).toContain('Elegí una cuenta');
      expect(confirmButton().disabled).toBe(true);
    });
  });

  describe('cheque', () => {
    const FIELDS = {
      number: 'check-number',
      amount: 'check-amount',
      issueDate: 'check-issue-date',
      dueDate: 'check-due-date',
      issuerName: 'check-issuer',
      issuerTaxId: 'check-tax-id',
    };
    const section = () => el.querySelector('app-payment-check');
    const loaded = () => clean(el.querySelector('[data-testid="loaded-check"]'));
    const addButton = () => button('Agregar cheque');
    const alertText = () => clean(el.querySelector('[role="alert"]'));

    async function type(field: keyof typeof FIELDS, text: string): Promise<void> {
      const target = el.querySelector<HTMLInputElement>(`#${FIELDS[field]}`)!;
      target.value = text;
      target.dispatchEvent(new Event('input'));
      target.dispatchEvent(new FocusEvent('focusout', { bubbles: true }));
      await settle();
    }

    async function chooseBank(name: string): Promise<void> {
      await click(el.querySelector<HTMLElement>('button[aria-labelledby="check-bank-label"]')!);
      const option = [...el.querySelectorAll<HTMLElement>('[role="option"]')];
      await click(option.find((o) => clean(o) === name)!);
    }

    /** Con los cargos por $17.000,50 agregados y la cuenta de cartera elegida. */
    async function portfolio(): Promise<void> {
      await openWithMember();
      await click(selectAll());
      await choose('method', 'Cheque');
      await choose('account', 'Cheques en cartera');
    }

    async function fill(): Promise<void> {
      await type('number', ' 4417823 ');
      await chooseBank('Banco Nación');
      await type('amount', '17000,50');
      await type('issueDate', formatDate(CHECK.issueDate));
      await type('dueDate', formatDate(CHECK.dueDate));
    }

    async function withCheck(): Promise<void> {
      await portfolio();
      await fill();
      await click(addButton());
    }

    it('se pide solo con la cuenta de cartera, y sin él no se puede confirmar', async () => {
      await openWithMember();
      await click(selectAll());
      await choose('method', 'Cheque');
      expect(section()).toBeNull();
      await choose('account', 'Cheques en cartera');
      expect(section()).not.toBeNull();
      expect(addButton().disabled).toBe(true);
      expect(confirmButton().disabled).toBe(true);

      await choose('method', 'Efectivo');
      await choose('account', 'Caja Secretaría');
      expect(section()).toBeNull();
      expect(confirmButton().disabled).toBe(false);
    });

    it('se agrega, se manda con el cobro y sale en el recibo', async () => {
      await portfolio();
      await fill();
      await type('issuerName', ' Domínguez, Tomás ');
      await type('issuerTaxId', '20382146604');
      expect(el.querySelector<HTMLInputElement>('#check-tax-id')!.value).toBe('20-38214660-4');
      await click(section()!.querySelector<HTMLElement>('[role="checkbox"]')!);
      await click(addButton());

      expect(loaded()).toContain('N° 4417823 · Banco Nación');
      expect(loaded()).toContain(`$17.000,50 · Pago ${formatDate(TODAY)}`);
      expect(clean(section())).toContain('Un cobro con dos cheques son dos cobros.');
      expect(addButton()).toBeUndefined();

      const request = await confirm();
      const check = {
        ...CHECK,
        isElectronic: true,
        issuerName: 'Domínguez, Tomás',
        issuerTaxId: '20382146604',
      };
      expect(request.request.body.check).toEqual(check);
      expect(request.request.body.financialAccountId).toBe(13);
      request.flush({ ...PAYMENT, check: { ...check, id: 70, status: 'IN_PORTFOLIO' } });
      await settle();

      const expected = 'N° de cheque y banco Importe N° 4417823 · Banco Nación $17.000,50';
      expect(clean(el.querySelector('article'))).toContain(expected);
      expect(clean(el.querySelector('[data-testid="printed-receipt"]'))).toContain(expected);
    });

    it('no se agrega si falta un dato obligatorio, y dice cuál', async () => {
      await portfolio();
      await fill();
      expect(addButton().disabled).toBe(false);

      await type('number', ' ');
      expect(clean(el.querySelector('#check-number-error'))).toBe('Ingresá el número del cheque.');
      expect(addButton().disabled).toBe(true);
      await type('number', '1');
      await type('amount', '');
      expect(clean(el.querySelector('#check-amount-error'))).toBe('Ingresá el importe.');
      expect(addButton().disabled).toBe(true);
      await type('amount', '1');
      await type('issueDate', '');
      expect(clean(el.querySelector('#check-issue-date-error'))).toContain('Ingresá la fecha');
      expect(addButton().disabled).toBe(true);
    });

    it('marca el banco que falta al salir del campo', async () => {
      await portfolio();
      expect(el.querySelector('#check-bank-error')).toBeNull();
      el.querySelector('button[aria-labelledby="check-bank-label"]')!.dispatchEvent(
        new FocusEvent('focusout', { bubbles: true }),
      );
      await settle();

      expect(clean(el.querySelector('#check-bank-error'))).toBe('Elegí el banco.');
    });

    it('rechaza importes no positivos y un CUIT que no tiene 11 dígitos', async () => {
      await portfolio();
      await fill();
      for (const amount of ['0', '-100']) {
        await type('amount', amount);
        expect(clean(el.querySelector('#check-amount-error'))).toBe(
          'El importe tiene que ser mayor a cero.',
        );
        expect(addButton().disabled).toBe(true);
      }
      await type('amount', '100');
      await type('issuerTaxId', '20-3821466-4');
      expect(clean(el.querySelector('#check-tax-id-error'))).toBe(
        'El CUIT tiene que tener 11 dígitos.',
      );
      expect(addButton().disabled).toBe(true);
    });

    it('rechaza una fecha de pago anterior a la de emisión', async () => {
      await portfolio();
      await fill();
      await type('dueDate', formatDate(inDays(-6)));

      expect(clean(el.querySelector('#check-due-date-error'))).toBe(
        `La fecha de pago no puede ser anterior a la de emisión (${formatDate(CHECK.issueDate)}).`,
      );
      expect(addButton().disabled).toBe(true);
    });

    it('a 30 días de la fecha de pago todavía sirve; a 31 está vencido', async () => {
      await portfolio();
      await fill();
      await type('issueDate', formatDate(inDays(-60)));
      await type('dueDate', formatDate(inDays(-30)));
      expect(addButton().disabled).toBe(false);

      await type('dueDate', formatDate(inDays(-31)));
      expect(clean(el.querySelector('#check-due-date-error'))).toContain('El cheque está vencido');
      expect(addButton().disabled).toBe(true);
    });

    it('uno muy diferido se advierte y se puede agregar igual', async () => {
      await portfolio();
      await fill();
      await type('dueDate', formatDate(inDays(30)));
      expect(clean(section())).not.toContain('muy diferido');

      await type('dueDate', formatDate(inDays(31)));
      expect(clean(section())).toContain('Se cobra dentro de 31 días, a más de 30.');
      expect(clean(section())).toContain('Es un cheque muy diferido');
      expect(loaded()).toBe('');

      await click(button('Agregar igual'));
      expect(loaded()).toContain('N° 4417823');
      expect(confirmButton().disabled).toBe(false);
    });

    it('se puede reemplazar, cancelar el reemplazo y quitar', async () => {
      await withCheck();
      await click(button('Reemplazar el cheque'));
      expect(confirmButton().disabled).toBe(true);
      await type('number', '999');
      await click(button('Cancelar'));
      expect(loaded()).toContain('N° 4417823');

      await click(button('Reemplazar el cheque'));
      await type('number', '555');
      await click(addButton());
      expect(loaded()).toContain('N° 555 · Banco Nación');
      expect((await confirm()).request.body.check).toEqual({ ...CHECK, number: '555' });
    });

    it('al quitarlo hay que cargar otro', async () => {
      await withCheck();
      await click(button('Quitar el cheque'));

      expect(addButton().disabled).toBe(true);
      expect(confirmButton().disabled).toBe(true);
    });

    it('al cambiar de medio se quita, se avisa y hay que volver a elegir la cuenta', async () => {
      await withCheck();
      await choose('method', 'Efectivo');

      const notice =
        'Se quitó el cheque N° 4417823 porque cambiaste el medio de pago. Elegí la cuenta de nuevo.';
      expect(clean(el)).toContain(notice);
      expect(section()).toBeNull();
      expect(clean(el)).toContain('Elegí una cuenta');
      expect(confirmButton().disabled).toBe(true);

      await choose('account', 'Caja Secretaría');
      expect(clean(el)).not.toContain(notice);
      expect((await confirm()).request.body.check).toBeNull();
    });

    it('si el importe no cierra dice la diferencia, y se destraba al cambiar los cargos', async () => {
      await withCheck();
      await reject('CHECK_AMOUNT_MISMATCH', 400, { totalAmount: 18000.5, difference: 1000 });
      pendingRequest().flush(pending());
      await settle();

      expect(alertText()).toBe(
        'No se registró nada. El cheque es de $17.000,50 y el total del cobro es $18.000,50: ' +
          'faltan $1.000. Reemplazá el cheque o ajustá los cargos.',
      );
      expect(loaded()).toContain('No cierra');
      expect(confirmButton().disabled).toBe(true);

      await click(button('Quitar Cuota societaria - Activo — Jul 2026'));
      expect(el.querySelector('[role="alert"]')).toBeNull();
      expect(confirmButton().disabled).toBe(false);
    });

    it('si ya está registrado hay que reemplazarlo', async () => {
      await withCheck();
      await reject('DUPLICATE_CHECK');

      expect(alertText()).toBe(
        'No se registró nada. El cheque N° 4417823 del Banco Nación ya está registrado. ' +
          'Reemplazalo por otro.',
      );
      expect(loaded()).toContain('Ya registrado');
      await click(button('Quitar Cuota societaria - Activo — Jul 2026'));
      expect(confirmButton().disabled).toBe(true);

      await click(button('Reemplazar el cheque'));
      await type('number', '555');
      await click(addButton());
      expect(el.querySelector('[role="alert"]')).toBeNull();
      expect(confirmButton().disabled).toBe(false);
    });
  });

  it('no deja confirmar con una fecha futura, vacía o inválida', async () => {
    await ready();
    await typeDate(`31/12/${YEAR + 1}`);
    expect(clean(el)).toContain(`La fecha no puede ser posterior a hoy (${formatDate(TODAY)}).`);
    expect(confirmButton().disabled).toBe(true);

    await typeDate('31/02/2026');
    expect(clean(el)).toContain('Ingresá una fecha válida');
    await typeDate('');
    expect(clean(el)).toContain('Ingresá la fecha del pago.');
    expect(confirmButton().disabled).toBe(true);
  });

  it('al confirmar manda el cobro, bloquea la pantalla y muestra el recibo', async () => {
    await ready();
    const request = await confirm();

    expect(request.request.body).toEqual({
      memberId: 5,
      chargeIds: [1, 2],
      payerPersonId: 50,
      paymentMethodId: 1,
      financialAccountId: 10,
      paidOn: TODAY,
      check: null,
    });
    expect(button('Registrando cobro…').disabled).toBe(true);
    expect(el.querySelector('[inert]')).not.toBeNull();

    request.flush(PAYMENT, { status: 201, statusText: 'Created' });
    await settle();

    const paper = clean(el.querySelector('article'));
    expect(paper).toContain('Recibo N° S-001248');
    expect(paper).toContain('A nombre de: Domínguez, Tomás');
    expect(paper).toContain('Domínguez, Tomás · N° 1042');
    expect(paper).toContain('Cuota societaria - Activo Jul 2026 $8.500');
    expect(paper).toContain('Total: $17.000,50 Son pesos diecisiete mil con 50/100.');
    expect(paper).toContain('Medio de pago: Efectivo');
    expect(paper).not.toContain('N° de cheque');
    expect(paper).toContain('Cobrado por: Gauna, María');
    expect(clean(el)).toContain('Recibo enviado por correo a tomas@correo.test');
    const printed = clean(el.querySelector('[data-testid="printed-receipt"]'));
    expect(printed).toContain('Original');
    expect(printed).toContain('Duplicado');

    const print = vi.spyOn(window, 'print').mockImplementation(() => undefined);
    await click(button('Imprimir'));
    expect(print).toHaveBeenCalledOnce();
    print.mockRestore();

    await click(button('Registrar otro cobro'));
    flushOptions();
    await settle();
    expect(el.querySelector('article')).toBeNull();
    expect(addedRows()).toEqual([]);
    expect(payerInput().disabled).toBe(true);
  });

  it('sin correo ni pagador, el recibo lo dice', async () => {
    await ready();
    (await confirm()).flush({ ...PAYMENT, payer: null, emailedTo: null });
    await settle();

    expect(clean(el)).toContain('Sin correo registrado: no se pudo enviar el recibo.');
    expect(clean(el.querySelector('article'))).not.toContain('A nombre de');
  });

  describe('rechazos', () => {
    it('un cargo que ya no está pendiente: dice cuál y hay que quitarlo para seguir', async () => {
      await ready();
      await reject('CHARGE_NOT_PENDING', 409, { chargeIds: [2] });
      pendingRequest().flush(pending([JULY, SEPTEMBER]));
      await settle();

      expect(clean(el.querySelector('[role="alert"]'))).toBe(
        'No se registró nada. Cuota societaria - Activo de Ago 2026 ya no está pendiente: ' +
          'lo cobró otra persona mientras tanto o se anuló. Quitalo para seguir con el resto.',
      );
      expect(addedRows()[1]).toContain('Ya no está pendiente');
      expect(confirmButton().disabled).toBe(true);

      await click(button('Quitar Cuota societaria - Activo — Ago 2026'));
      expect(el.querySelector('[role="alert"]')).toBeNull();
      expect((await confirm()).request.body.chargeIds).toEqual([1]);
    });

    it('un cargo que entró en el débito del mes', async () => {
      await ready();
      await reject('CHARGE_IN_DEBIT', 409, { chargeIds: [1] });
      pendingRequest().flush(pending([{ ...JULY, inDebit: true }, AUGUST]));
      await settle();

      expect(clean(el.querySelector('[role="alert"]'))).toContain(
        'Cuota societaria - Activo de Jul 2026 está en el débito del mes',
      );
      expect(confirmButton().disabled).toBe(true);
    });

    it('un mes contable cerrado se muestra en la fecha', async () => {
      await ready();
      await reject('ACCOUNTING_PERIOD_CLOSED', 409, { year: 2026, month: 8 });

      expect(clean(el.querySelector('#payment-date-error'))).toBe(
        'Agosto 2026 ya está cerrado en contabilidad. Usá una fecha de un mes abierto.',
      );
      expect(confirmButton().disabled).toBe(true);
      await typeDate(`01/01/${YEAR}`);
      expect(confirmButton().disabled).toBe(false);
    });

    it('un medio o una cuenta desactivados se muestran en su campo', async () => {
      await ready();
      await reject('FINANCIAL_ACCOUNT_INACTIVE');
      flushOptions(
        METHODS,
        ACCOUNTS.map((a) => (a.id === 10 ? { ...a, isActive: false } : a)),
      );
      await settle();

      expect(clean(el.querySelector('#payment-account-help'))).toBe(
        'Esta cuenta se desactivó mientras cargabas el cobro. Elegí otra.',
      );
      expect(clean(el)).toContain('Caja Secretaría');
      expect(confirmButton().disabled).toBe(true);
    });

    it('sin permiso lo dice', async () => {
      await ready();
      await reject('FORBIDDEN', 403);

      expect(clean(el)).toContain('No tenés permiso para registrar cobros.');
    });

    it('si falla la conexión no pierde lo cargado y pide revisar antes de reintentar', async () => {
      await ready();
      (await confirm()).error(new ProgressEvent('error'));
      await settle();
      pendingRequest().flush(pending());
      await settle();

      expect(clean(el.querySelector('[role="alert"]'))).toContain('No pudimos confirmar el cobro.');
      expect(addedRows().length).toBe(2);
      expect(confirmButton().disabled).toBe(false);
    });
  });
});
