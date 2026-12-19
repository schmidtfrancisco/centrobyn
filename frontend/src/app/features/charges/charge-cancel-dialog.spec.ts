import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ChargeCancelDialog } from './charge-cancel-dialog';

const URL = '/api/charges/31/cancel';

describe('ChargeCancelDialog', () => {
  let fixture: ComponentFixture<ChargeCancelDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let events: string[];

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ChargeCancelDialog);
    fixture.componentRef.setInput('member', {
      memberNumber: 1156,
      person: { firstName: 'Marcelo Fabián', lastName: 'Sosa' },
    });
    fixture.componentRef.setInput('charge', {
      id: 31,
      concept: 'Cuota social',
      period: '11/2025',
      amount: 11500,
    });
    events = [];
    fixture.componentInstance.changed.subscribe(() => events.push('changed'));
    fixture.componentInstance.closed.subscribe(() => events.push('closed'));
    el = fixture.nativeElement as HTMLElement;
    await settle();
  });

  afterEach(() => http.verify());

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  const clean = (node: Element | null) => node?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const field = () => el.querySelector<HTMLTextAreaElement>('#anular-motivo')!;
  const button = (label: string) =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find((b) => clean(b) === label)!;
  const error = () => clean(el.querySelector('#anular-motivo-error'));
  const consequence = () => el.querySelector('[data-testid="cancel-consequence"]');

  async function type(reason: string): Promise<void> {
    field().value = reason;
    field().dispatchEvent(new Event('input'));
    await settle();
  }

  async function confirm(): Promise<void> {
    button('Anular cargo').click();
    await settle();
  }

  async function reject(status: number, code: string): Promise<void> {
    http.expectOne(URL).flush({ status, title: code, code }, { status, statusText: 'Error' });
    await settle();
  }

  it('muestra el socio, el período, el concepto y el importe antes de confirmar', () => {
    expect(clean(el.querySelector('[data-testid="cancelling-member"]'))).toBe(
      'Sosa, Marcelo Fabián Socio N° 1156',
    );
    expect(clean(el.querySelector('[data-testid="cancelling-charge"]'))).toBe(
      'Cuota social Período 11/2025$11.500',
    );
    expect(clean(consequence())).toContain('deja de figurar como deuda');
  });

  it('al confirmar manda el motivo, avisa y se cierra', async () => {
    await type('  Cargado dos veces ');
    await confirm();
    const request = http.expectOne(URL);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ reason: 'Cargado dos veces' });
    expect(button('Anulando cargo…').disabled).toBe(true);
    button('Cancelar').click();
    expect(events).toEqual([]);
    request.flush({});
    await settle();
    expect(events).toEqual(['changed', 'closed']);
  });

  it('sin motivo no deja confirmar', async () => {
    expect(button('Anular cargo').disabled).toBe(true);
    expect(error()).toBe('');

    await type('   ');
    expect(error()).toBe('El motivo es obligatorio.');
    expect(field().getAttribute('aria-invalid')).toBe('true');
    expect(button('Anular cargo').disabled).toBe(true);

    await type('Error de carga');
    expect(error()).toBe('');
    expect(button('Anular cargo').disabled).toBe(false);
  });

  it('marca el motivo vacío al salir del campo, pero no al ir a Cancelar', async () => {
    field().dispatchEvent(new FocusEvent('blur', { relatedTarget: button('Cancelar') }));
    await settle();
    expect(error()).toBe('');

    field().dispatchEvent(new FocusEvent('blur'));
    await settle();
    expect(error()).toBe('El motivo es obligatorio.');
  });

  it('cancelar cierra sin anular nada', () => {
    button('Cancelar').click();
    expect(events).toEqual(['closed']);
  });

  it.each([
    [
      409,
      'CHARGE_NOT_PENDING',
      'Este cargo ya no está pendiente: se cobró o se anuló mientras tanto.',
    ],
    [
      409,
      'CHARGE_IN_DEBIT',
      'Este cargo está en el débito automático del mes: no se puede anular.',
    ],
    [404, 'CHARGE_NOT_FOUND', 'Este cargo ya no existe.'],
  ])('con %i %s informa, conserva el motivo y no deja confirmar', async (status, code, message) => {
    await type('Cargado dos veces');
    await confirm();
    await reject(status, code);
    expect(clean(el.querySelector('.bg-danger-bg[role="alert"]'))).toBe(message);
    expect(field().value).toBe('Cargado dos veces');
    expect(field().readOnly).toBe(true);
    expect(button('Anular cargo').disabled).toBe(true);
    expect(consequence()).toBeNull();
    expect(events).toEqual(['changed']);
  });

  it('si falla por otra cosa, deja volver a intentar', async () => {
    await type('Cargado dos veces');
    await confirm();
    await reject(500, 'OTHER');
    expect(clean(el)).toContain('No pudimos anular el cargo. Probá de nuevo en unos minutos.');
    expect(events).toEqual([]);
    await confirm();
    http.expectOne(URL).flush({});
    await settle();
    expect(events).toEqual(['changed', 'closed']);
  });
});
