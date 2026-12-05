import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService, CurrentUser } from '../../core/auth/auth.service';
import { Users } from './users';
import { User } from './users.service';
import { user, userPerson } from './testing';

describe('Users', () => {
  let fixture: ComponentFixture<Users>;
  let http: HttpTestingController;
  let el: HTMLElement;

  /** María Gauna, la administradora que usa la pantalla. */
  const ME = user({
    id: 1,
    email: 'maria.gauna@centrobyn.org.ar',
    roles: ['ADMIN'],
    lastLoginAt: '2026-12-04T12:12:00Z',
    person: userPerson({
      id: 10,
      firstName: 'María',
      lastName: 'Gauna',
      member: null,
      isCollector: false,
    }),
  });

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  async function render(users: User[]): Promise<void> {
    const current: CurrentUser = {
      id: 1,
      email: ME.email,
      firstName: 'María',
      lastName: 'Gauna',
      roles: ['ADMIN'],
    };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: AuthService,
          useValue: { user: signal(current), loadSession: async () => null },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Users);
    http.expectOne('/api/users').flush(users);
    await settle();
    el = fixture.nativeElement as HTMLElement;
  }

  afterEach(() => http.verify());

  const text = (node: Element) => node.textContent!.replace(/\s+/g, ' ').trim();
  const rows = () => Array.from(el.querySelectorAll('[role="row"]')).slice(1) as HTMLElement[];
  const menuItems = () =>
    Array.from(el.querySelectorAll('[role="menuitem"]')) as HTMLButtonElement[];

  async function openMenu(name: string): Promise<string[]> {
    (el.querySelector(`[aria-label="Acciones de ${name}"]`) as HTMLButtonElement).click();
    await fixture.whenStable();
    return menuItems().map(text);
  }

  it('lista a todos los usuarios con su nombre, correo, roles, estado y último ingreso', async () => {
    await render([
      user({
        id: 3,
        email: 'jorge.almada@correo.com.ar',
        roles: ['STAFF'],
        status: 'INACTIVE',
        lastLoginAt: '2026-08-12T20:40:00Z',
        person: userPerson({ id: 21, firstName: 'Jorge', lastName: 'Almada' }),
      }),
      ME,
      user({ roles: ['STAFF', 'COLLECTOR'] }),
      user({
        id: 4,
        email: 'lucia@correo.com.ar',
        roles: ['STAFF'],
        status: 'PENDING',
        lastLoginAt: null,
        person: userPerson({ id: 22, firstName: 'Lucía', lastName: 'Ferreyra' }),
      }),
    ]);

    const [almada, gauna, ibanez, ferreyra] = rows().map(text);
    expect(almada).toContain('Almada, Jorge');
    expect(almada).toContain('jorge.almada@correo.com.ar');
    expect(almada).toContain('Secretaría');
    expect(almada).toContain('Desactivado');
    expect(almada).toContain('12/08/2026 17:40');
    expect(gauna).toContain('Gauna, María');
    expect(gauna).toContain('Vos');
    expect(gauna).toContain('Administrador');
    expect(gauna).toContain('Activo');
    expect(ibanez).toContain('Secretaría · Cobrador');
    expect(ferreyra).toContain('Sin activar');
    expect(ferreyra).toContain('Nunca');
  });

  it('muestra hasta qué hora está bloqueado un usuario', async () => {
    const lockedUntil = new Date(Date.now() + 15 * 60_000);
    await render([user({ status: 'LOCKED', lockedUntil: lockedUntil.toISOString() })]);

    const time = new Intl.DateTimeFormat('es-AR', {
      timeZone: 'America/Argentina/Buenos_Aires',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    }).format(lockedUntil);
    expect(text(rows()[0])).toContain(`Bloqueado hasta ${time}`);
  });

  it('ofrece las acciones según el estado de cada usuario, y nunca borrar', async () => {
    await render([
      user({
        id: 2,
        status: 'ACTIVE',
        person: userPerson({ firstName: 'Carlos', lastName: 'Ibáñez' }),
      }),
      user({
        id: 3,
        status: 'PENDING',
        person: userPerson({ firstName: 'Lucía', lastName: 'Ferreyra' }),
      }),
      user({
        id: 4,
        status: 'LOCKED',
        person: userPerson({ firstName: 'Jorge', lastName: 'Medina' }),
      }),
      user({
        id: 5,
        status: 'INACTIVE',
        person: userPerson({ firstName: 'Jorge', lastName: 'Almada' }),
      }),
    ]);

    expect(await openMenu('Ibáñez, Carlos')).toEqual([
      'Editar',
      'Enviar enlace para cambiar la contraseña',
      'Desactivar',
    ]);
    expect(await openMenu('Ferreyra, Lucía')).toEqual([
      'Editar',
      'Reenviar invitación',
      'Desactivar',
    ]);
    expect(await openMenu('Medina, Jorge')).toEqual([
      'Editar',
      'Desbloquear',
      'Enviar enlace para cambiar la contraseña',
      'Desactivar',
    ]);
    expect(await openMenu('Almada, Jorge')).toEqual(['Editar', 'Reactivar']);
    expect(text(el)).not.toMatch(/Eliminar|Borrar/);
  });

  it('no deja desactivar el propio usuario, y dice por qué', async () => {
    await render([ME]);

    await openMenu('Gauna, María');
    const deactivate = menuItems().find((item) => text(item) === 'Desactivar')!;
    expect(deactivate.disabled).toBe(true);
    expect(text(el)).toContain('No podés desactivar tu propio usuario');
  });

  it('desactiva con confirmación y vuelve a pedir el listado', async () => {
    await render([user({ id: 4, person: userPerson({ firstName: 'Jorge', lastName: 'Medina' }) })]);

    await openMenu('Medina, Jorge');
    menuItems()
      .find((item) => text(item) === 'Desactivar')!
      .click();
    await fixture.whenStable();
    const dialog = el.querySelector('[role="dialog"]')!;
    expect(dialog.getAttribute('aria-label')).toBe('Desactivar usuario');
    expect(text(dialog)).toContain('no va a poder entrar al sistema');
    expect(text(dialog)).toContain('Los pagos y gastos que registró siguen figurando a su nombre.');

    const confirm = Array.from(dialog.querySelectorAll('button')).find(
      (b) => text(b) === 'Desactivar usuario',
    ) as HTMLButtonElement;
    confirm.click();
    const request = http.expectOne('/api/users/4/deactivate');
    expect(request.request.method).toBe('POST');
    request.flush(user({ id: 4, status: 'INACTIVE' }));
    await settle();
    http.expectOne('/api/users').flush([user({ id: 4, status: 'INACTIVE' })]);
    await settle();

    expect(el.querySelector('[role="dialog"]')).toBeNull();
    expect(text(rows()[0])).toContain('Desactivado');
  });

  it('reenvía la invitación a un usuario sin activar', async () => {
    await render([user({ id: 3, status: 'PENDING', email: 'lucia@correo.com.ar' })]);

    await openMenu('Ibáñez, Carlos');
    menuItems()
      .find((item) => text(item) === 'Reenviar invitación')!
      .click();
    await fixture.whenStable();
    const dialog = el.querySelector('[role="dialog"]')!;
    expect(text(dialog)).toContain('un enlace nuevo para definir su contraseña');
    expect(text(dialog)).toContain('El enlace anterior deja de servir.');

    (
      Array.from(dialog.querySelectorAll('button')).find(
        (b) => text(b) === 'Reenviar invitación',
      ) as HTMLButtonElement
    ).click();
    http.expectOne('/api/users/3/send-link').flush(user({ id: 3, status: 'PENDING' }));
    await settle();
    http.expectOne('/api/users').flush([user({ id: 3, status: 'PENDING' })]);
    await settle();
  });

  it('a quien no es administrador le dice que no tiene acceso', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { user: signal(null) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Users);
    http
      .expectOne('/api/users')
      .flush(
        { status: 403, code: 'FORBIDDEN', title: 'x' },
        { status: 403, statusText: 'Forbidden' },
      );
    await settle();
    el = fixture.nativeElement as HTMLElement;

    expect(text(el)).toContain('No tenés acceso a los usuarios');
    expect(Array.from(el.querySelectorAll('button')).map(text)).not.toContain('Nuevo usuario');
  });
});
