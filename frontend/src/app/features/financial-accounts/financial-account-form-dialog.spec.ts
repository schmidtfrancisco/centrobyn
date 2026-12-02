import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Account } from '../accounts/accounts.service';
import { FinancialAccountFormDialog } from './financial-account-form-dialog';
import { FinancialAccount } from './financial-accounts.service';
import { financialAccount } from './testing';

function account(
  id: number,
  parentId: number | null,
  numberCode: string,
  name: string,
  extra: Partial<Account> = {},
): Account {
  return {
    id,
    parentId,
    numberCode,
    code: null,
    name,
    accountType: 'ASSET',
    isPostable: true,
    isActive: true,
    ...extra,
  };
}

const PLAN: Account[] = [
  account(1, null, '1', 'Activo', { isPostable: false }),
  account(3, 1, '1.1.01', 'Caja'),
  account(4, 1, '1.1.02', 'Bancos'),
  account(5, 1, '1.1.03', 'Cuenta vieja', { isActive: false }),
];

describe('FinancialAccountFormDialog', () => {
  let fixture: ComponentFixture<FinancialAccountFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: FinancialAccount[];

  async function render(existing: FinancialAccount | null = null, plan = PLAN): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(FinancialAccountFormDialog);
    if (existing) {
      fixture.componentRef.setInput('financialAccount', existing);
    }
    saved = [];
    fixture.componentInstance.saved.subscribe((a) => saved.push(a));
    fixture.detectChanges();
    http.expectOne('/api/accounts').flush(plan);
    await settle();
    el = fixture.nativeElement as HTMLElement;
  }

  /** Deja que terminen las promesas pendientes (las respuestas de la API) y se dibuje el resultado. */
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const submitButton = () => el.querySelector('button[type="submit"]') as HTMLButtonElement;

  async function type(selector: string, value: string): Promise<void> {
    const input = el.querySelector(selector) as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
  }

  async function chooseType(value: string): Promise<void> {
    const select = el.querySelector('select#fa-type') as HTMLSelectElement;
    select.value = value;
    select.dispatchEvent(new Event('change'));
    await fixture.whenStable();
  }

  async function openPicker(): Promise<HTMLElement[]> {
    (el.querySelector('button[aria-haspopup="listbox"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    return Array.from(el.querySelectorAll('[role="option"]'));
  }

  it('sin nombre, tipo ni cuenta del plan no deja crear y marca los faltantes', async () => {
    await render();
    expect(submitButton().disabled).toBe(true);

    await type('#fa-name', '   ');
    (el.querySelector('select#fa-type') as HTMLSelectElement).dispatchEvent(new Event('blur'));
    await openPicker();
    document.body.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));
    await fixture.whenStable();

    expect(el.textContent).toContain('El nombre es obligatorio.');
    expect(el.textContent).toContain('Elegí un tipo.');
    expect(el.textContent).toContain('Elegí una cuenta del plan.');
    expect(submitButton().disabled).toBe(true);
  });

  it('el desplegable ofrece solo cuentas activas, imputables y de activo', async () => {
    await render();

    const options = await openPicker();
    const enabled = options.filter((o) => o.getAttribute('aria-disabled') !== 'true');
    expect(enabled.map((o) => o.textContent!.replace(/\s+/g, ''))).toEqual([
      '1.1.01Caja',
      '1.1.02Bancos',
    ]);
    expect(
      options.find((o) => o.textContent!.includes('Activo'))!.getAttribute('aria-disabled'),
    ).toBe('true');
  });

  it('crea la cuenta con los datos cargados', async () => {
    await render();
    await type('#fa-name', ' Banco Galicia ');
    await type('#fa-code', ' BCO-02 ');
    await chooseType('BANK');
    (await openPicker()).find((o) => o.textContent!.includes('Bancos'))!.click();
    await fixture.whenStable();

    expect(submitButton().disabled).toBe(false);
    submitButton().click();
    const request = http.expectOne({ method: 'POST', url: '/api/financial-accounts' });
    expect(request.request.body).toEqual({
      name: 'Banco Galicia',
      code: 'BCO-02',
      accountType: 'BANK',
      accountId: 4,
    });
    const created = financialAccount({ id: 9, name: 'Banco Galicia' });
    request.flush(created);
    await fixture.whenStable();

    expect(saved).toEqual([created]);
  });

  it('un código repetido se informa con la cuenta que lo tiene', async () => {
    await render(financialAccount({ code: null }));
    await type('#fa-code', 'BCO-01');

    submitButton().click();
    http.expectOne({ method: 'PUT', url: '/api/financial-accounts/1' }).flush(
      {
        status: 409,
        title: 'Código repetido',
        code: 'DUPLICATE_CODE',
        details: { financialAccount: { id: 2, code: 'BCO-01', name: 'Banco Nación cta. cte.' } },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await fixture.whenStable();

    expect(el.textContent).toContain('Ya existe una cuenta con este código: BCO-01');
    expect(el.textContent).toContain('Banco Nación cta. cte.');
    expect(submitButton().disabled).toBe(true);
    expect(saved).toEqual([]);
  });

  it('una cuenta del plan rechazada al confirmar muestra el motivo', async () => {
    await render(financialAccount());
    await type('#fa-name', 'Caja sede');

    submitButton().click();
    http
      .expectOne('/api/financial-accounts/1')
      .flush(
        {
          status: 409,
          title: 'Cuenta inválida',
          code: 'INVALID_ACCOUNT',
          details: { reason: 'NOT_POSTABLE' },
        },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();
    // El plan cambió desde que se abrió el formulario: se vuelve a pedir.
    http.expectOne('/api/accounts').flush(PLAN);
    await settle();

    expect(el.textContent).toContain('La cuenta del plan elegida no es imputable. Elegí otra.');
    expect(submitButton().disabled).toBe(true);
  });

  it('guardar cambios queda deshabilitado hasta que algo cambie', async () => {
    await render(financialAccount());
    expect(submitButton().textContent).toContain('Guardar cambios');
    expect(submitButton().disabled).toBe(true);

    await type('#fa-name', 'Caja sede');
    expect(submitButton().disabled).toBe(false);
  });

  it('el tipo de una cuenta con movimientos no se puede cambiar', async () => {
    await render(financialAccount({ hasMovements: true, accountType: 'BANK' }));

    expect(el.querySelector('select#fa-type')).toBeNull();
    expect(el.querySelector('#fa-type')!.getAttribute('aria-disabled')).toBe('true');
    expect(el.textContent).toContain('No se puede cambiar: ya tiene movimientos.');
  });

  it('una cuenta del plan que ya no se puede usar se marca al abrir la edición', async () => {
    await render(
      financialAccount({ account: { id: 5, numberCode: '1.1.03', name: 'Cuenta vieja' } }),
    );

    expect(el.textContent).toContain('La cuenta del plan elegida está inactiva. Elegí otra.');
    await type('#fa-name', 'Otro nombre');
    expect(submitButton().disabled).toBe(true);
  });
});
