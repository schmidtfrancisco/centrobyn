import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AuthService, CurrentUser, UserRole } from '../../core/auth/auth.service';
import { Disciplines } from './disciplines';
import { Discipline } from './disciplines.service';
import { discipline } from './testing';

const FUTBOL = discipline();
const AJEDREZ = discipline({ id: 2, code: 'AJE', name: 'Ajedrez', suggestedFeeAmount: 0 });
const PATIN = discipline({
  id: 3,
  code: null,
  name: 'Patín artístico',
  description: null,
  suggestedFeeAmount: null,
  incomeAccount: null,
});
const HOCKEY = discipline({ id: 4, code: 'HOC', name: 'Hockey', isActive: false });

describe('Disciplines', () => {
  let fixture: ComponentFixture<Disciplines>;
  let http: HttpTestingController;
  let el: HTMLElement;

  async function render(roles: UserRole[], disciplines: Discipline[]): Promise<void> {
    const user: CurrentUser = { id: 1, email: 'a@b.c', firstName: 'A', lastName: 'B', roles };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { user: signal(user) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Disciplines);
    el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/disciplines').flush(disciplines);
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const rows = () =>
    Array.from(el.querySelectorAll('[role="row"]'))
      .slice(1)
      .map((row) => row.textContent!.replace(/\s+/g, ' '));

  async function click(selector: string): Promise<void> {
    (el.querySelector(selector) as HTMLElement).click();
    await settle();
  }

  const menuItems = () =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')).map((item) =>
      item.textContent!.trim(),
    );

  it('muestra los datos de cada disciplina y distingue gratis de sin sugerencia', async () => {
    await render(['ADMIN'], [AJEDREZ, FUTBOL, PATIN]);

    const [ajedrez, futbol, patin] = rows();
    expect(futbol).toContain('FUT-INF');
    expect(futbol).toContain('Fútbol');
    expect(futbol).toContain('Infantiles, juveniles y veteranos');
    expect(futbol).toContain('4.1.03 Ingresos por fútbol');
    expect(futbol).toContain('$12.000');
    expect(futbol).toContain('Activa');
    expect(ajedrez).toContain('$0');
    expect(patin.match(/Sin sugerencia/g)).toHaveLength(2);
    const icon = el.querySelector<HTMLElement>('[role="row"] app-discipline-icon')!;
    expect(icon.style.color).toBe('rgb(21, 128, 61)');
  });

  it('por defecto muestra solo las activas; con el toggle, también las inactivas', async () => {
    await render(['ADMIN'], [FUTBOL, HOCKEY]);
    expect(rows()).toHaveLength(1);

    await click('[role="switch"]');
    expect(rows()).toHaveLength(2);
    expect(rows()[1]).toContain('Hockey');
    expect(rows()[1]).toContain('Inactiva');
  });

  it('el menú ofrece editar y desactivar o reactivar según el estado', async () => {
    await render(['ADMIN'], [FUTBOL, HOCKEY]);
    await click('[role="switch"]');

    await click('[aria-label="Acciones de Fútbol"]');
    expect(menuItems()).toEqual(['Editar', 'Desactivar']);
    await click('[aria-label="Acciones de Hockey"]');
    expect(menuItems()).toEqual(['Editar', 'Reactivar']);
  });

  it('sin rol de administrador no hay acciones', async () => {
    await render(['STAFF'], [FUTBOL]);
    expect(rows()).toHaveLength(1);
    expect(el.textContent).not.toContain('Nueva disciplina');
    expect(el.querySelector('[aria-haspopup="menu"]')).toBeNull();
  });

  it('al guardar cierra el modal y vuelve a pedir el listado', async () => {
    await render(['ADMIN'], [FUTBOL]);
    await click('[aria-label="Acciones de Fútbol"]');
    await click('[role="menuitem"]');
    http.expectOne('/api/accounts').flush([]);
    await settle();

    const name = el.querySelector('#discipline-name') as HTMLInputElement;
    name.value = 'Fútbol 11';
    name.dispatchEvent(new Event('input'));
    await settle();
    await click('button[type="submit"]');
    const renamed = discipline({ name: 'Fútbol 11' });
    http.expectOne({ method: 'PUT', url: '/api/disciplines/1' }).flush(renamed);
    await settle();
    http.expectOne('/api/disciplines').flush([renamed]);
    await settle();

    expect(el.querySelector('[role="dialog"]')).toBeNull();
    expect(rows()[0]).toContain('Fútbol 11');
  });

  it('avisa si no hay ninguna, o si están todas inactivas', async () => {
    await render(['ADMIN'], [HOCKEY]);
    expect(el.textContent).toContain('No hay disciplinas activas');
  });
});
