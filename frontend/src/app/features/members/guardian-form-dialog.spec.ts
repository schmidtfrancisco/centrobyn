import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ageOn, formatDate, todayIso } from '../../shared/format/date';
import { GuardianFormDialog } from './guardian-form-dialog';
import { GUARDIAN_SEARCH_DELAY_MS } from './guardian-person-search';
import { father, minorMember, mother, searchResult } from './guardian-testing';
import { Guardian } from './guardians.service';
import { PersonResult } from './members.service';

const URL = '/api/members/5/guardians';

/** Hace `years` años, como lo escribe la secretaría. */
function yearsAgo(years: number): string {
  const [year, month, day] = todayIso().split('-').map(Number);
  return formatDate(
    `${year - years}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`,
  );
}

describe('GuardianFormDialog', () => {
  let fixture: ComponentFixture<GuardianFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: Guardian[];

  async function render(guardian: Guardian | null = null): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(GuardianFormDialog);
    fixture.componentRef.setInput('member', minorMember());
    fixture.componentRef.setInput('guardians', [mother(), father()]);
    fixture.componentRef.setInput('guardian', guardian);
    el = fixture.nativeElement as HTMLElement;
    saved = [];
    fixture.componentInstance.saved.subscribe((g) => saved.push(g));
    await settle();
  }

  afterEach(() => http.verify());

  async function settle(ms = 0): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, ms));
    await fixture.whenStable();
  }

  const clean = (node: Element | null) => node?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const button = (label: string) =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find((b) => clean(b) === label);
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

  async function click(target: HTMLElement): Promise<void> {
    target.click();
    await settle();
  }

  async function search(text: string, results: PersonResult[]): Promise<void> {
    await type('rg-buscar', text);
    await settle(GUARDIAN_SEARCH_DELAY_MS + 20);
    http.expectOne(`/api/people/search?q=${encodeURIComponent(text)}`).flush(results);
    await settle();
  }

  async function fillNewPerson(): Promise<void> {
    await click(button('Crear persona nueva')!);
    await type('rg-nombre', 'Claudia Beatriz');
    await type('rg-apellido', 'Pereyra');
    await type('rg-numdoc', '27.631.045');
    await type('rg-nac', '14/06/1979');
    await type('rg-email', 'claudia@correo.com');
    await type('rg-tel', '351 222');
  }

  describe('vincular', () => {
    beforeEach(() => render());

    it('busca entre todas las personas; las que no pueden ser responsables aparecen atenuadas', async () => {
      const vincular = button('Vincular')!;
      expect(vincular.disabled).toBe(true);
      await search('Sosa', [
        searchResult({ id: 71, firstName: 'Julieta', birthDate: '2016-01-01', isGuardian: false }),
        searchResult({ id: 61, firstName: 'Marcelo Fabián', member: null }),
        searchResult(),
        searchResult({
          id: 72,
          firstName: 'Ricardo Alfredo',
          member: null,
          isGuardian: false,
          isTeacher: true,
          thirdParty: { id: 3, legalName: 'Ricardo Sosa' },
        }),
        searchResult({
          id: 50,
          lastName: 'Sosa Bianchi',
          firstName: 'Rodrigo Emanuel',
          isGuardian: false,
        }),
      ]);

      const rows = Array.from(el.querySelectorAll('li'));
      expect(rows.map(clean)).toEqual([
        'Sosa, Julieta DNI 14.551.209 Socio Menor de edad',
        'Sosa, Marcelo Fabián DNI 14.551.209 Responsable Ya es responsable',
        'Sosa, Norma Beatriz DNI 14.551.209 Socio Responsable Seleccionar',
        'Sosa, Ricardo Alfredo DNI 14.551.209 Profesor Tercero Seleccionar',
        'Sosa Bianchi, Rodrigo Emanuel DNI 14.551.209 Socio Es el socio',
      ]);
      for (const index of [0, 1, 4]) {
        expect(rows[index].getAttribute('aria-disabled')).toBe('true');
        expect(rows[index].querySelector('button')).toBeNull();
      }
      expect(vincular.disabled).toBe(true);
    });

    it('vincula a una persona ya cargada sin crear otra', async () => {
      await search('Norma', [searchResult()]);
      await click(el.querySelector('[aria-label="Seleccionar a Sosa, Norma Beatriz"]')!);
      expect(clean(el)).not.toContain('Le faltan datos');
      await type('rg-relacion', ' Abuela ');

      await click(button('Vincular')!);
      const request = http.expectOne({ method: 'POST', url: URL });
      expect(request.request.body).toEqual({
        personId: 70,
        person: null,
        complete: { birthDate: null, email: null, phone: null },
        relationship: 'Abuela',
        allowDuplicateEmail: false,
      });
      request.flush(father({ id: 13 }));
      await settle();
      expect(saved.map((g) => g.id)).toEqual([13]);
    });

    it('pide solo los datos que le faltan y los manda para completarlos', async () => {
      await search('Norma', [searchResult({ birthDate: null, phone: null })]);
      await click(el.querySelector('[aria-label="Seleccionar a Sosa, Norma Beatriz"]')!);

      expect(clean(el)).toContain('Le faltan datos que un responsable tiene que tener.');
      expect(field('rg-completar-nac')).toBeTruthy();
      expect(field('rg-completar-tel')).toBeTruthy();
      expect(el.querySelector('#rg-completar-email')).toBeNull();
      expect(clean(el)).toContain('Se guarda para todos los lugares donde figura esta persona.');
      expect(button('Vincular')!.disabled).toBe(true);

      await type('rg-completar-nac', '02/02/1955');
      expect(button('Vincular')!.disabled).toBe(true);
      await type('rg-completar-tel', '351 999');
      expect(button('Vincular')!.disabled).toBe(false);

      await click(button('Vincular')!);
      const request = http.expectOne({ method: 'POST', url: URL });
      expect(request.request.body.complete).toEqual({
        birthDate: '1955-02-02',
        email: null,
        phone: '351 999',
      });
      request.flush(father({ id: 13 }));
      await settle();
      expect(saved.length).toBe(1);
    });

    it('rechaza una fecha que lo hace menor de edad, diciendo cuántos años tiene', async () => {
      await search('Ezequiel', [searchResult({ birthDate: null })]);
      await click(el.querySelector('[aria-label="Seleccionar a Sosa, Norma Beatriz"]')!);
      await type('rg-completar-nac', yearsAgo(16));

      expect(clean(el)).toContain(
        'Un responsable tiene que ser mayor de edad. Con esta fecha tiene 16 años.',
      );
      expect(button('Vincular')!.disabled).toBe(true);
    });

    it('crea la persona nueva y la vincula en una sola operación', async () => {
      await fillNewPerson();
      expect(clean(el)).toContain('Persona nueva');
      expect(button('Vincular')!.disabled).toBe(false);

      await click(button('Vincular')!);
      const request = http.expectOne({ method: 'POST', url: URL });
      expect(request.request.body).toEqual({
        personId: null,
        person: {
          firstName: 'Claudia Beatriz',
          lastName: 'Pereyra',
          documentType: 'DNI',
          documentNumber: '27.631.045',
          birthDate: '1979-06-14',
          email: 'claudia@correo.com',
          phone: '351 222',
          address: null,
        },
        complete: null,
        relationship: null,
        allowDuplicateEmail: false,
      });
      request.flush(father({ id: 14 }));
      await settle();
      expect(saved.map((g) => g.id)).toEqual([14]);
    });

    it('al crear, el mail, el teléfono y la fecha de nacimiento son obligatorios', async () => {
      await click(button('Crear persona nueva')!);
      await type('rg-nombre', 'Claudia');
      await type('rg-apellido', 'Pereyra');
      await type('rg-numdoc', '27631045');
      await type('rg-nac', '14/06/1979');
      expect(button('Vincular')!.disabled).toBe(true);
      await blur('rg-email');
      expect(clean(el)).toContain('Ingresá el email.');
    });

    it('documento repetido: ofrece vincular a la persona registrada', async () => {
      await fillNewPerson();
      await click(button('Vincular')!);
      http.expectOne({ method: 'POST', url: URL }).flush(
        {
          status: 409,
          code: 'DUPLICATE_DOCUMENT',
          title: 'Ya existe',
          details: {
            fields: ['person.documentNumber'],
            person: { id: 70, firstName: 'Norma Beatriz', lastName: 'Sosa' },
          },
        },
        { status: 409, statusText: 'Conflict' },
      );
      await settle();

      expect(clean(el)).toContain('Ya existe una persona con DNI 27.631.045: Sosa, Norma Beatriz.');
      expect(button('Vincular')!.disabled).toBe(true);

      await click(button('Vincular a esta persona')!);
      http.expectOne('/api/people/search?q=27631045').flush([searchResult({ phone: null })]);
      await settle();
      expect(clean(el.querySelector('.border-neutral-900'))).toContain('Sosa, Norma Beatriz');
      expect(field('rg-completar-tel')).toBeTruthy();
    });

    it('mail repetido: avisa sin bloquear y «Crear igual» crea la persona igual', async () => {
      await fillNewPerson();
      await click(button('Vincular')!);
      http.expectOne({ method: 'POST', url: URL }).flush(
        {
          status: 409,
          code: 'POSSIBLE_DUPLICATE_EMAIL',
          title: 'Ya hay',
          details: {
            person: {
              id: 70,
              firstName: 'Norma Beatriz',
              lastName: 'Sosa',
              documentType: 'DNI',
              documentNumber: '14551209',
            },
          },
        },
        { status: 409, statusText: 'Conflict' },
      );
      await settle();

      expect(clean(el)).toContain(
        'Ya hay una persona con el email claudia@correo.com: Sosa, Norma Beatriz (DNI 14.551.209). ¿Es la misma persona?',
      );
      await click(button('Crear igual')!);
      const retry = http.expectOne({ method: 'POST', url: URL });
      expect(retry.request.body.allowDuplicateEmail).toBe(true);
      retry.flush(father({ id: 15 }));
      await settle();
      expect(saved.map((g) => g.id)).toEqual([15]);
    });

    it('mail repetido: «Usar esta persona» la elige', async () => {
      await fillNewPerson();
      await click(button('Vincular')!);
      http.expectOne({ method: 'POST', url: URL }).flush(
        {
          status: 409,
          code: 'POSSIBLE_DUPLICATE_EMAIL',
          title: 'Ya hay',
          details: { person: { id: 70, firstName: 'Norma Beatriz', lastName: 'Sosa' } },
        },
        { status: 409, statusText: 'Conflict' },
      );
      await settle();

      await click(button('Usar esta persona')!);
      http.expectOne('/api/people/search?email=claudia@correo.com').flush([searchResult()]);
      await settle();
      expect(clean(el.querySelector('.border-neutral-900'))).toContain('Sosa, Norma Beatriz');
      expect(button('Vincular')!.disabled).toBe(false);
    });

    it('si el servidor dice que ya es responsable, lo muestra y no deja vincular', async () => {
      await search('Norma', [searchResult()]);
      await click(el.querySelector('[aria-label="Seleccionar a Sosa, Norma Beatriz"]')!);
      await click(button('Vincular')!);
      http
        .expectOne({ method: 'POST', url: URL })
        .flush(
          { status: 409, code: 'ALREADY_GUARDIAN', title: 'Ya' },
          { status: 409, statusText: 'Conflict' },
        );
      await settle();
      expect(clean(el)).toContain('Esta persona ya es responsable de este socio.');
      expect(button('Vincular')!.disabled).toBe(true);
    });
  });

  describe('editar', () => {
    it('avisa qué otros roles tiene la persona y a cuántos socios afecta', async () => {
      await render(mother());
      expect(clean(el.querySelector('[role="status"]'))).toBe(
        'Estos datos son de la persona, no solo de su rol de responsable. Si los cambiás, el cambio también se ve en sus otros roles en el club: es socio y responsable de 2 socios (este y Sosa Bianchi, Lucía Belén). La relación es solo con este socio.',
      );
      expect(clean(el)).toContain('Solo con Sosa Bianchi, Rodrigo Emanuel.');
      expect(field('rg-nombre').value).toBe('Gabriela Noemí');
      expect(field('rg-nac').value).toBe('03/03/1980');
      expect(field('rg-relacion').value).toBe('Madre');
    });

    it('sin otros roles ni otros socios, no hay aviso', async () => {
      await render(father());
      expect(el.querySelector('[role="status"]')).toBeNull();
    });

    it('guarda los datos de la persona y la relación', async () => {
      await render(father());
      await type('rg-nombre', 'Marcelo');
      await type('rg-numdoc', '26.334.872');
      await type('rg-relacion', 'Papá');

      await click(button('Guardar cambios')!);
      const request = http.expectOne({ method: 'PUT', url: `${URL}/12` });
      expect(request.request.body).toEqual({
        person: {
          firstName: 'Marcelo',
          lastName: 'Sosa',
          documentType: 'DNI',
          documentNumber: '26.334.872',
          birthDate: '1978-01-01',
          email: 'marcelo.sosa@correo.com.ar',
          phone: '351 415-2280',
          address: null,
        },
        relationship: 'Papá',
      });
      request.flush(father({ relationship: 'Papá' }));
      await settle();
      expect(saved.map((g) => g.relationship)).toEqual(['Papá']);
    });

    it('documento de otra persona: dice quién lo tiene y no deja guardar', async () => {
      await render(father());
      await type('rg-numdoc', '27631044');
      await blur('rg-numdoc');
      http.expectOne('/api/people/search?q=27631044').flush([
        searchResult({
          id: 60,
          firstName: 'Claudia Beatriz',
          lastName: 'Pereyra',
          documentNumber: '27631044',
        }),
      ]);
      await settle();

      expect(clean(el)).toContain(
        'Ya existe una persona con DNI 27.631.044: Pereyra, Claudia Beatriz.',
      );
      expect(button('Vincular a esta persona')).toBeUndefined();
      expect(button('Guardar cambios')!.disabled).toBe(true);
    });

    it('una fecha que lo hace menor de edad no se puede guardar', async () => {
      await render(father());
      const birth = yearsAgo(17);
      await type('rg-nac', birth);
      const [day, month, year] = birth.split('/');
      const age = ageOn(`${year}-${month}-${day}`, todayIso());
      expect(clean(el)).toContain(`Con esta fecha tiene ${age} años.`);
      expect(button('Guardar cambios')!.disabled).toBe(true);
    });
  });
});
