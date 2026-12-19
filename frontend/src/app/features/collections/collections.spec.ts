import { Component, Type, signal } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { DisciplineGroup } from '../discipline-groups/discipline-groups.service';
import { currentMonth, monthLabel } from './collections-list';
import { CollectedCharge, GroupCollections, TeacherCollections } from './collections.service';
import { GroupCollectionsTab } from './group-collections';
import { TeacherCollectionsTab } from './teacher-collections';

const VOLLEY = {
  id: 1,
  name: 'Sub-14 masculino',
  discipline: { id: 3, name: 'Vóley' },
  role: 'HEAD' as const,
};
const SWIMMING = {
  id: 2,
  name: 'Pre-competitivo',
  discipline: { id: 4, name: 'Natación' },
  role: 'ASSISTANT' as const,
};

const item = (
  chargeId: number,
  lastName: string,
  paidOn: string,
  month: number,
): CollectedCharge => ({
  chargeId,
  paidOn,
  amount: 11500,
  period: { year: 2026, month },
  member: { id: chargeId, firstName: 'Ana', lastName },
});

const ITEMS = [
  item(1, 'Benítez', '2026-09-02', 9),
  item(2, 'Luna', '2026-09-05', 8),
  item(3, 'Acuña', '2026-09-12', 10),
];

function ofTeacher(groups = [VOLLEY, SWIMMING] as (typeof VOLLEY | typeof SWIMMING)[]) {
  const listed = groups.map(({ role, ...group }) => {
    const items = group.id === VOLLEY.id ? ITEMS : [];
    return { group, role, count: items.length, totalAmount: items.length * 11500, items };
  });
  return {
    month: currentMonth(),
    totalAmount: 34500,
    teacherGroups: [VOLLEY, SWIMMING],
    groups: listed,
  } satisfies TeacherCollections;
}

@Component({
  imports: [TeacherCollectionsTab],
  template: `<app-teacher-collections [teacherId]="5" (current)="current.set($event)" />`,
})
class TeacherHost {
  readonly current = signal<TeacherCollections | null>(null);
}

@Component({
  imports: [GroupCollectionsTab],
  template: `<app-group-collections [group]="group" />`,
})
class GroupHost {
  readonly group = {
    id: 2,
    name: 'Pre-competitivo',
    discipline: { id: 4, name: 'Natación', icon: 'tabler:swimming', colorHex: '#17B7D1' },
  } as DisciplineGroup;
}

