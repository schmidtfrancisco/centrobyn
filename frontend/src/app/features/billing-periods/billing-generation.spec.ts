import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService, UserRole } from '../../core/auth/auth.service';
import { activityConcept, membershipConcept } from '../billable-concepts/testing';
import { BillingPeriod } from '../charges/charge-issue.service';
import { discipline } from '../disciplines/testing';
import { BillingGeneration } from './billing-generation';
import { BillingPreview } from './billing-generation.service';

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
const PREVIEW = '/api/billing-periods/2026/12/preview';
const NEXT_PREVIEW = '/api/billing-periods/2027/1/preview';
const GENERATE = '/api/billing-periods/2026/12/generate';

function preview(overrides: Partial<BillingPreview> = {}): BillingPreview {
  return {
    period: DECEMBER,
    membership: { count: 33, total: 445500 },
    activity: { count: 14, total: 167000 },
    concepts: [
      {
        conceptId: 20,
        conceptName: 'Cuota societaria - Activo',
        chargeType: 'MEMBERSHIP',
        count: 24,
        unitAmount: 15000,
        total: 360000,
      },
      {
        conceptId: 21,
        conceptName: 'Cuota societaria - Cadete',
        chargeType: 'MEMBERSHIP',
        count: 9,
        unitAmount: 9500,
        total: 85500,
      },
      {
        conceptId: 1,
        conceptName: 'Vóley - Sub-14',
        chargeType: 'ACTIVITY',
        count: 14,
        unitAmount: 11928.57,
        total: 167000,
      },
    ],
    zeroPriceCount: 0,
    alreadyIssuedCount: 0,
    missingPrice: [],
    missingAccount: [],
    minorsWithoutGuardian: [],
    pendingReclassification: [],
    readyToGenerate: true,
    ...overrides,
  };
}

const MISSING: Partial<BillingPreview> = {
  missingPrice: [{ conceptId: 21, conceptName: 'Cuota societaria - Cadete', affected: 2 }],
  missingAccount: [
    { conceptId: 2, conceptName: 'Vóley - Escuela', affected: 1 },
    { conceptId: 7, conceptName: 'Cuota societaria - Vitalicio', affected: 2 },
  ],
  minorsWithoutGuardian: [{ memberId: 3, memberNumber: 34, name: 'Pérez, Luz' }],
  pendingReclassification: [
    { memberId: 4, memberNumber: 54, name: 'Gómez, Juan', category: 'Cadete', age: 18 },
  ],
  readyToGenerate: false,
};

