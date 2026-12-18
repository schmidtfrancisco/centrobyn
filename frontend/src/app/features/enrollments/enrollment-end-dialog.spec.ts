import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { formatDate, todayIso } from '../../shared/format/date';
import { EndingEnrollment, EnrollmentEndDialog } from './enrollment-end-dialog';

const URL = '/api/enrollments/31/end';

describe('EnrollmentEndDialog', () => {
  let fixture: ComponentFixture<EnrollmentEndDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let events: string[];

  async function render(overrides: Partial<EndingEnrollment> = {}): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(EnrollmentEndDialog);
    fixture.componentRef.setInput('member', {
      memberNumber: 1290,
      person: { firstName: 'Malena', lastName: 'Villalba' },
    });
    fixture.componentRef.setInput('enrollment', {
      id: 31,
      enrolledOn: '2026-06-08',
      endedOn: null,
      group: {
        name: 'Pre-competitivo',
        discipline: { name: 'Natación', icon: 'tabler:swimming', colorHex: '#17B7D1' },
      },
      ...overrides,
    });
    events = [];
    fixture.componentInstance.changed.subscribe(() => events.push('changed'));
    fixture.componentInstance.closed.subscribe(() => events.push('closed'));
    el = fixture.nativeElement as HTMLElement;
    await settle();
  }

  afterEach(() => http.verify());

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  const clean = (node: Element | null) => node?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const field = () => el.querySelector<HTMLInputElement>('#baja-fecha')!;
  const buttons = () =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).filter((b) => clean(b) !== '');
  const button = (label: string) => buttons().find((b) => clean(b) === label)!;
  const notice = () => clean(el.querySelector('#baja-fecha-ayuda'));
  const error = () => clean(el.querySelector('#baja-fecha-error'));

  async function type(date: string): Promise<void> {
    field().value = date;
    field().dispatchEvent(new Event('input'));
    await settle();
  }

  async function confirm(label = 'Dar de baja'): Promise<void> {
    button(label).click();
    await settle();
  }

  async function reject(status: number, code: string, details?: object): Promise<void> {
    http
      .expectOne(URL)
      .flush({ status, title: code, code, details }, { status, statusText: 'Error' });
    await settle();
  }

  it('muestra el socio, el grupo y desde cuándo, y propone la fecha de hoy', async () => {
    await render();
    expect(clean(el.querySelector('[data-testid="ending-member"]'))).toBe(
      'Villalba, Malena Socio N° 1290',
    );
    const group = clean(el.querySelector('[data-testid="ending-group"]'));
    expect(group).toContain('Pre-competitivo');
    expect(group).toContain('Natación Inscripto desde 08/06/2026');
    expect(field().value).toBe(formatDate(todayIso()));
    expect(notice()).toBe('');
  });

  it('al confirmar manda la fecha, avisa y se cierra', async () => {
    await render();
    await type('15/06/2026');
    await confirm();
    const request = http.expectOne(URL);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ endedOn: '2026-06-15' });
    expect(button('Dando de baja…').disabled).toBe(true);
    expect(events).toEqual([]);
    request.flush({});
    await settle();
    expect(events).toEqual(['changed', 'closed']);
  });

  it('con una fecha futura aclara hasta cuándo sigue inscripto', async () => {
    await render();
    await type('30/09/2099');
    expect(notice()).toBe(
      'Baja programada: sigue inscripto y cuenta en el cupo hasta el día anterior; el 30/09/2099 ya no figura.',
    );
    await confirm();
    const request = http.expectOne(URL);
    expect(request.request.body).toEqual({ endedOn: '2099-09-30' });
    request.flush({});
  });

  it('acepta el mismo día de la inscripción', async () => {
    await render();
    await type('08/06/2026');
    await confirm();
    http.expectOne(URL).flush({});
  });

  it.each([
    ['07/06/2026', 'La fecha de baja no puede ser anterior al 08/06/2026, cuando se inscribió.'],
    ['', 'Ingresá la fecha de baja.'],
    ['31/02/2026', 'Ingresá una fecha válida (DD/MM/AAAA).'],
  ])('con la fecha «%s» no confirma hasta que se corrija', async (date, message) => {
    await render();
    await type(date);
    await confirm();
    expect(error()).toBe(message);
    expect(field().getAttribute('aria-invalid')).toBe('true');
    expect(button('Dar de baja').disabled).toBe(true);

    await type('09/06/2026');
    expect(error()).toBe('');
    expect(button('Dar de baja').disabled).toBe(false);
  });

  it('si ya tenía una baja programada, propone esa fecha y la cambia', async () => {
    await render({ endedOn: '2099-09-30' });
    expect(el.querySelector('[role="dialog"]')!.getAttribute('aria-label')).toBe(
      'Cambiar la fecha de baja',
    );
    expect(clean(el)).toContain('Baja programada para el 30/09/2099');
    expect(field().value).toBe('30/09/2099');
    await type('31/10/2099');
    await confirm('Cambiar fecha');
    const request = http.expectOne(URL);
    expect(request.request.body).toEqual({ endedOn: '2099-10-31' });
    request.flush({});
  });

  it('si el servidor rechaza la fecha, el error va en el campo', async () => {
    await render();
    await confirm();
    await reject(400, 'END_BEFORE_ENROLLMENT', { enrolledOn: '2026-07-01' });
    expect(error()).toContain('anterior al 01/07/2026');
    expect(events).toEqual([]);
  });

  it.each([
    [
      409,
      'ENROLLMENT_ALREADY_ENDED',
      { endedOn: '2026-07-01' },
      'La inscripción ya está cerrada desde el 01/07/2026.',
    ],
    [404, 'ENROLLMENT_NOT_FOUND', undefined, 'La inscripción ya no existe.'],
  ])('con %i %s solo deja cerrar y actualiza la lista', async (status, code, details, message) => {
    await render();
    await confirm();
    await reject(status, code, details);
    expect(clean(el.querySelector('[role="alert"]'))).toBe(message);
    expect(buttons().map(clean)).toEqual(['Cerrar']);
    expect(events).toEqual(['changed']);
  });

  it('si falla por otra cosa, deja volver a intentar', async () => {
    await render();
    await confirm();
    await reject(500, 'OTHER');
    expect(clean(el)).toContain('No pudimos guardar la baja. Probá de nuevo en unos minutos.');
    await confirm();
    http.expectOne(URL).flush({});
    await settle();
    expect(events).toEqual(['changed', 'closed']);
  });
});
