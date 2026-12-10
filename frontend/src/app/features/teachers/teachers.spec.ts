import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Discipline } from '../disciplines/disciplines.service';
import { PERSON_SEARCH_DELAY_MS } from './teacher-person-search';
import { createdTeacher, personResult } from './testing';
import { SEARCH_DELAY_MS, Teachers } from './teachers';
import { TeacherGroup, TeacherListItem } from './teachers.service';

const URL = '/api/teachers';

const SWIMMING = { id: 1, name: 'Natación', icon: 'tabler:swimming', colorHex: '#17B7D1' };
const VOLLEY = { id: 2, name: 'Vóley', icon: 'tabler:ball-volleyball', colorHex: '#E8145F' };
const HOCKEY = { id: 3, name: 'Hockey', icon: 'lucide:trophy', colorHex: '#15803D' };

function group(overrides: Partial<TeacherGroup> = {}): TeacherGroup {
  return { id: 10, name: 'Escuelita', role: 'HEAD', discipline: SWIMMING, ...overrides };
}

function teacher(overrides: Partial<TeacherListItem> = {}): TeacherListItem {
  return {
    id: 4,
    firstName: 'Vanina',
    lastName: 'Ruiz',
    phone: '351 15 144-8820',
    isActive: true,
    groups: [group()],
    ...overrides,
  };
}

function discipline(base: typeof SWIMMING, isActive = true): Discipline {
  return {
    ...base,
    isActive,
    code: null,
    description: null,
    suggestedFeeAmount: null,
    incomeAccount: null,
    groupsCount: 1,
  };
}

