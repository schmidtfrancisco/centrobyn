import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PersonResult } from '../members/members.service';
import { PERSON_SEARCH_DELAY_MS, UserFormDialog } from './user-form-dialog';
import { User } from './users.service';
import { person, user, userPerson } from './testing';

describe('UserFormDialog', () => {
  let fixture: ComponentFixture<UserFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: User[];

  async function render(existing: User | null = null, currentUserId = 1): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(UserFormDialog);
    fixture.componentRef.setInput('currentUserId', currentUserId);
    if (existing) {
      fixture.componentRef.setInput('user', existing);
    }
    saved = [];
    fixture.componentInstance.saved.subscribe((u) => saved.push(u));
    fixture.detectChanges();
    await settle();
    el = fixture.nativeElement as HTMLElement;
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const text = (node: Element) => node.textContent!.replace(/\s+/g, ' ').trim();
  const submitButton = () => el.querySelector('button[type="submit"]') as HTMLButtonElement;
  const field = (id: string) => el.querySelector(`#${id}`) as HTMLInputElement;
  const roleBoxes = () => Array.from(el.querySelectorAll('[role="checkbox"]')) as HTMLElement[];
  const roleLabels = () => roleBoxes().map((box) => box.getAttribute('aria-label') ?? text(box));
  const button = (label: string) =>
    Array.from(el.querySelectorAll('button')).find((b) => text(b) === label) as HTMLButtonElement;

  /** Una opción del buscador, por el nombre de la persona. */
  const option = (name: string) =>
    Array.from(el.querySelectorAll('[role="option"]')).find((o) =>
      text(o).startsWith(name),
    ) as HTMLElement;
  /** El texto de una opción, con sus partes separadas. */
  const optionText = (o: Element) =>
    Array.from(o.querySelectorAll('span'))
      .filter((s) => !s.querySelector('span'))
      .map(text)
      .join(' | ');

  async function type(id: string, value: string): Promise<void> {
    const input = field(id);
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  async function toggleRole(label: string): Promise<void> {
    (roleBoxes().find((box) => text(box) === label) as HTMLButtonElement).click();
    await fixture.whenStable();
  }

  async function search(query: string, results: PersonResult[]): Promise<void> {
    await type('nu-persona', query);
    await new Promise((resolve) => setTimeout(resolve, PERSON_SEARCH_DELAY_MS + 20));
    const request = http.expectOne((r) => r.url === '/api/people/search');
    expect(request.request.params.get('q')).toBe(query);
    request.flush(results);
    await settle();
  }

  async function submit(): Promise<void> {
    submitButton().click();
    await fixture.whenStable();
  }

  // ---- Alta --------------------------------------------------------------

  it('ofrece solo administrador, secretaría, portero, contador y cobrador', async () => {
    await render();
    expect(roleLabels()).toEqual([
      'Administrador',
      'Secretaría',
      'Portero',
      'Contador',
      'Cobrador',
    ]);
    expect(text(el)).not.toMatch(/Socio\b|Responsable|Profesor/);
  });

  it('sin persona, correo y al menos un rol no deja crear', async () => {
    await render();
    expect(submitButton().disabled).toBe(true);

    await search('Ferreyra', [person()]);
    option('Ferreyra, Lucía').click();
    await fixture.whenStable();
    // El correo se propone, pero falta el rol.
    expect(submitButton().disabled).toBe(true);

    await toggleRole('Secretaría');
    expect(submitButton().disabled).toBe(false);

    await type('nu-correo', '  ');
    expect(submitButton().disabled).toBe(true);
  });

  it('busca entre todas las personas y no ofrece a quien ya tiene usuario', async () => {
    await render();
    await search('Jorge', [
      person({ id: 1, firstName: 'Jorge', lastName: 'Almada', user: { id: 7, isActive: false } }),
      person({
        id: 2,
        firstName: 'Jorge',
        lastName: 'Medina',
        member: null,
        user: { id: 8, isActive: true },
      }),
      person({ id: 3, firstName: 'Jorge Luis', lastName: 'Paz' }),
    ]);

    const options = Array.from(el.querySelectorAll('[role="option"]'));
    expect(options.map(optionText)).toEqual([
      'Almada, Jorge | DNI 38.402.915 · Socio N° 1291 | Ya tiene usuario, desactivado',
      'Medina, Jorge | DNI 38.402.915 · No es socio | Ya tiene usuario',
      'Paz, Jorge Luis | DNI 38.402.915 · Socio N° 1291 | Seleccionar',
    ]);
    expect(options[0].getAttribute('aria-disabled')).toBe('true');
    expect(options[1].getAttribute('aria-disabled')).toBe('true');
    expect(options[0].tagName).not.toBe('BUTTON');
    expect(button('Crear persona nueva')).toBeTruthy();
  });

  it('propone el correo de contacto de la persona, que se puede cambiar, y crea el usuario', async () => {
    await render();
    await search('Ferreyra', [person()]);
    option('Ferreyra, Lucía').click();
    await fixture.whenStable();

    expect(field('nu-correo').value).toBe('lucia.ferreyra@correo.com.ar');
    expect(text(el)).toContain('Lo tomamos del contacto de la persona. Podés cambiarlo.');

    await type('nu-correo', ' lu.ferreyra@correo.com.ar ');
    expect(text(el)).not.toContain('Lo tomamos del contacto');
    await toggleRole('Cobrador');
    await toggleRole('Secretaría');
    expect(text(el)).toContain(
      'Le vamos a mandar un correo a lu.ferreyra@correo.com.ar con un enlace para que defina su contraseña. El enlace vence en 12 horas.',
    );
    await submit();

    const request = http.expectOne('/api/users');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      personId: 30,
      person: null,
      email: 'lu.ferreyra@correo.com.ar',
      roles: ['STAFF', 'COLLECTOR'],
    });
    request.flush(user({ id: 9 }));
    await settle();
    expect(saved.map((u) => u.id)).toEqual([9]);
  });

  it('advierte si le da el rol de cobrador a quien no tiene alta en Cobradores', async () => {
    await render();
    await search('Ferreyra', [person({ isCollector: false })]);
    option('Ferreyra, Lucía').click();
    await fixture.whenStable();

    await toggleRole('Cobrador');
    expect(text(el)).toContain(
      'Ferreyra, Lucía todavía no tiene alta en Cobradores: no va a ver ninguna cartera hasta que se la des.',
    );

    await toggleRole('Cobrador');
    expect(text(el)).not.toContain('todavía no tiene alta en Cobradores');
  });

  it('no advierte nada si la persona ya es cobradora', async () => {
    await render();
    await search('Ferreyra', [person({ isCollector: true })]);
    option('Ferreyra, Lucía').click();
    await fixture.whenStable();
    await toggleRole('Cobrador');

    expect(text(el)).not.toContain('todavía no tiene alta en Cobradores');
  });

  it('crea la persona y el usuario en una sola operación', async () => {
    await render();
    await search('Benítez', []);
    expect(text(el)).toContain('No encontramos a nadie');
    button('Crear persona nueva').click();
    await fixture.whenStable();

    expect(text(el)).toContain('Persona nueva');
    expect(field('nu-apellido').value).toBe('Benítez');
    await type('nu-nombre', 'Rocío');
    await type('nu-numdoc', '40118552');
    await type('nu-correo', 'rocio.benitez@correo.com.ar');
    await toggleRole('Portero');
    await submit();

    const request = http.expectOne('/api/users');
    expect(request.request.body).toEqual({
      personId: null,
      person: {
        firstName: 'Rocío',
        lastName: 'Benítez',
        documentType: 'DNI',
        documentNumber: '40118552',
      },
      email: 'rocio.benitez@correo.com.ar',
      roles: ['GATEKEEPER'],
    });
    request.flush(user({ id: 10 }));
    await settle();
    expect(saved).toHaveLength(1);
  });

  it('con un correo que ya usa otro usuario, dice quién lo usa y no deja confirmar hasta cambiarlo', async () => {
    await render();
    await search('Ferreyra', [person()]);
    option('Ferreyra, Lucía').click();
    await fixture.whenStable();
    await toggleRole('Secretaría');
    await submit();

    http.expectOne('/api/users').flush(
      {
        status: 409,
        code: 'DUPLICATE_EMAIL',
        title: 'El correo ya lo usa otro usuario',
        details: { user: { id: 4, firstName: 'Julieta', lastName: 'Ríos' } },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();

    expect(text(el)).toContain('Este correo ya lo usa Ríos, Julieta.');
    expect(field('nu-correo').getAttribute('aria-invalid')).toBe('true');
    expect(submitButton().disabled).toBe(true);

    await type('nu-correo', 'lucia.f@correo.com.ar');
    expect(text(el)).not.toContain('Este correo ya lo usa');
    expect(submitButton().disabled).toBe(false);
    expect(saved).toHaveLength(0);
  });

  // ---- Editar ------------------------------------------------------------

  it('sin cambios no deja guardar; los datos personales no se editan acá', async () => {
    await render(user());

    expect(text(el)).toContain('Ibáñez, Carlos');
    expect(text(el)).toContain('DNI 25.873.106 · Socio N° 1173');
    expect(text(el)).toContain('Los datos personales se editan en la persona, no acá.');
    expect(field('nu-correo').value).toBe('carlos.ibanez@correo.com.ar');
    expect(submitButton().disabled).toBe(true);
  });

  it('cambia los roles, avisa que se cierran sus sesiones y guarda', async () => {
    await render(user());
    await toggleRole('Secretaría');

    expect(text(el)).toContain(
      'Al guardar se cierran sus sesiones abiertas. Cuando vuelva a entrar va a tener los roles nuevos.',
    );
    await submit();

    const request = http.expectOne('/api/users/2');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({
      email: 'carlos.ibanez@correo.com.ar',
      roles: ['STAFF', 'COLLECTOR'],
    });
    request.flush(user({ roles: ['STAFF', 'COLLECTOR'] }));
    await settle();
    expect(saved).toHaveLength(1);
  });

  it('sin roles no deja guardar', async () => {
    await render(user());
    await toggleRole('Cobrador');

    expect(submitButton().disabled).toBe(true);
    expect(text(el)).toContain('Elegí al menos uno.');
  });

  it('al cambiar el correo avisa que con el anterior ya no entra y que el enlace pendiente deja de servir', async () => {
    await render(
      user({ status: 'PENDING', roles: ['STAFF'], person: userPerson({ isCollector: false }) }),
    );
    await type('nu-correo', 'luferreyra@correo.com.ar');

    expect(text(el)).toContain(
      'Va a entrar con el correo nuevo; con el anterior ya no va a poder. El enlace que tenía pendiente deja de servir.',
    );
    expect(submitButton().disabled).toBe(false);
  });

  it('en el propio usuario no deja quitar el rol de administrador', async () => {
    await render(user({ id: 1, roles: ['ADMIN'] }), 1);

    const admin = roleBoxes().find((box) => box.getAttribute('aria-label') === 'Administrador')!;
    expect(admin.getAttribute('aria-checked')).toBe('true');
    expect(admin.getAttribute('aria-disabled')).toBe('true');
    expect(text(el)).toContain('No podés quitarte el rol de administrador.');

    admin.click();
    await fixture.whenStable();
    expect(admin.getAttribute('aria-checked')).toBe('true');
    expect(submitButton().disabled).toBe(true);
  });

  it('a otro administrador sí le deja quitar el rol', async () => {
    await render(user({ id: 5, roles: ['ADMIN', 'STAFF'] }), 1);
    await toggleRole('Administrador');

    expect(submitButton().disabled).toBe(false);
  });
});
