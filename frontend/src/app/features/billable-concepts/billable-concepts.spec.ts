import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService, CurrentUser, UserRole } from '../../core/auth/auth.service';
import { discipline } from '../disciplines/testing';
import { BillableConcepts } from './billable-concepts';
import { BillableConcept } from './billable-concepts.service';
import { ConceptFormDialog } from './concept-form-dialog';
import { activityConcept, membershipConcept, otherConcept } from './testing';

const URL = '/api/billable-concepts';

const CADETE = membershipConcept();
const SEGURO = membershipConcept({
  id: 21,
  name: 'Seguro',
  fullName: 'Cadete — Seguro',
  isDefault: false,
  currentPrice: 1200,
});
const VITALICIO = membershipConcept({
  id: 22,
  fullName: 'Vitalicio',
  category: { id: 3, name: 'Vitalicio' },
  account: null,
  currentPrice: null,
});
const NATACION = activityConcept({
  id: 10,
  fullName: 'Natación · Escuelita',
  group: { id: 11, name: 'Escuelita', discipline: { id: 6, name: 'Natación' } },
});
const VOLEY = activityConcept();
const MATRICULA = activityConcept({
  id: 2,
  name: 'Matrícula',
  fullName: 'Vóley · Sub-14 — Matrícula',
  isDefault: false,
});
const TARIFA = activityConcept({
  id: 3,
  name: 'Cadete',
  fullName: 'Vóley · Sub-14 — Cadete',
  isDefault: false,
  category: { id: 2, name: 'Cadete' },
});
const TORNEO = otherConcept({
  id: 31,
  code: 'TOR-01',
  name: 'Inscripción a torneo',
  fullName: 'Inscripción a torneo',
  currentPrice: 0,
});
const CARNET = otherConcept({
  id: 32,
  code: 'CAR-02',
  name: 'Reposición de carnet',
  fullName: 'Reposición de carnet',
  account: null,
});
const COLONIA = otherConcept({
  id: 33,
  code: 'COL-01',
  name: 'Colonia de verano',
  fullName: 'Colonia de verano',
  isActive: false,
});

const CATALOG = [
  CADETE,
  SEGURO,
  VITALICIO,
  NATACION,
  VOLEY,
  MATRICULA,
  TARIFA,
  TORNEO,
  CARNET,
  COLONIA,
];

