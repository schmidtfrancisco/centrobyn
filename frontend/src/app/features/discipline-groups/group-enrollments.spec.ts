import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { DisciplineGroup, GroupEnrollment } from './discipline-groups.service';
import { GroupEnrollments } from './group-enrollments';

const URL = '/api/discipline-groups/7/enrollments';
const ALL_URL = `${URL}?includeClosed=true`;

function group(overrides: Partial<DisciplineGroup> = {}): DisciplineGroup {
  return {
    id: 7,
    discipline: {
      id: 4,
      name: 'Natación',
      icon: 'tabler:swimming',
      colorHex: '#17B7D1',
      isActive: true,
    },
    name: 'Pre-competitivo',
    minAge: null,
    maxAge: null,
    gender: null,
    capacity: 10,
    isActive: true,
    incomeAccount: null,
    billingMonths: [],
    activeEnrollments: 2,
    ...overrides,
  };
}

function enrollment(
  id: number,
  member: GroupEnrollment['member'],
  enrolledOn: string,
  endedOn: string | null = null,
  isActive = endedOn === null,
): GroupEnrollment {
  return { id, enrolledOn, endedOn, isActive, member };
}

const TOMAS = { id: 51, memberNumber: 1042, firstName: 'Tomás', lastName: 'Domínguez' };
const JUANA = { id: 52, memberNumber: 987, firstName: 'Juana', lastName: 'Peralta' };
const DIEGO = { id: 53, memberNumber: 455, firstName: 'Diego', lastName: 'Ávalos' };

const ACTIVE = [enrollment(1, TOMAS, '2026-04-27'), enrollment(2, JUANA, '2026-03-14')];
const CLOSED = [
  enrollment(3, DIEGO, '2025-03-04', '2025-09-12'),
  enrollment(4, JUANA, '2025-02-05', '2025-11-30'),
];