describe('Teachers', () => {
  let fixture: ComponentFixture<Teachers>;
  let http: HttpTestingController;
  let el: HTMLElement;

  async function settle(ms = 0): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, ms));
    await fixture.whenStable();
  }

  function create(): void {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Teachers);
    el = fixture.nativeElement as HTMLElement;
    http
      .expectOne('/api/disciplines')
      .flush([discipline(HOCKEY, false), discipline(SWIMMING), discipline(VOLLEY)]);
  }

  /** Responde el pedido del listado con exactamente esos parámetros. */
  async function respond(query: string, teachers: TeacherListItem[]): Promise<void> {
    http.expectOne(URL + query).flush(teachers);
    await settle();
  }

  async function render(teachers: TeacherListItem[]): Promise<void> {
    create();
    await respond('', teachers);
  }

  afterEach(() => http.verify());

  const text = (node: Element) => node.textContent!.replace(/\s+/g, ' ').trim();
  const rows = () => Array.from(el.querySelectorAll('[data-teacher-row]'));
  const buttons = (label: string) =>
    Array.from(el.querySelectorAll('button')).filter((b) => text(b).startsWith(label));
  const toggle = () => el.querySelector('[role="switch"]') as HTMLButtonElement;
  const options = () => Array.from(el.querySelectorAll<HTMLElement>('[role="option"]'));
  const moreGroups = () => el.querySelector('[data-more-groups]');
  const groupLinks = (root: Element) =>
    Array.from(root.querySelectorAll<HTMLAnchorElement>('a[href^="/grupos/"]'));

  async function click(target: HTMLElement): Promise<void> {
    target.click();
    await settle();
  }

  function type(value: string): void {
    const input = el.querySelector('input') as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  it('muestra nombre, teléfono y grupos con su rol, en el orden en que llegan', async () => {
    await render([
      teacher({
        groups: [group(), group({ id: 11, name: 'Sub-14', role: 'ASSISTANT', discipline: VOLLEY })],
      }),
      teacher({ id: 5, firstName: 'Sofía', lastName: 'Mordini', phone: null, groups: [] }),
    ]);
    const cells = rows().map((row) => Array.from(row.querySelectorAll('[role="cell"]')).map(text));
    expect(cells.map(([name, phone]) => [name, phone])).toEqual([
      ['Ruiz, Vanina', '351 15 144-8820'],
      ['Mordini, Sofía', 'Sin teléfono'],
    ]);
    const chips = groupLinks(rows()[0]).map((a) =>
      Array.from(a.querySelectorAll('span')).map(text),
    );
    expect(chips).toEqual([
      ['Escuelita', '(Titular)'],
      ['Sub-14', '(Ayudante)'],
    ]);
    expect(cells[1][2]).toBe('Sin grupos asignados');
  });

  it('cada profesor y cada grupo llevan a su ficha', async () => {
    await render([teacher()]);
    expect(rows()[0].querySelector('a')!.getAttribute('href')).toBe('/profesores/4');
    expect(groupLinks(rows()[0]).map((a) => a.getAttribute('href'))).toEqual(['/grupos/10']);
  });

  it('«Nuevo profesor» abre el modal; al crear, se cierra y el profesor aparece en el listado', async () => {
    await render([teacher()]);
    type('zz');
    await settle(SEARCH_DELAY_MS + 20);
    await respond('?search=zz', []);

    await click(buttons('Nuevo profesor')[0]);
    const dialog = () => el.querySelector('[role="dialog"]');
    expect(dialog()!.getAttribute('aria-label')).toBe('Nuevo profesor');

    const search = dialog()!.querySelector<HTMLInputElement>('#np-buscar')!;
    search.value = 'Gar';
    search.dispatchEvent(new Event('input'));
    await settle(PERSON_SEARCH_DELAY_MS + 20);
    http.expectOne('/api/people/search?q=Gar').flush([personResult()]);
    await settle();
    await click(dialog()!.querySelector('[aria-label="Seleccionar a Garay, Silvina Andrea"]')!);
    await click(
      Array.from(dialog()!.querySelectorAll('button')).find((b) => text(b) === 'Crear profesor')!,
    );
    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toEqual({
      personId: 30,
      person: null,
      hiredOn: null,
      notes: null,
    });
    request.flush(createdTeacher());
    await settle();

    expect(dialog()).toBeNull();
    // Los filtros se limpian: el profesor nuevo, activo y sin grupos, se ve.
    await respond('', [
      teacher(),
      teacher({ id: 9, firstName: 'Silvina Andrea', lastName: 'Garay', groups: [] }),
    ]);
    expect(rows().map((row) => text(row.querySelector('[role="cell"]')!))).toContain(
      'Garay, Silvina Andrea',
    );
  });

  it('cancelar el alta cierra el modal sin crear nada', async () => {
    await render([teacher()]);
    await click(buttons('Nuevo profesor')[0]);
    await click(
      Array.from(el.querySelector('[role="dialog"]')!.querySelectorAll('button')).find(
        (b) => text(b) === 'Cancelar',
      )!,
    );
    expect(el.querySelector('[role="dialog"]')).toBeNull();
  });

  it('los grupos que no entran se ven en «+N», también con su link', async () => {
    await render([
      teacher({ groups: [10, 11, 12, 13].map((id) => group({ id, name: `Grupo ${id}` })) }),
    ]);
    expect(groupLinks(rows()[0]).length).toBe(2);
    const more = el.querySelector('[aria-label="2 grupos más"]') as HTMLButtonElement;
    expect(text(more)).toBe('+2');

    more.parentElement!.dispatchEvent(new MouseEvent('mouseenter'));
    await settle();
    expect(groupLinks(moreGroups()!).map((a) => a.getAttribute('href'))).toEqual([
      '/grupos/12',
      '/grupos/13',
    ]);
    more.parentElement!.dispatchEvent(new MouseEvent('mouseleave'));
    await settle();
    expect(moreGroups()).toBeNull();

    await click(more);
    expect(moreGroups()).not.toBeNull();
    more.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    await settle();
    expect(moreGroups()).toBeNull();
  });

  it('busca una sola vez, después de la última tecla', async () => {
    await render([teacher()]);
    type('ru');
    type(' rui ');
    http.expectNone(() => true);
    await settle(SEARCH_DELAY_MS + 20);
    await respond('?search=rui', [teacher()]);
    expect(rows().length).toBe(1);
  });

  it('combina disciplina e inactivos, y los limpia juntos', async () => {
    await render([teacher()]);
    expect(buttons('Limpiar filtros')[0].disabled).toBe(true);

    await click(el.querySelector('[aria-haspopup="listbox"]') as HTMLElement);
    // Solo las activas.
    expect(options().map(text)).toEqual(['Todas', 'Natación', 'Vóley']);
    await click(options()[2]);
    await respond('?disciplineId=2', [teacher()]);

    await click(toggle());
    await respond('?disciplineId=2&includeInactive=true', [teacher()]);
    expect(toggle().getAttribute('aria-checked')).toBe('true');

    await click(buttons('Limpiar filtros')[0]);
    await respond('', [teacher()]);
    expect(toggle().getAttribute('aria-checked')).toBe('false');
    expect(buttons('Limpiar filtros')[0].disabled).toBe(true);
  });

  it('distingue a los inactivos', async () => {
    await render([teacher()]);
    await click(toggle());
    await respond('?includeInactive=true', [
      teacher({ id: 6, lastName: 'Nieto', isActive: false, groups: [] }),
      teacher(),
    ]);
    expect(rows().map((r) => text(r).includes('Inactivo'))).toEqual([true, false]);
  });

  it('sin resultados lo dice y ofrece limpiar los filtros, también el texto buscado', async () => {
    await render([teacher()]);
    type('gomez');
    await settle(SEARCH_DELAY_MS + 20);
    await respond('?search=gomez', []);
    expect(text(el)).toContain('No hay profesores que coincidan');

    await click(buttons('Limpiar filtros')[1]);
    await respond('', [teacher()]);
    expect((el.querySelector('input') as HTMLInputElement).value).toBe('');
    expect(rows().length).toBe(1);
  });

  it('sin ningún profesor registrado dice que no hay cargados', async () => {
    await render([]);
    await respond('?includeInactive=true', []);
    expect(text(el)).toContain('Todavía no hay profesores cargados');
    expect(text(el)).not.toContain('No hay profesores que coincidan');
  });

  it('si solo hay inactivos no dice que no hay cargados', async () => {
    await render([]);
    await respond('?includeInactive=true', [teacher({ isActive: false })]);
    expect(text(el)).toContain('No hay profesores activos');
    expect(text(el)).not.toContain('Todavía no hay profesores cargados');
    expect(rows().length).toBe(0);
  });

  it('descarta la respuesta de un pedido viejo', async () => {
    await render([teacher()]);
    await click(toggle());
    const old = http.expectOne(`${URL}?includeInactive=true`);
    await click(toggle());
    await respond('', [teacher({ lastName: 'Nuevo' })]);
    old.flush([teacher({ lastName: 'Viejo' })]);
    await settle();
    expect(text(rows()[0])).toContain('Nuevo');
  });

  it('sin permiso no muestra el listado, los filtros ni la acción de crear', async () => {
    create();
    http
      .expectOne(URL)
      .flush(
        { status: 403, title: 'Prohibido', code: 'FORBIDDEN' },
        { status: 403, statusText: 'Forbidden' },
      );
    await settle();
    expect(text(el)).toContain('No tenés acceso a los profesores');
    expect(text(el)).not.toContain('Nuevo profesor');
    expect(el.querySelector('input')).toBeNull();
    expect(el.querySelector('[role="table"]')).toBeNull();
  });

  it('si falla la carga, se puede reintentar', async () => {
    create();
    http.expectOne(URL).flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(text(el)).toContain('No pudimos cargar los profesores.');
    await click(buttons('Reintentar')[0]);
    await respond('', [teacher()]);
    expect(rows().length).toBe(1);
  });
});
