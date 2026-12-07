import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BillableConcept } from './billable-concepts.service';
import { ConceptStatusDialog } from './concept-status-dialog';
import { activityConcept, membershipConcept, otherConcept } from './testing';

const MATRICULA = activityConcept({
  id: 2,
  name: 'Matrícula',
  fullName: 'Vóley · Sub-14 — Matrícula',
  isDefault: false,
});
const INACTIVE = { ...MATRICULA, isActive: false };

describe('ConceptStatusDialog', () => {
  let fixture: ComponentFixture<ConceptStatusDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: number;

  async function render(concept: BillableConcept): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ConceptStatusDialog);
    fixture.componentRef.setInput('concept', concept);
    saved = 0;
    fixture.componentInstance.saved.subscribe(() => saved++);
    el = fixture.nativeElement as HTMLElement;
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const text = () => el.textContent!.replace(/\s+/g, ' ');
  const buttons = () =>
    Array.from(el.querySelectorAll('button'))
      .map((button) => button.textContent!.trim())
      .filter(Boolean);

  async function confirm(label: string): Promise<void> {
    Array.from(el.querySelectorAll('button'))
      .find((button) => button.textContent!.trim() === label)!
      .click();
    await settle();
  }

  async function reject(url: string, code: string, reason?: string): Promise<void> {
    http
      .expectOne({ method: 'POST', url })
      .flush(
        { status: 409, title: 'x', code, ...(reason ? { details: { reason } } : {}) },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();
  }

  it('desactiva después de confirmar', async () => {
    await render(MATRICULA);
    expect(text()).toContain('Vóley · Sub-14 — Matrícula deja de estar disponible');
    await confirm('Desactivar concepto');
    http.expectOne('/api/billable-concepts/2/deactivate').flush(INACTIVE);
    await settle();
    expect(saved).toBe(1);
  });

  it('el por defecto no se puede desactivar: lo dice sin preguntar', async () => {
    await render(membershipConcept());
    expect(text()).toContain('No se puede desactivar');
    expect(text()).toContain(
      'Cadete es el concepto por defecto de la categoría. Marcá otro como por defecto',
    );
    expect(buttons()).toEqual(['Cerrar']);
  });

  it('el de inscripción lleva a la configuración del club', async () => {
    await render(otherConcept());
    await confirm('Desactivar concepto');
    await reject('/api/billable-concepts/30/deactivate', 'CANNOT_DEACTIVATE', 'ENROLLMENT_CONCEPT');
    expect(text()).toContain('Es el concepto de inscripción del club.');
    expect(el.querySelector('a')!.getAttribute('href')).toBe('/configuracion');
    expect(buttons()).toEqual(['Cerrar']);
    expect(saved).toBe(0);
  });

  it('reactiva después de confirmar', async () => {
    await render(INACTIVE);
    expect(text()).toContain('vuelve a estar disponible para emitir cargos.');
    await confirm('Reactivar concepto');
    http.expectOne('/api/billable-concepts/2/reactivate').flush(MATRICULA);
    await settle();
    expect(saved).toBe(1);
  });

  it.each([
    ['DUPLICATE_VALUE', undefined, 'el agregado «Matrícula» en Vóley · Sub-14.'],
    ['DUPLICATE_CATEGORY_RATE', undefined, 'otra tarifa activa para Cadete en Vóley · Sub-14.'],
    ['GROUP_INACTIVE', 'GROUP', 'El grupo Vóley · Sub-14 está desactivado.'],
    ['GROUP_INACTIVE', 'DISCIPLINE', 'La disciplina Vóley está desactivada.'],
    ['CATEGORY_INACTIVE', undefined, 'La categoría Cadete está desactivada.'],
  ])('si no se puede reactivar (%s %s), explica el motivo', async (code, reason, message) => {
    await render({ ...INACTIVE, category: { id: 2, name: 'Cadete' } });
    await confirm('Reactivar concepto');
    await reject('/api/billable-concepts/2/reactivate', code, reason);
    expect(text()).toContain('No se puede reactivar');
    expect(text()).toContain(message);
    expect(buttons()).toEqual(['Cerrar']);
  });

  it('ante una falla deja volver a intentar', async () => {
    await render(MATRICULA);
    await confirm('Desactivar concepto');
    http
      .expectOne('/api/billable-concepts/2/deactivate')
      .flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(text()).toContain('No pudimos desactivar el concepto.');
    expect(buttons()).toEqual(['Cancelar', 'Desactivar concepto']);
  });
});
