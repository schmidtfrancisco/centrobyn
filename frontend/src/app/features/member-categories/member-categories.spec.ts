import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService, CurrentUser, UserRole } from '../../core/auth/auth.service';
import { MemberCategories } from './member-categories';
import { MemberCategory } from './member-categories.service';
import { memberCategory } from './testing';

describe('MemberCategories', () => {
  let fixture: ComponentFixture<MemberCategories>;
  let http: HttpTestingController;

  async function render(roles: UserRole[], categories: MemberCategory[]): Promise<HTMLElement> {
    const user: CurrentUser = {
      id: 1,
      email: 'a@b.c',
      firstName: 'Carlos',
      lastName: 'Ibáñez',
      roles,
    };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { user: signal(user) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MemberCategories);
    http.expectOne('/api/member-categories').flush(categories);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  afterEach(() => http.verify());

  const rows = (el: HTMLElement) =>
    Array.from(el.querySelectorAll('[role="row"]'))
      .slice(1)
      .map((row) => row.textContent!.replace(/\s+/g, ' '));

  async function openMenu(el: HTMLElement, name: string): Promise<string[]> {
    (el.querySelector(`[aria-label="Acciones de ${name}"]`) as HTMLButtonElement).click();
    await fixture.whenStable();
    return Array.from(el.querySelectorAll('[role="menuitem"]')).map((i) => i.textContent!.trim());
  }

  it('lista todas las categorías, activas e inactivas, con precio, rango y socios', async () => {
    const el = await render(
      ['ADMIN'],
      [
        memberCategory(),
        memberCategory({
          id: 2,
          code: 'VIT',
          name: 'Vitalicio',
          minAge: 65,
          maxAge: null,
          currentPrice: null,
          membersCount: 74,
        }),
        memberCategory({
          id: 3,
          code: null,
          name: 'Adherente',
          minAge: null,
          maxAge: null,
          currentPrice: 9000,
          membersCount: 0,
          isActive: false,
        }),
      ],
    );

    const [cadete, vitalicio, adherente] = rows(el);
    expect(cadete).toContain('CAD');
    expect(cadete).toContain('Cadete');
    expect(cadete).toContain('13 a 17 años');
    expect(cadete).toContain('$8.500');
    expect(cadete).toContain('Ver conceptos y precios');
    expect(cadete).toContain('96');
    expect(cadete).toContain('Activa');
    expect(vitalicio).toContain('65 años en adelante');
    expect(vitalicio).toContain('Sin precio cargado');
    expect(adherente).toContain('Sin límite');
    expect(adherente).toContain('Inactiva');
  });

  it('el acceso a conceptos y precios lleva al módulo de cuotas con la categoría', async () => {
    const el = await render(['ADMIN'], [memberCategory({ id: 7 })]);

    const link = el.querySelector(
      'a[aria-label="Ver conceptos y precios de Cadete"]',
    ) as HTMLAnchorElement;
    expect(link.getAttribute('href')).toBe('/conceptos?categoria=7');
  });

  it('abre el editor de la categoría indicada por Facturación', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'categorias', component: MemberCategories }]),
        { provide: AuthService, useValue: { user: signal({ roles: ['ADMIN'] }) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create('/categorias?editar=7');
    http.expectOne('/api/member-categories').flush([memberCategory({ id: 7 })]);
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
    http.expectOne('/api/accounts').flush([]);
    await harness.fixture.whenStable();
    const dialog = harness.routeNativeElement?.querySelector('[role="dialog"]');
    expect(dialog?.getAttribute('aria-label')).toBe('Editar categoría');
  });

  it('el administrador puede crear, editar y ve desactivar en una categoría activa', async () => {
    const el = await render(['ADMIN'], [memberCategory()]);
    expect(el.textContent).toContain('Nueva categoría');

    expect(await openMenu(el, 'Cadete')).toEqual(['Editar', 'Desactivar']);
  });

  it('una categoría inactiva se puede editar y ofrece reactivar', async () => {
    const el = await render(['ADMIN'], [memberCategory({ isActive: false })]);

    expect(await openMenu(el, 'Cadete')).toEqual(['Editar', 'Reactivar']);
  });

  it('quien no es administrador ve el listado sin acciones', async () => {
    const el = await render(['STAFF', 'ACCOUNTANT'], [memberCategory()]);

    expect(rows(el)).toHaveLength(1);
    expect(el.textContent).not.toContain('Nueva categoría');
    expect(el.querySelector('[aria-label="Acciones de Cadete"]')).toBeNull();
  });

  it('editar abre el modal con los datos de la categoría', async () => {
    const el = await render(['ADMIN'], [memberCategory()]);

    await openMenu(el, 'Cadete');
    (el.querySelector('[role="menuitem"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    http.expectOne('/api/accounts').flush([]);
    await fixture.whenStable();

    const dialog = el.querySelector('[role="dialog"]')!;
    expect(dialog.textContent).toContain('Editar categoría');
    expect((dialog.querySelector('#mc-name') as HTMLInputElement).value).toBe('Cadete');
  });
});
