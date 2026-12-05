import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AuthService, CurrentUser, UserRole } from '../../core/auth/auth.service';
import { SEARCH_DELAY_MS, ThirdParties } from './third-parties';
import { ThirdPartyListItem, ThirdPartyPage } from './third-parties.service';
import { listItem, thirdParty } from './testing';

describe('ThirdParties', () => {
  let fixture: ComponentFixture<ThirdParties>;
  let http: HttpTestingController;
  let el: HTMLElement;

  function page(items: ThirdPartyListItem[], total = items.length, p = 0, size = 25): ThirdPartyPage {
    return { items, page: p, size, total };
  }

  /** Responde el pedido del listado con esos parámetros. */
  function expectList(params: string, body: ThirdPartyPage): void {
    http.expectOne(`/api/third-parties?${params}`).flush(body);
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  async function render(roles: UserRole[], first: ThirdPartyPage): Promise<void> {
    const user: CurrentUser = { id: 1, email: 'a@b.c', firstName: 'María', lastName: 'Gauna', roles };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { user: signal(user) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ThirdParties);
    expectList('page=0&size=25', first);
    await settle();
    el = fixture.nativeElement as HTMLElement;
  }

  afterEach(() => http.verify());

  const rows = () => Array.from(el.querySelectorAll('[role="row"]')).slice(1) as HTMLElement[];
  const text = (node: Element) => node.textContent!.replace(/\s+/g, ' ').trim();
  const button = (label: string) =>
    Array.from(el.querySelectorAll('button')).find((b) => text(b) === label) as HTMLButtonElement;

  it('lista los terceros, activos e inactivos, con CUIT con guiones y la persona vinculada', async () => {
    await render(
      ['STAFF'],
      page([
        listItem(),
        listItem({
          id: 2,
          legalName: 'Medina Instalaciones',
          taxId: null,
          person: { id: 7, firstName: 'Juan Carlos', lastName: 'Medina' },
          isActive: false,
        }),
      ]),
    );

    const [first, second] = rows().map(text);
    expect(first).toContain('Ferretería Ríos');
    expect(first).toContain('30-71452398-6');
    expect(first).toContain('Activo');
    expect(second).toContain('Medina Instalaciones');
    expect(second).toContain('—');
    expect(second).toContain('Medina, Juan Carlos');
    expect(second).toContain('Inactivo');
    expect(text(el)).toContain('Mostrando 1–2 de 2 terceros');
  });

  it('la secretaría puede crear, editar y desactivar; nunca borrar', async () => {
    await render(['STAFF'], page([listItem()]));
    expect(button('Nuevo tercero')).toBeTruthy();

    (el.querySelector('[aria-label="Acciones de Ferretería Ríos"]') as HTMLButtonElement).click();
    await fixture.whenStable();

    const items = Array.from(el.querySelectorAll('[role="menuitem"]')).map(text);
    expect(items).toEqual(['Editar', 'Desactivar']);
    expect(text(el)).not.toMatch(/Eliminar|Borrar/);
  });

  it('un tercero inactivo se reactiva desde el menú, sin confirmación', async () => {
    await render(['ADMIN'], page([listItem({ isActive: false })]));

    (el.querySelector('[aria-label="Acciones de Ferretería Ríos"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(Array.from(el.querySelectorAll('[role="menuitem"]')).map(text)).toEqual(['Editar', 'Reactivar']);

    (Array.from(el.querySelectorAll('[role="menuitem"]'))[1] as HTMLButtonElement).click();
    const request = http.expectOne('/api/third-parties/1/reactivate');
    expect(request.request.method).toBe('POST');
    request.flush(null);
    await settle();
    expectList('page=0&size=25', page([listItem()]));
    await settle();

    expect(text(rows()[0])).toContain('Activo');
  });

  it('el contador solo ve: sin crear ni menú', async () => {
    await render(['ACCOUNTANT'], page([listItem()]));
    expect(button('Nuevo tercero')).toBeUndefined();
    expect(el.querySelector('[aria-label="Acciones de Ferretería Ríos"]')).toBeNull();
  });

  it('buscar pide solo los que coinciden y vuelve a la primera página', async () => {
    const many = Array.from({ length: 25 }, (_, i) => listItem({ id: i + 1, legalName: `T ${i}` }));
    await render(['STAFF'], page(many, 60));
    button('2').click();
    expectList('page=1&size=25', page(many, 60, 1));
    await settle();

    const input = el.querySelector('input[aria-label="Buscar terceros"]') as HTMLInputElement;
    input.value = '30-7145';
    input.dispatchEvent(new Event('input'));
    await new Promise((resolve) => setTimeout(resolve, SEARCH_DELAY_MS + 20));
    expectList('page=0&size=25&search=30-7145', page([listItem()]));
    await settle();

    expect(rows()).toHaveLength(1);
    expect(text(el)).toContain('Mostrando 1–1 de 1 tercero');
    expect(button('Anterior').disabled).toBe(true);
    expect(button('Siguiente').disabled).toBe(true);
  });

  it('pasa a la página siguiente y a la anterior, y muestra el rango', async () => {
    const many = Array.from({ length: 25 }, (_, i) => listItem({ id: i + 1, legalName: `T ${i}` }));
    await render(['STAFF'], page(many, 30));
    expect(text(el)).toContain('Mostrando 1–25 de 30 terceros');
    expect(button('Anterior').disabled).toBe(true);

    button('Siguiente').click();
    expectList('page=1&size=25', page(many.slice(0, 5), 30, 1));
    await settle();
    expect(text(el)).toContain('Mostrando 26–30 de 30 terceros');
    expect(button('Siguiente').disabled).toBe(true);

    button('Anterior').click();
    expectList('page=0&size=25', page(many, 30));
    await settle();
    expect(text(el)).toContain('Mostrando 1–25 de 30 terceros');
  });

  it('elegir 50 por página vuelve a la primera', async () => {
    const many = Array.from({ length: 25 }, (_, i) => listItem({ id: i + 1, legalName: `T ${i}` }));
    await render(['STAFF'], page(many, 120));
    button('2').click();
    expectList('page=1&size=25', page(many, 120, 1));
    await settle();

    const select = el.querySelector('select#tp-page-size') as HTMLSelectElement;
    select.value = '50';
    select.dispatchEvent(new Event('change'));
    expectList('page=0&size=50', page(many, 120, 0, 50));
    await settle();
    expect(text(el)).toContain('Mostrando 1–50 de 120 terceros');
  });

  it('sin resultados para la búsqueda, lo dice', async () => {
    await render(['STAFF'], page([listItem()]));
    const input = el.querySelector('input[aria-label="Buscar terceros"]') as HTMLInputElement;
    input.value = 'zapiola';
    input.dispatchEvent(new Event('input'));
    await new Promise((resolve) => setTimeout(resolve, SEARCH_DELAY_MS + 20));
    expectList('page=0&size=25&search=zapiola', page([]));
    await settle();

    expect(text(el)).toContain('No encontramos terceros');
  });

  it('clic en la fila abre «Ver tercero» con su contacto', async () => {
    await render(['STAFF'], page([listItem()]));

    rows()[0].click();
    await fixture.whenStable();
    http.expectOne('/api/third-parties/1').flush(thirdParty());
    await settle();

    const dialog = el.querySelector('[role="dialog"]')!;
    expect(dialog.getAttribute('aria-label')).toBe('Ver tercero');
    expect(text(dialog)).toContain('30-71452398-6');
    expect(text(dialog)).toContain('contacto@ferreteriarios.com.ar');
    expect(text(dialog)).toContain('Entregan los martes.');
    expect(dialog.querySelector('a[href="tel:+543514723310"]')).toBeTruthy();
  });

  it('desactivar pide confirmación y vuelve a pedir el listado', async () => {
    await render(['STAFF'], page([listItem()]));
    (el.querySelector('[aria-label="Acciones de Ferretería Ríos"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    (Array.from(el.querySelectorAll('[role="menuitem"]'))[1] as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(el.querySelector('[role="dialog"]')!.getAttribute('aria-label')).toBe('Desactivar tercero');
    button('Desactivar tercero').click();
    http.expectOne('/api/third-parties/1/deactivate').flush(null);
    await settle();
    expectList('page=0&size=25', page([listItem({ isActive: false })]));
    await settle();

    expect(el.querySelector('[role="dialog"]')).toBeNull();
    expect(text(rows()[0])).toContain('Inactivo');
  });
});