describe('BillingGeneration', () => {
  let fixture: ComponentFixture<BillingGeneration>;
  let http: HttpTestingController;
  let page: HTMLElement;

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  async function open(data: BillingPreview = preview(), role: UserRole = 'STAFF'): Promise<void> {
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
    http
      .expectOne('/api/billable-concepts')
      .flush([
        activityConcept({ id: 1 }),
        activityConcept({ id: 2 }),
        membershipConcept({ id: 7, category: { id: 12, name: 'Vitalicio' } }),
      ]);
    http
      .expectOne('/api/disciplines')
      .flush([discipline({ id: 7, name: 'Vóley', icon: 'tabler:ball-volleyball' })]);
    http.expectOne(PREVIEW).flush(data);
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

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it('proposes the current month and shows the summary and the detail by concept', async () => {
    await open();
    const radios = page.querySelectorAll<HTMLInputElement>('input[type=radio]');
    expect(radios[0].checked).toBe(true);
    expect(page.textContent).toContain('Diciembre 2026');
    expect(page.textContent).toContain('Enero 2027');
    expect(page.textContent).toContain('Los meses anteriores se emiten socio por socio');

    expect(page.textContent).toContain('Este período está en condiciones de generarse.');
    expect(page.textContent).toContain('33 cuotas societarias por $445.500');
    expect(page.textContent).toContain('14 cargos de actividad por $167.000');

    const groups = Array.from(page.querySelectorAll('[role="rowheader"]')).map((cell) =>
      cell.textContent?.trim(),
    );
    expect(groups).toEqual(['Cuota societaria', 'Actividades · Vóley']);
    expect(page.querySelector('app-discipline-icon')).not.toBeNull();
    const rows = Array.from(page.querySelectorAll('[role="rowgroup"] [role="row"].grid')).map(
      (row) => Array.from(row.querySelectorAll('[role="cell"]')).map((cell) => cell.textContent),
    );
    expect(rows[0]).toEqual(['Cuota societaria - Activo', '24', '$15.000', '$360.000']);
    expect(rows[1][0]).toBe('Cuota societaria - Cadete');
    expect(rows[2][0]).toBe('Vóley - Sub-14');
    expect(button('Generar cargos del período')?.disabled).toBe(false);
  });

  it('lists every missing item with a link to fix it and disables generation', async () => {
    await open(preview(MISSING));
    const alert = page.querySelector('[role="alert"]')!;
    expect(alert.textContent).toContain('No se puede generar este período todavía');
    expect(alert.textContent).toContain('no tiene precio vigente — afecta a 2 cargos');
    expect(alert.textContent).toContain('cuenta de ingresos asignada — afecta a 1 cargo');
    expect(alert.textContent).toContain('tiene 18 años');
    expect(alert.textContent).toContain('«Cadete»');
    expect(alert.textContent).toContain('responsable primario');
    const links = Array.from(alert.querySelectorAll('a'));
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/conceptos?concepto=21',
      '/conceptos?concepto=2',
      '/categorias?editar=12',
      '/socios/4?solapa=acciones',
      '/socios/3',
    ]);
    expect(links[3].textContent).toContain('Reclasificar');
    expect(page.textContent).not.toContain('en condiciones de generarse');
    expect(button('Generar cargos del período')?.disabled).toBe(true);
    expect(page.textContent).toContain('Resolvé los faltantes para poder generar.');
  });

  it('reports already issued and zero-price charges apart', async () => {
    await open(preview({ alreadyIssuedCount: 2, zeroPriceCount: 12 }));
    expect(page.textContent).toMatch(/Ya hay\s*2\s*cargos emitidos\s*por adelantado/);
    expect(page.textContent).toMatch(/12\s*cargos quedan\s*sin emitir este mes/);
  });

  it('asks for the preview again before confirming and then generates', async () => {
    await open();
    click('Generar cargos del período');
    http.expectNone(GENERATE);
    expect(page.querySelector('[role="dialog"]')).toBeNull();
    http.expectOne(PREVIEW).flush(preview({ membership: { count: 34, total: 455000 } }));
    await settle();

    const dialog = page.querySelector('[role="dialog"]')!;
    expect(dialog.textContent).toContain('¿Generar cargos de diciembre 2026?');
    expect(dialog.textContent).toContain('Se van a emitir 48 cargos por un total de $622.000.');
    click('Cancelar');
    expect(page.querySelector('[role="dialog"]')).toBeNull();

    click('Generar cargos del período');
    http.expectOne(PREVIEW).flush(preview());
    await settle();
    click('Confirmar generación');
    const request = http.expectOne({ method: 'POST', url: GENERATE });
    expect(button('Generando cargos…')?.disabled).toBe(true);
    request.flush({ period: GENERATED, issued: 47, totalAmount: 612500 });
    await settle();
    http.expectOne(PREVIEW).flush(
      preview({
        period: GENERATED,
        membership: { count: 0, total: 0 },
        activity: { count: 0, total: 0 },
        concepts: [],
        alreadyIssuedCount: 47,
        readyToGenerate: false,
      }),
    );
    await settle();

    expect(page.querySelector('[role="status"]')?.textContent).toContain('47 cargos por $612.500');
    expect(page.querySelector('a[href="/cargos?periodos=12"]')).not.toBeNull();
    expect(page.textContent).toContain('22/12/2026 a las 22:15');
    expect(page.textContent).toContain('No hay cargos pendientes de emitir para este período.');
    expect(button('Generar cargos del período')).toBeUndefined();
  });

  it('does not open the confirmation when the fresh preview has missing data', async () => {
    await open();
    click('Generar cargos del período');
    http.expectOne(PREVIEW).flush(preview(MISSING));
    await settle();
    expect(page.querySelector('[role="dialog"]')).toBeNull();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain(
      'No se puede generar este período todavía',
    );
  });

  it('shows a generated period with what is left and no generation action', async () => {
    await open(preview({ period: GENERATED, readyToGenerate: false }));
    expect(page.textContent).toContain('Este período ya se generó');
    expect(page.textContent).toContain('22/12/2026 a las 22:15');
    expect(page.textContent).toContain('Vóley - Sub-14');
    expect(page.textContent).not.toContain('en condiciones de generarse');
    expect(button('Generar cargos del período')).toBeUndefined();
  });

  it('reports a next month whose year is not open', async () => {
    await open();
    page.querySelectorAll<HTMLInputElement>('input[type=radio]')[1].click();
    fixture.detectChanges();
    http
      .expectOne(NEXT_PREVIEW)
      .flush({ code: 'PERIOD_NOT_FOUND' }, { status: 404, statusText: 'Not Found' });
    await settle();
    expect(page.textContent).toContain('El año 2027 todavía no tiene períodos creados.');
    expect(button('Generar cargos del período')).toBeUndefined();
  });

  it('shows the rejection to users without staff or admin roles', async () => {
    await open(preview(), 'ACCOUNTANT');
    expect(button('Generar cargos del período')).toBeUndefined();
    expect(page.textContent).toContain('Solo la secretaría y la administración');
  });

  it('shows a forbidden preview as an error', async () => {
    vi.setSystemTime(new Date('2027-01-01T01:00:00Z'));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { user: signal({ roles: ['ACCOUNTANT'] }) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BillingGeneration);
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/billable-concepts').flush([]);
    http.expectOne('/api/disciplines').flush([]);
    http.expectOne(PREVIEW).flush({ code: 'FORBIDDEN' }, { status: 403, statusText: 'Forbidden' });
    await settle();
    expect(page.querySelector('[role="alert"]')).not.toBeNull();
    expect(page.textContent).not.toContain('Detalle por concepto');
  });

  it('keeps the action available after a server failure', async () => {
    await open();
    click('Generar cargos del período');
    http.expectOne(PREVIEW).flush(preview());
    await settle();
    click('Confirmar generación');
    http
      .expectOne({ method: 'POST', url: GENERATE })
      .flush({ code: 'INTERNAL_ERROR' }, { status: 500, statusText: 'Internal Server Error' });
    await settle();
    expect(page.querySelector('[role="alert"]')?.textContent).toContain(
      'No quedó ningún cargo emitido',
    );
    expect(button('Generar cargos del período')?.disabled).toBe(false);
  });
});