describe('Cobros por grupo (US-103)', () => {
  const MONTH = currentMonth();
  const TEACHER_URL = '/api/teachers/5/collections';
  const GROUP_URL = '/api/discipline-groups/2/collections';
  let fixture: ComponentFixture<unknown>;
  let http: HttpTestingController;
  let downloads: string[];

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  async function open(host: Type<unknown>): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(host);
    document.body.append(fixture.nativeElement);
    await settle();
  }

  async function openTeacher(data: TeacherCollections = ofTeacher()): Promise<void> {
    await open(TeacherHost);
    http
      .expectOne('/api/disciplines')
      .flush([{ id: 3, name: 'Vóley', icon: 'tabler:ball-volleyball', colorHex: '#E8145F' }]);
    await flush(`${TEACHER_URL}?month=${MONTH}`, data);
  }

  async function flush(url: string, data: object): Promise<void> {
    http.expectOne(url).flush(data);
    await settle();
  }

  async function fail(request: TestRequest, status: number, code: string): Promise<void> {
    const body = { status, title: '', code };
    request.flush(
      request.request.responseType === 'blob' ? new Blob([JSON.stringify(body)]) : body,
      { status, statusText: code },
    );
    await settle();
    await settle();
  }

  async function flushFile(url: string, name: string): Promise<void> {
    http.expectOne(url).flush(new Blob(['x']), {
      headers: { 'Content-Disposition': `attachment; filename="${name}"` },
    });
    await settle();
  }

  const clean = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const el = () => fixture.nativeElement as HTMLElement;
  const cards = () => Array.from(el().querySelectorAll('app-collection-card'));
  const rows = (card: Element) =>
    Array.from(card.querySelectorAll('[role="row"]'))
      .slice(1)
      .map((row) => Array.from(row.querySelectorAll('[role="cell"]')).map(clean));
  const button = (label: string) =>
    Array.from(el().querySelectorAll('button')).find((b) => clean(b).startsWith(label))!;

  async function click(label: string): Promise<void> {
    button(label).click();
    await settle();
  }

  beforeEach(() => {
    downloads = [];
    URL.createObjectURL = () => 'blob:x';
    URL.revokeObjectURL = () => undefined;
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      downloads.push(this.download);
    });
  });

  afterEach(() => {
    http.verify();
    fixture.nativeElement.remove();
    vi.restoreAllMocks();
  });

  it('abre en el mes en curso, con un listado por grupo y su total', async () => {
    await openTeacher();
    expect(button(monthLabel(MONTH))).toBeTruthy();
    expect(button('Todos los grupos (2)')).toBeTruthy();
    expect(cards()).toHaveLength(2);
    expect(clean(cards()[0])).toContain('Sub-14 masculino');
    expect(clean(cards()[0])).toContain('Titular');
    expect(clean(cards()[0])).toContain('3 cobros');
    expect(clean(cards()[0])).toContain('Total $34.500');
    expect(rows(cards()[0])).toEqual([
      ['Benítez, Ana', '02/09/2026', '09/2026', '$11.500'],
      ['Luna, Ana', '05/09/2026', '08/2026 · Atrasada', '$11.500'],
      ['Acuña, Ana', '12/09/2026', '10/2026 · Adelantada', '$11.500'],
    ]);
    expect(clean(cards()[1])).toContain('Ayudante');
    expect(clean(cards()[1])).toContain('0 cobros');
    expect(clean(cards()[1])).toContain('Sin cobros en este mes.');
    expect((fixture.componentInstance as TeacherHost).current()?.totalAmount).toBe(34500);
  });

  it('elegir otro mes pide los cobros de ese mes', async () => {
    await openTeacher();
    await click(monthLabel(MONTH));
    const options = Array.from(el().querySelectorAll<HTMLElement>('[role="option"]'));
    expect(clean(options[0])).toBe(monthLabel(MONTH));
    const label = clean(options[14]);
    options[14].click();
    await settle();
    expect(cards()).toHaveLength(0);
    const request = http.expectOne((r) => r.url === TEACHER_URL);
    const month = request.request.params.get('month')!;
    expect(monthLabel(month)).toBe(label);
    request.flush({ ...ofTeacher(), month });
    await settle();
    expect(button(label)).toBeTruthy();
    expect(cards()).toHaveLength(2);
  });

  it('se eligen los grupos; sin ninguno no se pide ni se exporta nada', async () => {
    await openTeacher();
    await click('Todos los grupos (2)');
    await click('Pre-competitivo');
    await flush(`${TEACHER_URL}?month=${MONTH}&groupIds=1`, ofTeacher([VOLLEY]));
    expect(button('1 de 2 grupos')).toBeTruthy();
    expect(cards()).toHaveLength(1);

    await click('Sub-14 masculino');
    expect(button('Ningún grupo')).toBeTruthy();
    expect(clean(el())).toContain('Elegí al menos un grupo');
    expect(button('Exportar').disabled).toBe(true);

    await click('Pre-competitivo');
    await flush(`${TEACHER_URL}?month=${MONTH}&groupIds=2`, ofTeacher([SWIMMING]));
    await click('Sub-14 masculino');
    await flush(`${TEACHER_URL}?month=${MONTH}`, ofTeacher());
    expect(button('Todos los grupos (2)')).toBeTruthy();
  });

  it('exporta lo elegido y deja la pantalla igual que el archivo', async () => {
    await openTeacher();
    await click('Todos los grupos (2)');
    await click('Pre-competitivo');
    await flush(`${TEACHER_URL}?month=${MONTH}&groupIds=1`, ofTeacher([VOLLEY]));
    await click('Exportar');
    expect(button('Generando Excel').disabled).toBe(true);
    await flushFile(`${TEACHER_URL}/export?month=${MONTH}&groupIds=1`, `cobros-${MONTH}.xlsx`);
    expect(downloads).toEqual([`cobros-${MONTH}.xlsx`]);
    // Mientras tanto se anuló un pago.
    const updated = ofTeacher([VOLLEY]);
    updated.groups[0] = { ...updated.groups[0], count: 1, items: ITEMS.slice(0, 1) };
    await flush(`${TEACHER_URL}?month=${MONTH}&groupIds=1`, updated);
    expect(rows(cards()[0])).toHaveLength(1);
    expect(button('Exportar').disabled).toBe(false);
  });

  it('si la exportación falla, lo avisa y deja volver a intentar', async () => {
    await openTeacher();
    await click('Exportar');
    await fail(http.expectOne(`${TEACHER_URL}/export?month=${MONTH}`), 500, 'INTERNAL');
    expect(clean(el().querySelector('[role="alert"]'))).toContain('No se pudo generar el Excel');
    expect(downloads).toEqual([]);
    expect(cards()).toHaveLength(2);
    expect(button('Exportar').disabled).toBe(false);
  });

  it('si dejó de dar un grupo elegido, vuelve a los que da hoy', async () => {
    await openTeacher();
    await click('Todos los grupos (2)');
    await click('Pre-competitivo');
    await fail(http.expectOne(`${TEACHER_URL}?month=${MONTH}&groupIds=1`), 400, 'VALIDATION_ERROR');
    await flush(`${TEACHER_URL}?month=${MONTH}`, {
      ...ofTeacher([SWIMMING]),
      teacherGroups: [SWIMMING],
    });
    expect(button('Todos los grupos (1)')).toBeTruthy();
    expect(cards()).toHaveLength(1);
  });

  it('un profesor sin grupos no tiene nada que exportar', async () => {
    await openTeacher({ month: MONTH, totalAmount: 0, teacherGroups: [], groups: [] });
    expect(clean(el())).toContain('El profesor hoy no da ningún grupo.');
    expect(button('Sin grupos').disabled).toBe(true);
    expect(button('Exportar').disabled).toBe(true);
  });

  it('si falla la carga, deja reintentar; sin permiso, lo dice', async () => {
    await open(GroupHost);
    await fail(http.expectOne(`${GROUP_URL}?month=${MONTH}`), 500, 'INTERNAL');
    await click('Reintentar');
    await fail(http.expectOne(`${GROUP_URL}?month=${MONTH}`), 403, 'FORBIDDEN');
    expect(clean(el())).toContain('No tenés acceso a los cobros');
    expect(button('Exportar')).toBeUndefined();
  });

  const ofGroup = (teachers: GroupCollections['teachers']): GroupCollections => ({
    month: MONTH,
    group: { id: 2, name: 'Pre-competitivo', discipline: { id: 4, name: 'Natación' } },
    teachers,
    count: 1,
    totalAmount: 11500,
    items: ITEMS.slice(0, 1),
  });

  it('desde el grupo muestra sus cobros y los profesores que lo dan hoy, y los exporta', async () => {
    await open(GroupHost);
    await flush(
      `${GROUP_URL}?month=${MONTH}`,
      ofGroup([
        { id: 1, firstName: 'Hernán', lastName: 'Costa', role: 'HEAD' },
        { id: 5, firstName: 'Mariano', lastName: 'Villalba', role: 'ASSISTANT' },
      ]),
    );
    const text = clean(el()).replace(/\s/g, '');
    expect(text).toContain('Profesores');
    expect(text).toContain('Costa,HernánTitular·Villalba,MarianoAyudante');
    expect(clean(cards()[0])).toContain('1 cobro·');
    await click('Exportar');
    await flushFile(`${GROUP_URL}/export?month=${MONTH}`, `cobros-${MONTH}.xlsx`);
    expect(downloads).toEqual([`cobros-${MONTH}.xlsx`]);
    await flush(`${GROUP_URL}?month=${MONTH}`, ofGroup([]));
    expect(clean(el())).toContain('Sin profesor asignado');
  });
});
