import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { formatDate, todayIso } from '../../shared/format/date';
import { PersonResult } from '../members/members.service';
import { TeacherFormDialog } from './teacher-form-dialog';
import { PERSON_SEARCH_DELAY_MS } from './teacher-person-search';
import { TeacherProfile } from './teachers.service';
import { createdTeacher, personResult } from './testing';

const URL = '/api/teachers';

/** Mañana, como lo escribe la secretaría. */
function tomorrow(): string {
  const [year, month, day] = todayIso().split('-').map(Number);
  const date = new Date(Date.UTC(year, month - 1, day + 1));
  return formatDate(date.toISOString().slice(0, 10));
}

describe('TeacherFormDialog (alta)', () => {
  let fixture: ComponentFixture<TeacherFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: TeacherProfile[];

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TeacherFormDialog);
    el = fixture.nativeElement as HTMLElement;
    saved = [];
    fixture.componentInstance.saved.subscribe((teacher) => saved.push(teacher));
    await settle();
  });

  afterEach(() => http.verify());

  async function settle(ms = 0): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, ms));
    await fixture.whenStable();
  }

  const clean = (node: Element | null) => node?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const button = (label: string) =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find((b) => clean(b) === label);
  const submit = () => button('Crear profesor')!;
  const field = (id: string) => el.querySelector<HTMLInputElement>('#' + id)!;

  async function type(id: string, value: string): Promise<void> {
    const input = field(id);
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await settle();
  }

  async function blur(id: string): Promise<void> {
    field(id).dispatchEvent(new Event('blur'));
    await settle();
  }

  async function search(text: string, results: PersonResult[]): Promise<void> {
    await type('np-buscar', text);
    await settle(PERSON_SEARCH_DELAY_MS + 20);
    http.expectOne(`/api/people/search?q=${encodeURIComponent(text)}`).flush(results);
    await settle();
  }

  async function click(target: HTMLElement): Promise<void> {
    target.click();
    await settle();
  }

  async function fillNewPerson(): Promise<void> {
    await click(button('Crear persona nueva')!);
    await type('tp-nombre', 'Claudia Beatriz');
    await type('tp-apellido', 'Pereyra');
    await type('tp-numdoc', '27.631.044');
    await type('tp-nac', '14/06/1979');
  }

  it('busca personas de cualquier rol; quien ya es profesor no se puede elegir', async () => {
    expect(submit().disabled).toBe(true);
    await search('Gar', [
      personResult({ id: 1, firstName: 'Martín Ezequiel', lastName: 'García', isGuardian: false }),
      personResult(),
      personResult({ id: 3, firstName: 'Pablo Daniel', lastName: 'Gargiulo', isTeacher: true }),
    ]);

    const rows = Array.from(el.querySelectorAll('li'));
    expect(rows.map(clean)).toEqual([
      'García, Martín Ezequiel DNI 29.105.882 Socio Seleccionar',
      'Garay, Silvina Andrea DNI 29.105.882 Socio Responsable Seleccionar',
      'Gargiulo, Pablo Daniel DNI 29.105.882 Ya es profesor',
    ]);
    expect(rows[2].getAttribute('aria-disabled')).toBe('true');
    expect(rows[2].querySelector('button')).toBeNull();
    expect(submit().disabled).toBe(true);
  });

  it('con una persona elegida crea el profesor con sus datos de profesor', async () => {
    await search('Garay', [personResult()]);
    await click(el.querySelector('[aria-label="Seleccionar a Garay, Silvina Andrea"]')!);
    expect(clean(el.querySelector('.border-neutral-900'))).toBe(
      'Garay, Silvina Andrea DNI 29.105.882 Socio Responsable Cambiar',
    );
    await type('tp-ingreso', '03/03/2019');
    const notes = el.querySelector<HTMLTextAreaElement>('#tp-notas')!;
    notes.value = ' Guardavidas. ';
    notes.dispatchEvent(new Event('input'));
    await settle();

    expect(submit().disabled).toBe(false);
    await click(submit());
    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toEqual({
      personId: 30,
      person: null,
      hiredOn: '2019-03-03',
      notes: 'Guardavidas.',
    });
    request.flush(createdTeacher());
    await settle();
    expect(saved.map((t) => t.id)).toEqual([9]);
  });

  it('«Cambiar» vuelve a buscar', async () => {
    await search('Garay', [personResult()]);
    await click(el.querySelector('[aria-label="Seleccionar a Garay, Silvina Andrea"]')!);
    await click(button('Cambiar')!);
    expect(field('np-buscar')).toBeTruthy();
    expect(submit().disabled).toBe(true);
  });

  it('crea la persona nueva y el profesor juntos; sin fecha de nacimiento no deja crear', async () => {
    await click(button('Crear persona nueva')!);
    await type('tp-nombre', 'Claudia Beatriz');
    await type('tp-apellido', 'Pereyra');
    await type('tp-numdoc', '27.631.044');
    expect(submit().disabled).toBe(true);
    await type('tp-nac', '14/06/1979');
    expect(submit().disabled).toBe(false);

    await click(submit());
    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toEqual({
      personId: null,
      person: {
        firstName: 'Claudia Beatriz',
        lastName: 'Pereyra',
        documentType: 'DNI',
        documentNumber: '27.631.044',
        birthDate: '1979-06-14',
        email: null,
        phone: null,
        address: null,
      },
      hiredOn: null,
      notes: null,
    });
    request.flush(createdTeacher());
    await settle();
    expect(saved).toHaveLength(1);
  });

  it('al salir del documento avisa si ya lo tiene otra persona y permite usarla', async () => {
    await fillNewPerson();
    await blur('tp-numdoc');
    http.expectOne('/api/people/search?q=27631044').flush([
      personResult({
        id: 44,
        firstName: 'Claudia Beatriz',
        lastName: 'Pereyra',
        documentNumber: '27631044',
        member: null,
        isGuardian: false,
      }),
    ]);
    await settle();
    expect(clean(el)).toContain(
      'Ya existe una persona con DNI 27.631.044: Pereyra, Claudia Beatriz.',
    );
    expect(field('tp-numdoc').getAttribute('aria-invalid')).toBe('true');
    expect(submit().disabled).toBe(true);

    await click(button('Usar esta persona')!);
    expect(clean(el.querySelector('.border-neutral-900'))).toBe(
      'Pereyra, Claudia Beatriz DNI 27.631.044 Cambiar',
    );
    expect(submit().disabled).toBe(false);
  });

  it('el documento repetido que detecta el servidor también se informa', async () => {
    await fillNewPerson();
    await click(submit());
    http.expectOne({ method: 'POST', url: URL }).flush(
      {
        status: 409,
        title: '',
        code: 'DUPLICATE_DOCUMENT',
        details: {
          fields: ['person.documentNumber'],
          person: { id: 44, firstName: 'Claudia Beatriz', lastName: 'Pereyra' },
        },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
    expect(clean(el)).toContain(
      'Ya existe una persona con DNI 27.631.044: Pereyra, Claudia Beatriz.',
    );
    expect(button('Usar esta persona')).toBeTruthy();
    expect(submit().disabled).toBe(true);

    await type('tp-numdoc', '27631045');
    expect(clean(el)).not.toContain('Ya existe una persona');
    expect(submit().disabled).toBe(false);
  });

  it('una fecha de ingreso futura reemplaza la ayuda y no deja crear', async () => {
    await search('Garay', [personResult()]);
    await click(el.querySelector('[aria-label="Seleccionar a Garay, Silvina Andrea"]')!);
    expect(clean(el)).toContain('Desde cuándo dicta en el club.');
    await type('tp-ingreso', tomorrow());
    expect(clean(el)).toContain('La fecha de ingreso no puede ser posterior a hoy.');
    expect(clean(el)).not.toContain('Desde cuándo dicta en el club.');
    expect(submit().disabled).toBe(true);
  });

  it('si la persona pasó a ser profesor mientras tanto, lo informa', async () => {
    await search('Garay', [personResult()]);
    await click(el.querySelector('[aria-label="Seleccionar a Garay, Silvina Andrea"]')!);
    await click(submit());
    http.expectOne({ method: 'POST', url: URL }).flush(
      {
        status: 409,
        title: '',
        code: 'PERSON_ALREADY_TEACHER',
        details: { teacher: { id: 9, isActive: true } },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
    expect(clean(el.querySelector('[role="alert"]'))).toBe('Esta persona ya es profesor.');
    expect(submit().disabled).toBe(true);
    expect(saved).toHaveLength(0);
  });

  it('si no tiene permiso, lo dice', async () => {
    await search('Garay', [personResult()]);
    await click(el.querySelector('[aria-label="Seleccionar a Garay, Silvina Andrea"]')!);
    await click(submit());
    http
      .expectOne({ method: 'POST', url: URL })
      .flush(
        { status: 403, title: '', code: 'FORBIDDEN' },
        { status: 403, statusText: 'Forbidden' },
      );
    await settle();
    expect(clean(el.querySelector('[role="alert"]'))).toBe(
      'Solo secretaría y administración pueden administrar profesores.',
    );
  });
});
