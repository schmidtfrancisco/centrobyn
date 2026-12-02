import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AuthService, CurrentUser, UserRole } from '../../core/auth/auth.service';
import { FinancialAccounts } from './financial-accounts';
import { FinancialAccount } from './financial-accounts.service';
import { financialAccount } from './testing';

describe('FinancialAccounts', () => {
  let fixture: ComponentFixture<FinancialAccounts>;
  let http: HttpTestingController;

  async function render(roles: UserRole[], accounts: FinancialAccount[]): Promise<HTMLElement> {
    const user: CurrentUser = {
      id: 1,
      email: 'a@b.c',
      firstName: 'Jorge',
      lastName: 'Lell',
      roles,
    };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { user: signal(user) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(FinancialAccounts);
    http.expectOne('/api/financial-accounts').flush(accounts);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  afterEach(() => http.verify());

  const rows = (el: HTMLElement) => Array.from(el.querySelectorAll('[role="row"]')).slice(1);

  it('lista todas las cuentas, activas e inactivas, con sus datos y su saldo', async () => {
    const el = await render(
      ['ACCOUNTANT'],
      [
        financialAccount({ balance: 86300 }),
        financialAccount({
          id: 2,
          name: 'Cheques de terceros',
          code: null,
          accountType: 'CHECKS',
          account: { id: 6, numberCode: '1.1.04', name: 'Valores a depositar' },
          isActive: false,
        }),
      ],
    );

    const [first, second] = rows(el).map((row) => row.textContent!.replace(/\s+/g, ' '));
    expect(first).toContain('Caja central');
    expect(first).toContain('CAJA-01');
    expect(first).toContain('Caja');
    expect(first).toContain('1.1.01');
    expect(first).toContain('$86.300');
    expect(first).toContain('Activa');
    expect(second).toContain('Cheques de terceros');
    expect(second).toContain('—');
    expect(second).toContain('Cartera de cheques');
    expect(second).toContain('Valores a depositar');
    expect(second).toContain('Inactiva');
  });

  it('el contador puede crear, editar y desactivar una cuenta activa; nunca borrarla', async () => {
    const el = await render(['ACCOUNTANT'], [financialAccount()]);
    expect(el.textContent).toContain('Nueva cuenta');

    (el.querySelector('[aria-label="Acciones de Caja central"]') as HTMLButtonElement).click();
    await fixture.whenStable();

    const items = Array.from(el.querySelectorAll('[role="menuitem"]')).map((i) =>
      i.textContent!.trim(),
    );
    expect(items).toEqual(['Editar', 'Desactivar']);
  });

  it('una cuenta inactiva se puede editar o reactivar', async () => {
    const el = await render(['ADMIN'], [financialAccount({ isActive: false })]);

    (el.querySelector('[aria-label="Acciones de Caja central"]') as HTMLButtonElement).click();
    await fixture.whenStable();

    const items = Array.from(el.querySelectorAll('[role="menuitem"]')).map((i) =>
      i.textContent!.trim(),
    );
    expect(items).toEqual(['Editar', 'Reactivar']);
  });

  it('la secretaría ve el listado sin acciones', async () => {
    const el = await render(['STAFF'], [financialAccount()]);

    expect(rows(el)).toHaveLength(1);
    expect(el.textContent).not.toContain('Nueva cuenta');
    expect(el.querySelector('[aria-label="Acciones de Caja central"]')).toBeNull();
  });

  it('desactivar una cuenta con saldo muestra el saldo y solo deja cerrar', async () => {
    const el = await render(['ACCOUNTANT'], [financialAccount({ balance: 124500 })]);

    (el.querySelector('[aria-label="Acciones de Caja central"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    (el.querySelector('[role="menuitem"]:last-child') as HTMLButtonElement).click();
    await fixture.whenStable();

    const dialog = el.querySelector('[role="dialog"]')!;
    expect(dialog.textContent).toContain('Tiene un saldo de $124.500');
    const buttons = Array.from(dialog.querySelectorAll('button')).map((b) => b.textContent!.trim());
    expect(buttons).toContain('Cerrar');
    expect(buttons).not.toContain('Desactivar cuenta');
  });
});