describe('GroupEnrollments', () => {
  let fixture: ComponentFixture<GroupEnrollments>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let counts: number[];

  async function open(data: DisciplineGroup): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: '**', children: [] }]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(GroupEnrollments);
    fixture.componentRef.setInput('group', data);
    counts = [];
    fixture.componentInstance.activeCount.subscribe((count) => counts.push(count));
    el = fixture.nativeElement as HTMLElement;
    await settle();
  }

  async function render(enrollments: GroupEnrollment[], data = group()): Promise<void> {
    await open(data);
    http.expectOne(URL).flush(enrollments);
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const clean = (element: Element | null) =>
    element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const rows = () => Array.from(el.querySelectorAll('[role="row"]')).slice(1);
  const cells = () =>
    rows().map((row) =>
      Array.from(row.querySelectorAll('[role="cell"]')).slice(0, 3).map(clean).join(' | '),
    );
  const menuButton = (row: Element) => row.querySelector<HTMLElement>('[aria-haspopup="menu"]');
  const button = (label: string) =>
    Array.from(el.querySelectorAll('button')).find((b) => clean(b) === label);
  const dialog = () => el.querySelector('[role="dialog"]');

  async function toggleClosed(): Promise<void> {
    el.querySelector<HTMLElement>('[role="switch"]')!.click();
    await settle();
  }

  async function showAll(): Promise<void> {
    await render(ACTIVE);
    await toggleClosed();
    http.expectOne(ALL_URL).flush([...ACTIVE, ...CLOSED]);
    await settle();
  }

  it('muestra solo los activos, con su nombre, su número de socio y su fecha', async () => {
    await render(ACTIVE);
    expect(cells()).toEqual([
      'Domínguez, Tomás | 1042 | 27/04/2026',
      'Peralta, Juana | 0987 | 14/03/2026',
    ]);
    expect(clean(el)).toContain('2 inscripciones activas');
    expect(counts).toEqual([2]);
  });

  it('con las cerradas, van después, con su fecha de cierre y marcadas', async () => {
    await showAll();
    expect(cells()).toEqual([
      'Domínguez, Tomás | 1042 | 27/04/2026',
      'Peralta, Juana | 0987 | 14/03/2026',
      'Ávalos, Diego | 0455 | 04/03/2025 – 12/09/2025 Cerrada',
      'Peralta, Juana | 0987 | 05/02/2025 – 30/11/2025 Cerrada',
    ]);
    // Las cerradas no suman al total.
    expect(counts).toEqual([2, 2]);

    await toggleClosed();
    http.expectOne(URL).flush(ACTIVE);
    await settle();
    expect(cells()).toHaveLength(2);
  });

  it('una baja programada muestra su fecha, sigue entre los activos y cuenta en el total', async () => {
    await render([enrollment(1, TOMAS, '2026-04-27', '2099-12-31', true)]);
    expect(cells()).toEqual(['Domínguez, Tomás | 1042 | 27/04/2026 Baja programada el 31/12/2099']);
    expect(rows()[0].querySelector('.bg-warning-bg svg')).toBeTruthy();
    expect(menuButton(rows()[0])).toBeTruthy();
    expect(counts).toEqual([1]);
  });

  it('solo las activas ofrecen la baja, que se abre con esa inscripción cargada', async () => {
    await showAll();
    expect(rows().map((row) => menuButton(row) !== null)).toEqual([true, true, false, false]);

    menuButton(rows()[1])!.click();
    await settle();
    const items = Array.from(el.querySelectorAll<HTMLElement>('[role="menuitem"]'));
    expect(items.map(clean)).toEqual(['Cerrar inscripción']);
    items[0].click();
    await settle();
    expect(el.querySelector('[role="menu"]')).toBeNull();
    expect(dialog()!.getAttribute('aria-label')).toBe('Dar de baja la inscripción');
    expect(clean(dialog())).toContain('Peralta, Juana Socio N° 0987');
    expect(clean(dialog())).toContain('Pre-competitivo');
    expect(clean(dialog())).toContain('Natación Inscripto desde 14/03/2026');
  });

  it('al dar de baja vuelve a pedir la lista y avisa cuántos quedan', async () => {
    await render(ACTIVE);
    menuButton(rows()[1])!.click();
    await settle();
    el.querySelector<HTMLElement>('[role="menuitem"]')!.click();
    await settle();
    button('Dar de baja')!.click();
    await settle();
    http.expectOne('/api/enrollments/2/end').flush({});
    await settle();
    http.expectOne(URL).flush([ACTIVE[0]]);
    await settle();
    expect(dialog()).toBeNull();
    expect(cells()).toEqual(['Domínguez, Tomás | 1042 | 27/04/2026']);
    expect(counts).toEqual([2, 1]);
  });

  it('con una baja programada, la misma acción cambia la fecha', async () => {
    await render([enrollment(1, TOMAS, '2026-04-27', '2099-12-31', true)]);
    menuButton(rows()[0])!.click();
    await settle();
    el.querySelector<HTMLElement>('[role="menuitem"]')!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Cambiar la fecha de baja');
    expect(clean(dialog())).toContain('Baja programada para el 31/12/2099');
  });

  it('el menú se cierra al hacer clic afuera o con Escape', async () => {
    await render(ACTIVE);
    for (const close of [
      () => document.body.click(),
      () => document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' })),
    ]) {
      menuButton(rows()[0])!.click();
      await settle();
      expect(el.querySelector('[role="menu"]')).toBeTruthy();
      close();
      await settle();
      expect(el.querySelector('[role="menu"]')).toBeNull();
    }
  });

  it('cada fila lleva a la ficha del socio', async () => {
    await render(ACTIVE);
    const link = rows()[1].querySelector('a')!;
    expect(link.getAttribute('aria-label')).toBe('Ver ficha de Peralta, Juana');
    link.click();
    await settle();
    expect(TestBed.inject(Router).url).toBe('/socios/52');
  });

  it('sin inscriptos lo dice, sin una tabla vacía', async () => {
    await render([], group({ activeEnrollments: 0 }));
    expect(el.querySelector('[role="table"]')).toBeNull();
    expect(clean(el)).toContain('0 inscripciones activas');
    expect(clean(el)).toContain('Este grupo no tiene inscriptos activos');
    await toggleClosed();
    http.expectOne(ALL_URL).flush([]);
    await settle();
    expect(el.querySelector('[role="table"]')).toBeNull();
    expect(clean(el)).toContain('Este grupo todavía no tiene inscripciones');
    expect(clean(el)).toContain('Inscribí al primer socio con el botón de arriba.');
  });

  it('«Inscribir socio» avisa a la ficha', async () => {
    await render(ACTIVE);
    let asked = 0;
    fixture.componentInstance.enroll.subscribe(() => asked++);
    button('Inscribir socio')!.click();
    expect(asked).toBe(1);
  });

  it.each([
    ['el grupo desactivado', group({ isActive: false })],
    [
      'la disciplina desactivada',
      group({ discipline: { ...group().discipline, isActive: false } }),
    ],
  ])('con %s no ofrece inscribir, pero sí dar de baja', async (_, data) => {
    await render(ACTIVE, data);
    expect(button('Inscribir socio')).toBeUndefined();
    expect(menuButton(rows()[0])).toBeTruthy();
  });

  it('si falla la carga, deja reintentar', async () => {
    await open(group());
    http.expectOne(URL).flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(clean(el)).toContain('No pudimos cargar los inscriptos del grupo.');
    button('Reintentar')!.click();
    await settle();
    http.expectOne(URL).flush(ACTIVE);
    await settle();
    expect(cells()).toHaveLength(2);
  });
});
