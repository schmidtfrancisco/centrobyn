import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService, UserRole } from '../../core/auth/auth.service';
import { activityConcept, membershipConcept } from '../billable-concepts/testing';
import { BillingPeriod } from '../charges/charge-issue.service';
import { BillingGeneration } from './billing-generation';

const DECEMBER: BillingPeriod = {
  id: 12,
  year: 2026,
  month: 12,
  dueDate: '2026-12-10',
  status: 'OPEN',
  generatedAt: null,
};
const GENERATED: BillingPeriod = {
  ...DECEMBER,
  status: 'GENERATED',
  generatedAt: '2026-12-23T01:15:00Z',
};
const GENERATE = '/api/billing-periods/2026/12/generate';

describe('BillingGeneration', () => {
  let fixture: ComponentFixture<BillingGeneration>;
  let http: HttpTestingController;
  let page: HTMLElement;

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  async function open(period = DECEMBER, role: UserRole = 'STAFF'): Promise<void> {
    vi.setSystemTime(new Date('2027-01-01T01:00:00Z'));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { user: signal({ roles: [role] }) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BillingGeneration);
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/billing-periods?year=2026').flush([period]);
    http.expectOne('/api/billing-periods?year=2027').flush([]);
    await settle();
  }

  function button(text: string): HTMLButtonElement | undefined {
    return Array.from(page.querySelectorAll('button')).find((item) =>
      item.textContent?.includes(text),
    );
  }

  function click(text: string): void {
    button(text)!.click();
    fixture.detectChanges();
  }

  function confirm() {
    click('Generar cargos del período');
    click('Confirmar generación');
    return http.expectOne({ method: 'POST', url: GENERATE });
  }

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it('confirms, displays an in-progress state, and links to the resulting charges', async () => {
    await open();
    click('Generar cargos del período');
    expect(page.querySelector('[role="dialog"]')?.textContent).toContain(
      '¿Generar cargos de diciembre 2026?',
    );
    http.expectNone(GENERATE);
    click('Cancelar');
    expect(page.querySelector('[role="dialog"]')).toBeNull();

    const request = confirm();
    expect(button('Generando cargos…')?.disabled).toBe(true);
    expect(button('Cancelar')?.disabled).toBe(true);
    request.flush({ period: GENERATED, issued: 47, totalAmount: 612500 });
    await settle();

    expect(page.querySelector('[role="status"]')?.textContent).toContain('47 cargos por $612.500');
    const chargesLink = page.querySelector('a[href="/cargos?periodos=12"]');
    expect(chargesLink?.parentElement?.getAttribute('role')).toBe('status');
    expect(chargesLink?.querySelector('svg')).not.toBeNull();
    expect(page.textContent).toContain('22/12/2026 a las 22:15');
    expect(button('Generar cargos del período')).toBeUndefined();
  });

  it('shows all four kinds of missing data and allows another attempt', async () => {
    await open();
    confirm().flush(
      {
        code: 'MISSING_BILLING_DATA',
        details: {
          missingPrice: [{ conceptId: 1, conceptName: 'Cuota societaria - Cadete', affected: 2 }],
          missingAccount: [
            { conceptId: 2, conceptName: 'Vóley - Escuela', affected: 1 },
            { conceptId: 7, conceptName: 'Cuota societaria - Cadete', affected: 2 },
          ],
          minorsWithoutGuardian: [{ memberId: 3, memberNumber: 34, name: 'Pérez, Luz' }],
          pendingReclassification: [
            { memberId: 4, memberNumber: 54, name: 'Gómez, Juan', category: 'Cadete', age: 18 },
          ],
        },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
    http
      .expectOne('/api/billable-concepts')
      .flush([
        activityConcept({ id: 2 }),
        membershipConcept({ id: 7, category: { id: 12, name: 'Cadete' } }),
      ]);
    await settle();
    const alert = page.querySelector('[role="alert"]')!;
    expect(alert.textContent).toContain('No se generó ningún cargo');
    expect(alert.textContent).toContain('2 cargos afectados');
    expect(alert.textContent).toContain('cuenta de ingresos asignada');
    expect(alert.textContent).toContain('responsable primario');
    expect(alert.textContent).toContain('18 años');
    const links = Array.from(alert.querySelectorAll('a'));
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/conceptos?concepto=1',
      '/conceptos?concepto=2',
      '/categorias?editar=12',
      '/socios/4?solapa=acciones',
      '/socios/3',
    ]);
    expect(links.every((link) => link.querySelectorAll('svg').length === 2)).toBe(true);
    expect(links[3].textContent).toContain('Reclasificar');
    expect(button('Generar cargos del período')?.disabled).toBe(false);
  });

  it('keeps the action available after a server failure and handles a concurrent generation', async () => {
    await open();
    confirm().flush(
      { code: 'INTERNAL_ERROR' },
      { status: 500, statusText: 'Internal Server Error' },
    );
    await settle();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain(
      'No quedó ningún cargo emitido',
    );
    confirm().flush(
      { code: 'PERIOD_ALREADY_GENERATED', details: { generatedAt: GENERATED.generatedAt } },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
    expect(page.textContent).toContain('Este período ya se generó');
    expect(button('Generar cargos del período')).toBeUndefined();
  });

  it('shows a generated period and an unopened next year without a generation button', async () => {
    await open(GENERATED);
    expect(page.textContent).toContain('Este período ya se generó');
    expect(button('Generar cargos del período')).toBeUndefined();
    page.querySelectorAll<HTMLInputElement>('input[type=radio]')[1].click();
    fixture.detectChanges();
    expect(page.textContent).toContain('Enero 2027');
    expect(page.textContent).toContain('El año 2027 todavía no tiene períodos creados');
    expect(button('Generar cargos del período')).toBeUndefined();
  });

  it('only offers generation to administrators and staff', async () => {
    await open(DECEMBER, 'ACCOUNTANT');
    expect(button('Generar cargos del período')).toBeUndefined();
    expect(page.textContent).toContain('Solo la secretaría y la administración');
  });
});
