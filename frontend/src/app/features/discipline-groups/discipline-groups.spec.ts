import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Discipline } from '../disciplines/disciplines.service';
import { DisciplineGroups, SEARCH_DELAY_MS } from './discipline-groups';
import { DisciplineGroupListItem } from './discipline-groups.service';

const URL = '/api/discipline-groups';

const SWIMMING = {
  id: 1,
  name: 'Natación',
  icon: 'tabler:swimming',
  colorHex: '#17B7D1',
  isActive: true,
};
const VOLLEY = {
  id: 2,
  name: 'Vóley',
  icon: 'tabler:ball-volleyball',
  colorHex: '#E8145F',
  isActive: true,
};
const HOCKEY = {
  id: 3,
  name: 'Hockey',
  icon: 'lucide:trophy',
  colorHex: '#15803D',
  isActive: false,
};

function group(overrides: Partial<DisciplineGroupListItem> = {}): DisciplineGroupListItem {
  return {
    id: 10,
    name: 'Escuelita inicial',
    discipline: SWIMMING,
    minAge: 5,
    maxAge: 8,
    gender: null,
    capacity: 12,
    activeEnrollments: 8,
    isActive: true,
    headTeacher: { id: 4, firstName: 'Vanina', lastName: 'Ruiz' },
    ...overrides,
  };
}

function discipline(base: typeof SWIMMING): Discipline {
  return {
    ...base,
    code: null,
    description: null,
    suggestedFeeAmount: null,
    incomeAccount: null,
    groupsCount: 1,
  };
}

