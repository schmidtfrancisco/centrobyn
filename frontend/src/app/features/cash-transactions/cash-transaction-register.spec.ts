import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { AuthService, UserRole } from '../../core/auth/auth.service';
import { formatDate, todayIso } from '../../shared/format/date';
import { financialAccount } from '../financial-accounts/testing';
import { CashTransactionRegister } from './cash-transaction-register';
import { CashDirection } from './cash-transactions.service';

const URL = '/api/cash-transactions';
const accounts = [
  {
    id: 11,
    parentId: null,
    numberCode: '5.1',
    name: 'Reparaciones',
    accountType: 'EXPENSE',
    isPostable: true,
    isActive: true,
  },
  {
    id: 12,
    parentId: null,
    numberCode: '4.1',
    name: 'Donaciones',
    accountType: 'INCOME',
    isPostable: true,
    isActive: true,
  },
];

describe('CashTransactionRegister', () => {
  let fixture: ComponentFixture<CashTransactionRegister>;
  let http: HttpTestingController;
  let element: HTMLElement;

  async function open(direction: CashDirection, thirdParty?: number, role: UserRole = 'STAFF') {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              data: { direction },
              queryParamMap: convertToParamMap(thirdParty ? { tercero: thirdParty } : {}),
            },
          },
        },
        { provide: AuthService, useValue: { user: signal({ roles: [role] }) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CashTransactionRegister);
    element = fixture.nativeElement;
    fixture.detectChanges();
    if (role === 'STAFF' || role === 'ACCOUNTANT') {
      http.expectOne('/api/accounts').flush(accounts);
      http.expectOne('/api/financial-accounts').flush([
        financialAccount({ id: 21, name: 'Banco', accountType: 'BANK' }),
        financialAccount({ id: 22, name: 'Caja', accountType: 'CASH' }),
        financialAccount({
          id: 23,
          name: 'Banco inactivo',
          accountType: 'BANK',
          isActive: false,
        }),
      ]);
      http.expectOne('/api/payment-methods').flush([
        { id: 31, name: 'Transferencia', financialAccountType: 'BANK', isActive: true },
        { id: 32, name: 'Cheque', financialAccountType: 'CHECKS', isActive: true },
        { id: 33, name: 'Efectivo', financialAccountType: 'CASH', isActive: true },
      ]);
    }
    if (thirdParty) {
      http
        .expectOne('/api/third-parties/' + thirdParty)
        .flush({ id: thirdParty, legalName: 'Profesora de vóley', isActive: true });
    }
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function setValue(id: string, value: string, event = 'input') {
    const control = element.querySelector<HTMLInputElement | HTMLSelectElement>('#' + id)!;
    control.value = value;
    control.dispatchEvent(new Event(event, { bubbles: true }));
    fixture.detectChanges();
  }

  function choose(selector: string, label: string) {
    element.querySelector<HTMLButtonElement>(selector)!.click();
    fixture.detectChanges();
    const options = [...element.querySelectorAll<HTMLElement>('[role=option]')];
    const option = options.find((item) => item.textContent.includes(label));
    expect(option).toBeDefined();
    option!.click();
    fixture.detectChanges();
    return options.map((item) => item.textContent);
  }

  function confirm() {
    return element.querySelector<HTMLButtonElement>('button[type=submit]')!;
  }

  afterEach(() => http.verify());

  it('registra un ingreso con contraparte libre y permite cargar otro', async () => {
    await open('INCOME', undefined, 'ACCOUNTANT');
    expect(element.querySelector('#cash-document-type')).toBeNull();
    expect((element.querySelector('#cash-date') as HTMLInputElement).value).toBe(
      formatDate(todayIso()),
    );
    setValue('cash-description', ' Aporte de vóley ');
    setValue('cash-amount', '0');
    expect(confirm().disabled).toBe(true);
    expect(element.textContent).toContain('El importe tiene que ser mayor a cero.');
    setValue('cash-amount', '9.000,25');
    setValue('cash-method', '31', 'change');
    const plan = choose('app-income-account-select button', 'Donaciones');
    expect(plan.join()).not.toContain('Reparaciones');
    const finance = choose('app-financial-account-select button', 'Banco');
    expect(finance.join()).not.toMatch(/Caja|inactivo/);
    setValue('cash-party-name', 'Aporte vecinal');

    expect(confirm().disabled).toBe(false);
    confirm().click();
    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toEqual({
      direction: 'INCOME',
      date: todayIso(),
      description: 'Aporte de vóley',
      amount: 9000.25,
      resultAccountId: 12,
      financialAccountId: 21,
      paymentMethodId: 31,
      thirdPartyId: null,
      thirdPartyName: 'Aporte vecinal',
      document: null,
    });
    request.flush(
      { ...request.request.body, id: 55, paymentMethod: { id: 31, name: 'Transferencia' } },
      {
        status: 201,
        statusText: 'Created',
      },
    );
    await fixture.whenStable();
    expect(element.querySelector('h2')?.textContent).toContain('Ingreso registrado');
    expect(element.textContent).toContain('$9.000,25');
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent.includes('Registrar otro ingreso'))!
      .click();
    fixture.detectChanges();
    expect((element.querySelector('#cash-description') as HTMLInputElement).value).toBe('');
    expect(confirm().disabled).toBe(true);
  });

  it('precarga la contraparte del pago, bloquea cheques y conserva el formulario si falla el registro', async () => {
    await open('EXPENSE', 57);
    expect((element.querySelector('#cash-third-party') as HTMLInputElement).value).toBe(
      'Profesora de vóley',
    );
    setValue('cash-description', 'Sueldo');
    setValue('cash-amount', '15000');
    choose('app-income-account-select button', 'Reparaciones');
    setValue('cash-method', 'own-check', 'change');
    expect(
      element.querySelector<HTMLButtonElement>('app-financial-account-select button')?.disabled,
    ).toBe(true);
    expect(confirm().disabled).toBe(true);
    setValue('cash-method', '33', 'change');
    expect(element.querySelector('app-financial-account-select button')?.textContent).toContain(
      'Elegí una cuenta',
    );
    choose('app-financial-account-select button', 'Caja');

    setValue('cash-document-type', 'RECIBO', 'change');
    expect(confirm().disabled).toBe(true);
    setValue('cash-document-number', 'N.º 44');
    setValue('cash-document-date', formatDate(todayIso()));
    expect(confirm().disabled).toBe(false);
    confirm().click();
    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toMatchObject({
      direction: 'EXPENSE',
      thirdPartyId: 57,
      thirdPartyName: null,
      document: { type: 'RECIBO', number: 'N.º 44', date: todayIso() },
    });
    request.flush(
      { code: 'ACCOUNTING_PERIOD_CLOSED', title: 'El mes contable está cerrado' },
      {
        status: 409,
        statusText: 'Conflict',
      },
    );
    await fixture.whenStable();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      'El mes contable está cerrado',
    );
    expect((element.querySelector('#cash-description') as HTMLInputElement).value).toBe('Sueldo');
  });

  it('impide registrar movimientos a un portero', async () => {
    await open('EXPENSE', undefined, 'GATEKEEPER');
    expect(element.querySelector('form')).toBeNull();
    expect(element.querySelector('[role=alert]')?.textContent).toContain('No tenés permiso');
  });
});