describe('BillableConcepts', () => {
  let fixture: ComponentFixture<BillableConcepts>;
  let http: HttpTestingController;
  let el: HTMLElement;

  async function render(roles: UserRole[] = ['STAFF'], concepts = CATALOG): Promise<void> {
    const user: CurrentUser = { id: 1, email: 'a@b.c', firstName: 'A', lastName: 'B', roles };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: AuthService, useValue: { user: signal(user) } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BillableConcepts);
    el = fixture.nativeElement as HTMLElement;
    http
      .expectOne('/api/disciplines')
      .flush([
        discipline({ id: 6, name: 'Natación' }),
        discipline({ id: 7, name: 'Vóley' }),
        discipline({ id: 8, name: 'Hockey', isActive: false }),
      ]);
    http.expectOne(URL).flush(concepts);
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const text = (element: Element) => element.textContent!.replace(/\s+/g, ' ').trim();

  /** Todas las filas, con las de cada categoría, disciplina y grupo; sin el encabezado. */
  const rows = () => Array.from(el.querySelectorAll('[role="row"]')).slice(1).map(text);
  const conceptRows = () => Array.from(el.querySelectorAll('[data-concept]')).map(text);

  async function clickText(selector: string, label: string): Promise<void> {
    const target = Array.from(el.querySelectorAll<HTMLElement>(selector)).find((item) =>
      text(item).startsWith(label),
    );
    expect(target, label).toBeDefined();
    target!.click();
    await settle();
  }

  const openTab = (label: string) => clickText('[role="tab"]', label);

  async function openMenu(concept: BillableConcept): Promise<string[]> {
    el.querySelector<HTMLElement>(`button[aria-label="Acciones de ${concept.fullName}"]`)!.click();
    await settle();
    return Array.from(el.querySelectorAll('[role="menuitem"]')).map(text);
  }

  async function showInactive(): Promise<void> {
    el.querySelector<HTMLElement>('[role="switch"]')!.click();
    await settle();
  }

  it('cuota societaria: los conceptos de cada categoría, con cuenta, precio y por defecto', async () => {
    await render();

    const [cadeteHeader, cadete, seguro, vitalicioHeader, vitalicio] = rows();
    expect(cadeteHeader).toBe('Cadete');
    expect(cadete).toContain('Por defecto');
    expect(cadete).toContain('4.1.1.01.002 · Cadete');
    expect(cadete).toContain('$8.500');
    expect(cadete).toContain('Activo');
    expect(seguro).toContain('Cadete — Seguro');
    expect(seguro).not.toContain('Por defecto');
    expect(vitalicioHeader).toBe('Vitalicio');
    expect(vitalicio).toContain('Sin asignar');
    expect(vitalicio).toContain('Sin precio cargado');
  });

  it('actividades: por disciplina y grupo, con las tarifas por categoría', async () => {
    await render();
    await openTab('Actividades');

    const all = rows();
    expect(all.slice(0, 2)).toEqual(['Natación', 'Escuelita']);
    expect(all.slice(3, 5)).toEqual(['Vóley', 'Sub-14']);
    expect(all.at(-1)).toContain('Tarifa: Cadete');
  });

  it('actividades: filtra por disciplina y no ofrece las inactivas que no tienen nada', async () => {
    await render();
    await openTab('Actividades');
    el.querySelector<HTMLElement>('app-discipline-select button')!.click();
    await settle();
    expect(Array.from(el.querySelectorAll('[role="option"]')).map(text)).toEqual([
      'Todas las disciplinas',
      'Natación',
      'Vóley',
    ]);

    await clickText('[role="option"]', 'Vóley');
    expect(conceptRows()).toHaveLength(3);
    expect(conceptRows().every((row) => row.startsWith('Vóley'))).toBe(true);
  });

  it('esporádicos: por código, y advierte los que no se pueden facturar', async () => {
    await render();
    await openTab('Esporádicos');

    const [carnet, torneo] = conceptRows();
    expect(conceptRows()).toHaveLength(2);
    expect(carnet).toContain('CAR-02');
    expect(carnet).toContain('Sin cuenta asignada');
    expect(torneo).toContain('$0 — no se factura');
  });

  it('muestra los inactivos solo si se piden, y se pueden editar o reactivar', async () => {
    await render();
    await openTab('Esporádicos');
    await showInactive();

    expect(conceptRows()).toHaveLength(3);
    expect(conceptRows()[1]).toContain('Inactivo');
    expect(await openMenu(COLONIA)).toEqual(['Editar', 'Reactivar']);
  });

  it('ofrece hacer por defecto solo en los que pueden serlo', async () => {
    await render();
    expect(await openMenu(SEGURO)).toEqual([
      'Editar',
      'Cargar precio',
      'Ver historial',
      'Hacer por defecto',
      'Desactivar',
    ]);
    expect(await openMenu(CADETE)).not.toContain('Hacer por defecto');
    await openTab('Actividades');
    expect(await openMenu(MATRICULA)).toContain('Hacer por defecto');
    expect(await openMenu(TARIFA)).not.toContain('Hacer por defecto');
    await openTab('Esporádicos');
    expect(await openMenu(CARNET)).not.toContain('Hacer por defecto');
  });

  it('al hacer uno por defecto vuelve a pedir el catálogo', async () => {
    await render();
    await openMenu(SEGURO);
    await clickText('[role="menuitem"]', 'Hacer por defecto');
    http.expectOne({ method: 'POST', url: `${URL}/21/make-default` }).flush(SEGURO);
    await settle();
    http.expectOne(URL).flush([
      { ...SEGURO, isDefault: true },
      { ...CADETE, name: 'General', fullName: 'Cadete — General', isDefault: false },
    ]);
    await settle();

    expect(conceptRows()[0]).toContain('Cadete — Seguro Por defecto');
    expect(conceptRows()[1]).not.toContain('Por defecto');
  });

  it('si no se puede hacer por defecto, dice por qué', async () => {
    await render();
    await openMenu(SEGURO);
    await clickText('[role="menuitem"]', 'Hacer por defecto');
    http
      .expectOne(`${URL}/21/make-default`)
      .flush(
        { status: 409, title: 'x', code: 'CANNOT_MAKE_DEFAULT', details: { reason: 'INACTIVE' } },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();
    http.expectOne(URL).flush(CATALOG);
    await settle();

    expect(text(el.querySelector('[role="alert"]')!)).toContain('Cadete — Seguro se desactivó');
  });

  it('el concepto creado queda a la vista, en su pestaña y sin el filtro que lo tapa', async () => {
    await render();
    await openTab('Actividades');
    el.querySelector<HTMLElement>('app-discipline-select button')!.click();
    await settle();
    await clickText('[role="option"]', 'Natación');
    await openTab('Cuota societaria');
    await clickText('button', 'Nuevo concepto');
    http.expectOne('/api/accounts').flush([]);
    http.expectOne('/api/discipline-groups').flush([]);
    http.expectOne('/api/member-categories').flush([]);

    const dialog = fixture.debugElement.query((node) => node.name === 'app-concept-form-dialog');
    (dialog.componentInstance as ConceptFormDialog).saved.emit(MATRICULA);
    await settle();
    http.expectOne(URL).flush(CATALOG);
    await settle();

    expect(el.querySelector('app-concept-form-dialog')).toBeNull();
    expect(text(el.querySelector('[role="tab"][aria-selected="true"]')!)).toBe('Actividades');
    expect(conceptRows().some((row) => row.includes('Matrícula'))).toBe(true);
  });

  it('sin el rol se ve el catálogo, pero no se puede cambiar', async () => {
    await render(['ACCOUNTANT']);
    expect(conceptRows()).toHaveLength(3);
    expect(el.querySelector('[data-row-menu]')).toBeNull();
    expect(text(el)).not.toContain('Nuevo concepto');
  });

  it('avisa cuando no hay conceptos para ver', async () => {
    await render(['ADMIN'], [COLONIA]);
    expect(text(el)).toContain('Todavía no hay conceptos de este tipo');
    await openTab('Esporádicos');
    expect(text(el)).toContain('No hay conceptos activos');
  });
});