describe('DisciplineGroups', () => {
  let fixture: ComponentFixture<DisciplineGroups>;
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
    fixture = TestBed.createComponent(DisciplineGroups);
    el = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/disciplines').flush([HOCKEY, SWIMMING, VOLLEY].map(discipline));
  }

  async function render(groups: DisciplineGroupListItem[]): Promise<void> {
    create();
    await respond('', groups);
  }

  /** Responde el pedido del listado con exactamente esos parámetros. */
  async function respond(query: string, groups: DisciplineGroupListItem[]): Promise<void> {
    http.expectOne(URL + query).flush(groups);
    await settle();
  }

  afterEach(() => http.verify());

  const text = (node: Element) => node.textContent!.replace(/\s+/g, ' ').trim();
  const rows = () => Array.from(el.querySelectorAll('[data-group-row]'));
  const buttons = (label: string) =>
    Array.from(el.querySelectorAll('button')).filter((b) => text(b).startsWith(label));
  const toggle = (label: string) =>
    el.querySelector(`[role="switch"][aria-label="${label}"]`) as HTMLButtonElement;
  const options = () => Array.from(el.querySelectorAll<HTMLElement>('[role="option"]'));

  async function click(target: HTMLElement): Promise<void> {
    target.click();
    await settle();
  }

  async function openDisciplines(): Promise<void> {
    await click(el.querySelector('[aria-haspopup="listbox"]') as HTMLElement);
  }

  function type(value: string): void {
    const input = el.querySelector('input') as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  it('muestra los grupos por disciplina con profesor, edades y ocupación', async () => {
    await render([
      group({ activeEnrollments: 14 }),
      group({
        id: 11,
        name: 'Natación libre',
        minAge: null,
        maxAge: null,
        capacity: null,
        activeEnrollments: 5,
        headTeacher: null,
      }),
      group({ id: 12, name: 'Sub-14', discipline: VOLLEY, capacity: 8, activeEnrollments: 8 }),
    ]);

    const blocks = Array.from(el.querySelectorAll('[role="rowgroup"]'));
    expect(blocks.map((b) => b.getAttribute('aria-label'))).toEqual(['Natación', 'Vóley']);
    expect(blocks.map((b) => b.querySelectorAll('[data-group-row]').length)).toEqual([2, 1]);

    const cells = rows().map((row) => Array.from(row.querySelectorAll('[role="cell"]')).map(text));
    expect(cells).toEqual([
      ['Escuelita inicial', 'Ruiz, Vanina', '5 a 8 años', '14 / 12'],
      ['Natación libre', 'Sin asignar', 'Sin límite', '5 (sin límite)'],
      ['Sub-14', 'Ruiz, Vanina', '5 a 8 años', '8 / 8'],
    ]);
    // Solo avisa el que supera el cupo.
    expect(rows().map((r) => !!r.querySelector('[aria-label="Supera el cupo"]'))).toEqual([
      true,
      false,
      false,
    ]);
  });

  it('cada grupo lleva a su ficha', async () => {
    await render([group()]);
    expect(rows()[0].querySelector('a')!.getAttribute('href')).toBe('/grupos/10');
  });

  it('crea un grupo en un modal, que se puede cancelar', async () => {
    await render([]);
    await click(buttons('Nuevo grupo')[0]);
    http.expectOne('/api/disciplines').flush([]);
    http.expectOne('/api/accounts').flush([]);
    await settle();
    expect(el.querySelector('[role="dialog"]')!.getAttribute('aria-label')).toBe('Nuevo grupo');
    await click(buttons('Cancelar')[0]);
    expect(el.querySelector('[role="dialog"]')).toBeNull();
  });

  it('al crear un grupo cierra el modal y vuelve a pedir el listado', async () => {
    await render([]);
    await click(buttons('Nuevo grupo')[0]);
    http.expectOne('/api/disciplines').flush([discipline(SWIMMING)]);
    http.expectOne('/api/accounts').flush([]);
    await settle();

    await click(el.querySelector('[role="dialog"] app-discipline-select button') as HTMLElement);
    await click(options()[0]);
    const name = el.querySelector('#group-name') as HTMLInputElement;
    name.value = 'Escuelita';
    name.dispatchEvent(new Event('input'));
    await settle();
    await click(el.querySelector('[role="dialog"] button[type="submit"]') as HTMLElement);
    http
      .expectOne({ method: 'POST', url: URL })
      .flush({ ...group({ name: 'Escuelita' }), incomeAccount: null, billingMonths: [3] });
    await settle();
    expect(el.querySelector('[role="dialog"]')).toBeNull();
    await respond('', [group({ name: 'Escuelita' })]);
    expect(text(rows()[0])).toContain('Escuelita');
  });

  it('busca por nombre una sola vez, después de la última tecla', async () => {
    await render([group()]);
    type('es');
    type(' esc ');
    http.expectNone(() => true);
    await settle(SEARCH_DELAY_MS + 20);
    await respond('?search=esc', [group()]);
    expect(rows().length).toBe(1);
  });

  it('combina disciplina, género, disponibilidad y desactivados, y los limpia todos juntos', async () => {
    await render([group()]);
    expect(buttons('Limpiar filtros')[0].disabled).toBe(true);

    await openDisciplines();
    expect(options().map(text)).toEqual(['Todas', 'Natación', 'Vóley']);
    await click(options()[2]);
    await respond('?disciplineId=2', []);

    await click(buttons('Más filtros')[0]);
    await click(buttons('Femenino')[0]);
    await respond('?disciplineId=2&gender=FEMALE', []);
    await click(toggle('Solo con lugar'));
    await respond('?disciplineId=2&gender=FEMALE&withCapacity=true', []);
    await click(toggle('Ver también los desactivados'));
    await respond('?disciplineId=2&gender=FEMALE&withCapacity=true&includeInactive=true', []);
    expect(text(buttons('Más filtros')[0])).toMatch(/^Más filtros ?3$/);

    await click(buttons('Limpiar filtros')[0]);
    await respond('', [group()]);
    expect(text(buttons('Más filtros')[0])).toBe('Más filtros');
    expect(buttons('Limpiar filtros')[0].disabled).toBe(true);
    expect(toggle('Solo con lugar').getAttribute('aria-checked')).toBe('false');
  });

  it('sin resultados lo dice y ofrece limpiar los filtros, también el texto buscado', async () => {
    await render([group()]);
    type('sub-9');
    await settle(SEARCH_DELAY_MS + 20);
    await respond('?search=sub-9', []);
    expect(text(el)).toContain('No hay grupos que coincidan');

    await click(buttons('Limpiar filtros')[1]);
    await respond('', [group()]);
    expect((el.querySelector('input') as HTMLInputElement).value).toBe('');
    expect(rows().length).toBe(1);
  });

  it('sin filtros y sin grupos no habla de coincidencias', async () => {
    await render([]);
    expect(text(el)).toContain('No hay grupos activos');
    expect(text(el)).not.toContain('No hay grupos que coincidan');
  });

  it('distingue los grupos y las disciplinas inactivos', async () => {
    await render([]);
    await click(buttons('Más filtros')[0]);
    await click(toggle('Ver también los desactivados'));
    await respond('?includeInactive=true', [
      group({ id: 13, name: 'Damas', discipline: HOCKEY, isActive: false }),
      group(),
    ]);

    const blocks = Array.from(el.querySelectorAll('[role="rowgroup"]'));
    expect(text(blocks[0].querySelector('[role="row"]')!)).toBe('Hockey Inactiva');
    expect(text(blocks[1].querySelector('[role="row"]')!)).toBe('Natación');
    expect(rows().map((r) => text(r).includes('Inactivo'))).toEqual([true, false]);
  });

  it('una disciplina inactiva se puede elegir solo mientras se ven los desactivados', async () => {
    await render([]);
    await click(buttons('Más filtros')[0]);
    await click(toggle('Ver también los desactivados'));
    await respond('?includeInactive=true', []);
    await openDisciplines();
    expect(options().map(text)).toEqual(['Todas', 'Hockey Inactiva', 'Natación', 'Vóley']);
    await click(options()[1]);
    await respond('?disciplineId=3&includeInactive=true', []);

    await click(toggle('Ver también los desactivados'));
    await respond('', []);
  });

  it('descarta la respuesta de un pedido viejo', async () => {
    await render([]);
    await click(buttons('Más filtros')[0]);
    await click(buttons('Femenino')[0]);
    await click(buttons('Masculino')[0]);
    const old = http.expectOne(`${URL}?gender=FEMALE`);
    await respond('?gender=MALE', [group({ name: 'Nuevo' })]);
    old.flush([group({ name: 'Viejo' })]);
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
    expect(text(el)).toContain('No tenés acceso a los grupos');
    expect(text(el)).not.toContain('Nuevo grupo');
    expect(el.querySelector('input')).toBeNull();
  });

  it('si falla la carga, se puede reintentar', async () => {
    create();
    http.expectOne(URL).flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(text(el)).toContain('No pudimos cargar los grupos.');
    await click(buttons('Reintentar')[0]);
    await respond('', [group()]);
    expect(rows().length).toBe(1);
  });
});
