import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Shell } from '../../layout/shell/shell';
import { MemberCategory } from '../member-categories/member-categories.service';
import { Members, SEARCH_DELAY_MS } from './members';
import { MemberListItem, MemberPage } from './members.service';

function member(overrides: Partial<MemberListItem> = {}): MemberListItem {
  return {
    id: 1,
    memberNumber: 1042,
    firstName: 'María Elena',
    lastName: 'Gauna',
    documentType: 'DNI',
    documentNumber: '17482309',
    category: { id: 3, name: 'Activo mayor', isActive: true },
    status: 'ACTIVE',
    ...overrides,
  };
}

function category(id: number, name: string, isActive = true): MemberCategory {
  return {
    id,
    code: null,
    name,
    description: null,
    minAge: null,
    maxAge: null,
    chargesEnrollment: false,
    incomeAccount: null,
    currentPrice: null,
    membersCount: 0,
    isActive,
  };
}

function page(items: MemberListItem[], total = items.length, p = 0, size = 25): MemberPage {
  return { items, page: p, size, total };
}

const CATEGORIES = [
  category(4, 'Vitalicio'),
  category(9, 'Adherente', false),
  category(3, 'Activo mayor'),
];

describe('Members', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  /** Responde el pedido del listado con esos parámetros. */
  function expectList(params: string, body: MemberPage): void {
    http.expectOne(`/api/members?${params}`).flush(body);
  }

  async function open(url = '/socios'): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'socios', component: Members },
          { path: '**', children: [] },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create(url);
  }

  async function render(
    first: MemberPage,
    params = 'page=0&size=25',
    url = '/socios',
  ): Promise<void> {
    await open(url);
    http.expectOne('/api/member-categories').flush(CATEGORIES);
    expectList(params, first);
    await settle();
  }

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  const el = () => harness.fixture.nativeElement as HTMLElement;
  const text = (node: Element) => node.textContent!.replace(/\s+/g, ' ').trim();
  const rows = () => Array.from(el().querySelectorAll('[role="row"]')).slice(1) as HTMLElement[];
  const button = (label: string) =>
    Array.from(el().querySelectorAll('button')).find((b) => text(b) === label) as HTMLButtonElement;
  const header = (label: string) =>
    Array.from(el().querySelectorAll<HTMLElement>('[role="columnheader"]')).find(
      (h) => text(h) === label,
    )!;
  const select = (id: string) => el().querySelector(`#${id}`) as HTMLSelectElement;

  it('al entrar desde otra pantalla queda marcado en el menú y en la miga de pan', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          {
            path: '',
            component: Shell,
            children: [
              { path: '', pathMatch: 'full', children: [] },
              { path: 'socios', loadComponent: () => import('./members').then((m) => m.Members) },
            ],
          },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create('/');
    const link = Array.from(el().querySelectorAll('nav a')).find((a) => text(a) === 'Socios');
    (link as HTMLAnchorElement).click();
    await settle();
    http.expectOne('/api/member-categories').flush(CATEGORIES);
    expectList('page=0&size=25', page([member()]));
    await settle();

    expect(TestBed.inject(Router).url).toBe('/socios');
    expect(text(el().querySelector('[aria-current="page"]')!)).toBe('Socios');
    expect(text(el().querySelector('main > div > div')!)).toBe('Socios');
  });

  async function choose(id: string, value: string): Promise<void> {
    const element = select(id);
    element.value = value;
    element.dispatchEvent(new Event('change'));
    await settle();
  }

  async function type(value: string): Promise<void> {
    const input = el().querySelector('#members-search') as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await new Promise((resolve) => setTimeout(resolve, SEARCH_DELAY_MS + 10));
    await settle();
  }

  it('muestra número, apellido y nombre, documento, categoría y estado de cada socio', async () => {
    await render(
      page([
        member(),
        member({
          id: 2,
          memberNumber: 894,
          firstName: 'Carla',
          lastName: 'Villalba',
          documentType: 'PASSPORT',
          documentNumber: 'AB123456',
          category: { id: 9, name: 'Adherente', isActive: false },
          status: 'INACTIVE',
        }),
        member({ id: 3, documentNumber: null, documentType: null }),
      ]),
    );

    const [first, second, third] = rows().map(text);
    expect(first).toContain('1042');
    expect(first).toContain('Gauna, María Elena');
    expect(first).toContain('17.482.309');
    expect(first).toContain('Activo mayor');
    expect(first).toContain('Activo');
    expect(second).toContain('0894');
    expect(second).toContain('Pasaporte AB123456');
    expect(second).toContain('Inactivo');
    expect(third).toContain('—');
    expect(text(el())).toContain('Mostrando 1–3 de 3 socios');
  });

  it('arranca con solo los activos, por apellido y nombre', async () => {
    await render(page([member()]));

    expect(select('members-status').value).toBe('ACTIVE');
    expect(header('Apellido y nombre').getAttribute('aria-sort')).toBe('ascending');
    expect(header('N° de socio').getAttribute('aria-sort')).toBe('none');
  });

  it('cada fila lleva a la ficha del socio', async () => {
    await render(page([member({ id: 7 })]));

    const link = rows()[0].querySelector('a')!;
    expect(link.getAttribute('href')).toBe('/socios/7');
  });

  it('ordena desde las columnas: la misma da vuelta el sentido', async () => {
    await render(page([member()]));

    (header('N° de socio').querySelector('button') as HTMLButtonElement).click();
    expectList('sort=memberNumber&direction=asc&page=0&size=25', page([member()]));
    await settle();
    expect(header('N° de socio').getAttribute('aria-sort')).toBe('ascending');

    (header('N° de socio').querySelector('button') as HTMLButtonElement).click();
    expectList('sort=memberNumber&direction=desc&page=0&size=25', page([member()]));
    await settle();
    expect(header('N° de socio').getAttribute('aria-sort')).toBe('descending');

    (header('Apellido y nombre').querySelector('button') as HTMLButtonElement).click();
    expectList('page=0&size=25', page([member()]));
    await settle();
  });

  it('busca después de que se deja de escribir y vuelve a la primera página', async () => {
    const many = Array.from({ length: 25 }, (_, i) => member({ id: i + 1 }));
    await render(page(many, 60));
    button('2').click();
    expectList('page=1&size=25', page(many, 60, 1));
    await settle();

    await type('pérez');
    expectList('search=p%C3%A9rez&page=0&size=25', page([member()]));
    await settle();

    expect(rows()).toHaveLength(1);
    expect(TestBed.inject(Router).url).toBe('/socios?buscar=p%C3%A9rez');
  });

  it('filtra por estado y por categoría a la vez', async () => {
    await render(page([member()]));

    await choose('members-status', 'INACTIVE');
    expectList('status=INACTIVE&page=0&size=25', page([member({ status: 'INACTIVE' })]));
    await settle();

    button('Más filtros').click();
    await settle();
    const options = Array.from(select('members-category').options).map((o) => o.text.trim());
    expect(options).toEqual(['Todas', 'Activo mayor', 'Vitalicio', 'Adherente (inactiva)']);

    await choose('members-category', '4');
    expectList('status=INACTIVE&categoryId=4&page=0&size=25', page([]));
    await settle();

    expect(text(el())).toContain('Ningún socio coincide con los filtros');
    expect(text(el())).toContain('No hay socios con estado Inactivo y categoría Vitalicio.');
  });

  it('sin resultados lo dice y permite limpiar los filtros, que vuelven a solo activos', async () => {
    await render(page([member()]));
    await type('peralt');
    expectList('search=peralt&page=0&size=25', page([]));
    await settle();

    expect(text(el())).toContain('Ningún socio coincide con los filtros');
    expect(text(el())).toContain('Buscaste “peralt” con estado Activo.');

    const clear = Array.from(
      el().querySelectorAll('[role="status"] button'),
    )[0] as HTMLButtonElement;
    clear.click();
    expectList('page=0&size=25', page([member()]));
    await settle();

    expect((el().querySelector('#members-search') as HTMLInputElement).value).toBe('');
    expect(rows()).toHaveLength(1);
    expect(button('Limpiar filtros').disabled).toBe(true);
  });

  it('pagina de a 25, con la opción de 50 o 100, e indica el total', async () => {
    const many = Array.from({ length: 25 }, (_, i) => member({ id: i + 1 }));
    await render(page(many, 1847));

    expect(text(el())).toContain('Mostrando 1–25 de 1.847 socios');
    expect(Array.from(select('members-page-size').options).map((o) => o.value)).toEqual([
      '25',
      '50',
      '100',
    ]);

    await choose('members-page-size', '50');
    expectList('page=0&size=50', page(many, 1847, 0, 50));
    await settle();
    expect(text(el())).toContain('Mostrando 1–50 de 1.847 socios');
  });

  it('recupera lo pedido desde la dirección, al volver de la ficha', async () => {
    await render(
      page([member()], 30, 1, 25),
      'status=ALL&categoryId=3&sort=status&direction=desc&page=1&size=25',
      '/socios?estado=ALL&categoria=3&orden=status&sentido=desc&pagina=2',
    );

    expect(select('members-status').value).toBe('ALL');
    expect(select('members-category').value).toBe('3');
    expect(header('Estado').getAttribute('aria-sort')).toBe('descending');
  });

  it('ofrece nuevo socio, exportar en PDF y en Excel, y limpiar filtros', async () => {
    await render(page([member()], 12));

    const create = Array.from(el().querySelectorAll('a')).find((a) => text(a) === 'Nuevo socio')!;
    expect(create.getAttribute('href')).toBe('/socios/nuevo');
    expect(button('Limpiar filtros')).toBeTruthy();

    button('Exportar').click();
    await settle();
    const menu = el().querySelector('[role="menu"]')!;
    expect(text(menu)).toContain('Exporta los 12 socios que coinciden con los filtros aplicados.');
    const items = Array.from(menu.querySelectorAll('[role="menuitem"]'));
    expect(items.map((item) => text(item.querySelector('.font-semibold')!))).toEqual([
      'PDF',
      'Excel',
    ]);
  });

  async function chooseExport(label: 'PDF' | 'Excel'): Promise<void> {
    button('Exportar').click();
    await settle();
    const item = Array.from(el().querySelectorAll<HTMLButtonElement>('[role="menuitem"]')).find(
      (i) => text(i).startsWith(label),
    )!;
    item.click();
    await settle();
  }

  /** Captura lo que se descarga en vez de descargarlo. */
  function captureDownloads(): string[] {
    const names: string[] = [];
    URL.createObjectURL = vi.fn(() => 'blob:prueba');
    URL.revokeObjectURL = vi.fn();
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      names.push(this.download);
    });
    return names;
  }

  it('exporta con los filtros y el orden aplicados, sin la página, y descarga el archivo', async () => {
    const downloads = captureDownloads();
    await render(
      page([member()], 30, 1, 25),
      'search=ez&status=ALL&categoryId=3&sort=status&direction=desc&page=1&size=25',
      '/socios?buscar=ez&estado=ALL&categoria=3&orden=status&sentido=desc&pagina=2',
    );

    await chooseExport('PDF');
    expect(button('Generando PDF…').disabled).toBe(true);
    expect(el().querySelector('[role="menu"]')).toBeNull();

    http
      .expectOne(
        '/api/members/export?search=ez&status=ALL&categoryId=3&sort=status&direction=desc&format=pdf',
      )
      .flush(new Blob(['%PDF']), {
        headers: { 'Content-Disposition': 'attachment; filename="socios-2026-09-17.pdf"' },
      });
    await settle();

    expect(downloads).toEqual(['socios-2026-09-17.pdf']);
    expect(button('Exportar').disabled).toBe(false);
  });

  it('sin resultados el menú lo explica y no deja exportar', async () => {
    await render(page([]));

    button('Exportar').click();
    await settle();
    const menu = el().querySelector('[role="menu"]')!;
    expect(text(menu)).toContain(
      'No hay socios para exportar: ningún socio coincide con los filtros aplicados.',
    );
    const items = Array.from(menu.querySelectorAll<HTMLButtonElement>('[role="menuitem"]'));
    expect(items.map((i) => i.disabled)).toEqual([true, true]);
  });

  it('si no se pudo generar lo avisa y permite repetir la misma exportación', async () => {
    const downloads = captureDownloads();
    await render(page([member()]));

    await chooseExport('Excel');
    http
      .expectOne('/api/members/export?format=xlsx')
      .flush(new Blob(['']), { status: 500, statusText: 'Server Error' });
    await settle();
    expect(text(el().querySelector('[role="alert"]')!)).toContain(
      'No se pudo generar el archivo Excel. No se descargó nada; podés volver a intentar.',
    );
    expect(downloads).toEqual([]);

    button('Volver a intentar').click();
    await settle();
    expect(el().querySelector('[role="alert"]')).toBeNull();
    http.expectOne('/api/members/export?format=xlsx').flush(new Blob(['PK']));
    await settle();
    expect(downloads).toEqual(['socios.xlsx']);
  });

  it('si al exportar ya no queda ningún socio lo avisa y actualiza el listado', async () => {
    const downloads = captureDownloads();
    await render(page([member()]));

    await chooseExport('PDF');
    http
      .expectOne('/api/members/export?format=pdf')
      .flush(new Blob([JSON.stringify({ status: 409, title: '', code: 'NOTHING_TO_EXPORT' })]), {
        status: 409,
        statusText: 'Conflict',
      });
    // El cuerpo del error se lee del Blob: tarda un poco más que una respuesta común.
    await vi.waitFor(() => expectList('page=0&size=25', page([])));
    await settle();

    expect(text(el().querySelector('[role="alert"]')!)).toContain('No hay socios para exportar');
    expect(button('Volver a intentar')).toBeUndefined();
    expect(downloads).toEqual([]);
  });

  it('sin permiso lo dice y no muestra el listado', async () => {
    await open();
    http.expectOne('/api/member-categories').flush(CATEGORIES);
    http
      .expectOne('/api/members?page=0&size=25')
      .flush(
        { status: 403, title: '', code: 'FORBIDDEN' },
        { status: 403, statusText: 'Forbidden' },
      );
    await settle();

    expect(text(el())).toContain('No tenés acceso al listado de socios');
    expect(el().querySelector('[role="table"]')).toBeNull();
    expect(button('Exportar')).toBeUndefined();
  });

  it('si falla la carga ofrece reintentar', async () => {
    await open();
    http.expectOne('/api/member-categories').flush(CATEGORIES);
    http
      .expectOne('/api/members?page=0&size=25')
      .flush(null, { status: 500, statusText: 'Server Error' });
    await settle();

    button('Reintentar').click();
    expectList('page=0&size=25', page([member()]));
    await settle();
    expect(rows()).toHaveLength(1);
  });
});
