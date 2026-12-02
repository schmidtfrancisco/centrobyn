import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FinancialAccountDeactivateDialog } from './financial-account-deactivate-dialog';
import { FinancialAccount } from './financial-accounts.service';
import { financialAccount } from './testing';

describe('FinancialAccountDeactivateDialog', () => {
  let fixture: ComponentFixture<FinancialAccountDeactivateDialog>;
  let http: HttpTestingController;
  let deactivated: number;

  async function render(account: FinancialAccount): Promise<HTMLElement> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(FinancialAccountDeactivateDialog);
    fixture.componentRef.setInput('financialAccount', account);
    deactivated = 0;
    fixture.componentInstance.deactivated.subscribe(() => deactivated++);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  const button = (el: HTMLElement, text: string) =>
    Array.from(el.querySelectorAll('button')).find((b) => b.textContent!.trim() === text);

  afterEach(() => http.verify());

  it('con saldo cero pide confirmación y desactiva', async () => {
    const el = await render(
      financialAccount({ code: null, accountType: 'WALLET', name: 'Mercado Pago' }),
    );
    expect(el.textContent).toContain('Sin código · Billetera virtual');

    button(el, 'Desactivar cuenta')!.click();
    http.expectOne({ method: 'POST', url: '/api/financial-accounts/1/deactivate' }).flush(null);
    await fixture.whenStable();

    expect(deactivated).toBe(1);
  });

  it('la cuenta de un cobrador activo no se puede desactivar y dice de quién es', async () => {
    const el = await render(
      financialAccount({ activeCollector: { id: 4, firstName: 'Carlos', lastName: 'Ibáñez' } }),
    );

    expect(el.textContent).toContain('No se puede desactivar');
    expect(el.textContent).toContain('Ibáñez, Carlos');
    expect(button(el, 'Desactivar cuenta')).toBeUndefined();
    expect(button(el, 'Cerrar')).toBeDefined();
  });

  it('si el servidor rechaza por saldo, pasa a bloqueada con el saldo informado', async () => {
    const el = await render(financialAccount());

    button(el, 'Desactivar cuenta')!.click();
    http
      .expectOne('/api/financial-accounts/1/deactivate')
      .flush(
        {
          status: 409,
          title: 'La cuenta tiene saldo',
          code: 'NONZERO_BALANCE',
          details: { balance: 1500.5 },
        },
        { status: 409, statusText: 'Conflict' },
      );
    await fixture.whenStable();

    expect(el.textContent).toContain('Tiene un saldo de $1.500,50');
    expect(deactivated).toBe(0);
    expect(button(el, 'Desactivar cuenta')).toBeUndefined();
  });
});
