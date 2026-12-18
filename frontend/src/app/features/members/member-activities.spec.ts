import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { MemberActivities } from './member-activities';
import { MemberEnrollment } from './member-enrollments.service';
import { MemberProfile } from './members.service';

const URL = '/api/members/5/enrollments';

function member(overrides: Partial<MemberProfile> = {}): MemberProfile {
  return {
    id: 5,
    memberNumber: 1078,
    status: 'ACTIVE',
    joinedOn: '2020-03-01',
    leftOn: null,
    isMinor: false,
    person: {
      id: 50,
      firstName: 'Rodrigo Emanuel',
      lastName: 'Sosa Bianchi',
      documentType: 'DNI',
      documentNumber: '48312905',
      birthDate: '2000-05-05',
      email: null,
      phone: null,
      address: null,
    },
    category: { id: 1, name: 'Activo mayor', isActive: true },
    familyGroup: null,
    ...overrides,
  };
}

const VOLLEY = { id: 1, name: 'Vóley', icon: 'tabler:ball-volleyball', colorHex: '#E8145F' };
const SWIMMING = { id: 2, name: 'Natación', icon: 'tabler:swimming', colorHex: '#17B7D1' };
const FOOTBALL = { id: 3, name: 'Fútbol', icon: 'tabler:ball-football', colorHex: '#15803D' };

function enrollment(
  id: number,
  groupId: number,
  groupName: string,
  discipline: MemberEnrollment['group']['discipline'],
  enrolledOn: string,
  endedOn: string | null = null,
): MemberEnrollment {
  return {
    id,
    enrolledOn,
    endedOn,
    isActive: endedOn === null,
    group: { id: groupId, name: groupName, discipline },
  };
}

const SWIMMING_YOUTH = enrollment(12, 21, 'Escuela juvenil', SWIMMING, '2025-08-12');
const VOLLEY_CADETS = enrollment(11, 20, 'Cadetes B', VOLLEY, '2024-03-05');
const FOOTBALL_SECOND = enrollment(14, 30, 'Primera local', FOOTBALL, '2025-03-01', '2026-05-31');
const FOOTBALL_FIRST = enrollment(13, 30, 'Primera local', FOOTBALL, '2023-03-01', '2024-11-30');

describe('MemberActivities', () => {
  let fixture: ComponentFixture<MemberActivities>;
  let http: HttpTestingController;
  let el: HTMLElement;

  async function render(enrollments: MemberEnrollment[], profile = member()): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: '**', children: [] }]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MemberActivities);
    fixture.componentRef.setInput('member', profile);
    el = fixture.nativeElement as HTMLElement;
    await settle();
    http.expectOne(URL).flush(enrollments);
    await settle();
  }

  afterEach(() => http.verify());

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  const clean = (node: Element | null) => node?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const button = (label: string, root: ParentNode = el) =>
    Array.from(root.querySelectorAll<HTMLButtonElement>('button')).find((b) => clean(b) === label);
  const toggle = () => el.querySelector<HTMLButtonElement>('[role="switch"]')!;
  const list = (label: string) => el.querySelector(`ul[aria-label="${label}"]`);
  const rows = (label: string) =>
    Array.from(list(label)?.querySelectorAll<HTMLElement>(':scope > li') ?? []).map((row) =>
      clean(row).replace(/ ···$/, ''),
    );
  const dialog = () => el.querySelector('[role="dialog"]');

  async function showClosed(enrollments: MemberEnrollment[]): Promise<void> {
    toggle().click();
    await settle();
    const request = http.expectOne((r) => r.url === URL);
    expect(request.request.params.get('includeClosed')).toBe('true');
    request.flush(enrollments);
    await settle();
  }

  async function openMenu(row: number, listLabel = 'Inscripciones vigentes'): Promise<HTMLElement> {
    list(listLabel)!.querySelectorAll<HTMLButtonElement>('[aria-haspopup="menu"]')[row].click();
    await settle();
    return el.querySelector<HTMLElement>('[role="menu"]')!;
  }
  const menuItems = (menu: HTMLElement) =>
    Array.from(menu.querySelectorAll('[role="menuitem"]')).map(clean);

  it('muestra cada grupo vigente con su disciplina y desde cuándo, sin pedir las cerradas', async () => {
    await render([SWIMMING_YOUTH, VOLLEY_CADETS]);
    expect(http.match(URL)).toHaveLength(0);
    expect(rows('Inscripciones vigentes')).toEqual([
      'Escuela juvenil Natación Desde 12/08/2025',
      'Cadetes B Vóley Desde 05/03/2024',
    ]);
    expect(list('Inscripciones cerradas')).toBeNull();
    const icon = list('Inscripciones vigentes')!.querySelector<HTMLElement>('app-discipline-icon')!;
    expect(icon.style.color).toBe('rgb(23, 183, 209)');
  });

  it('a un socio sin actividades le indica que no participa de ninguna', async () => {
    await render([]);
    const empty = el.querySelector('[data-testid="no-activities"]')!;
    expect(clean(empty.querySelector('div'))).toBe('Sin inscripciones activas');
    expect(clean(empty.querySelector('p'))).toBe(
      'Inscribí al socio a una actividad para que aparezca acá.',
    );
    expect(button('Inscribir a una actividad')).toBeTruthy();
  });

  it('al pedir las cerradas, las muestra después de las vigentes, marcadas y con su fecha de cierre', async () => {
    await render([VOLLEY_CADETS]);
    await showClosed([VOLLEY_CADETS, FOOTBALL_SECOND]);
    expect(toggle().getAttribute('aria-checked')).toBe('true');
    expect(rows('Inscripciones vigentes')).toEqual(['Cadetes B Vóley Desde 05/03/2024']);
    expect(rows('Inscripciones cerradas')).toEqual([
      'Primera local Cerrada Fútbol 01/03/2025 – 31/05/2026',
    ]);
    const lists = Array.from(el.querySelectorAll('ul[aria-label]')).map((ul) =>
      ul.getAttribute('aria-label'),
    );
    expect(lists).toEqual(['Inscripciones vigentes', 'Inscripciones cerradas']);
  });

  it('un grupo que dejó y retomó aparece una vez por inscripción, la más reciente arriba', async () => {
    const back = enrollment(15, 30, 'Primera local', FOOTBALL, '2026-09-01');
    await render([back]);
    await showClosed([back, FOOTBALL_SECOND, FOOTBALL_FIRST]);
    expect(rows('Inscripciones vigentes')).toEqual(['Primera local Fútbol Desde 01/09/2026']);
    expect(rows('Inscripciones cerradas')).toEqual([
      'Primera local Cerrada Fútbol 01/03/2025 – 31/05/2026',
      'Primera local Cerrada Fútbol 01/03/2023 – 30/11/2024',
    ]);
  });

  it('sin vigentes, con las cerradas a la vista, indica igual que no tiene activas', async () => {
    await render([]);
    await showClosed([FOOTBALL_SECOND]);
    expect(clean(el.querySelector('[data-testid="no-activities"]'))).toContain(
      'Sin inscripciones activas',
    );
    expect(rows('Inscripciones cerradas')).toHaveLength(1);
  });

  it('avisa si no tiene inscripciones cerradas', async () => {
    await render([VOLLEY_CADETS]);
    await showClosed([VOLLEY_CADETS]);
    expect(clean(el.querySelector('[data-testid="no-closed"]'))).toBe(
      'No tiene inscripciones cerradas.',
    );
  });

  it('al ocultar las cerradas vuelve a pedir solo las vigentes', async () => {
    await render([VOLLEY_CADETS]);
    await showClosed([VOLLEY_CADETS, FOOTBALL_SECOND]);
    toggle().click();
    await settle();
    const request = http.expectOne(URL);
    expect(request.request.params.has('includeClosed')).toBe(false);
    request.flush([VOLLEY_CADETS]);
    await settle();
    expect(list('Inscripciones cerradas')).toBeNull();
  });

  it('cada vigente ofrece ir al grupo, modificar la tarifa y darla de baja, la baja al final', async () => {
    await render([VOLLEY_CADETS]);
    const menu = await openMenu(0);
    expect(menuItems(menu)).toEqual([
      'Ir a la ficha del grupo',
      'Modificar tarifa asociada',
      'Dar de baja la inscripción',
    ]);
    expect(menu.querySelector('[role="separator"]')).not.toBeNull();
  });

  it('una cerrada no ofrece darla de baja ni cambiar su tarifa', async () => {
    await render([VOLLEY_CADETS]);
    await showClosed([VOLLEY_CADETS, FOOTBALL_SECOND]);
    const menu = await openMenu(0, 'Inscripciones cerradas');
    expect(menuItems(menu)).toEqual(['Ir a la ficha del grupo']);
  });

  it('ir a la ficha del grupo lleva al grupo de esa inscripción', async () => {
    await render([VOLLEY_CADETS]);
    const menu = await openMenu(0);
    const link = menu.querySelector<HTMLAnchorElement>('a[role="menuitem"]')!;
    expect(link.getAttribute('href')).toBe('/grupos/20');
    link.click();
    await settle();
    expect(TestBed.inject(Router).url).toBe('/grupos/20');
  });

  it('dar de baja abre la baja con esa inscripción cargada', async () => {
    await render([SWIMMING_YOUTH, VOLLEY_CADETS]);
    button('Dar de baja la inscripción', await openMenu(1))!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Dar de baja la inscripción');
    expect(clean(dialog())).toContain('Sosa Bianchi, Rodrigo Emanuel Socio N° 1078');
    expect(clean(dialog())).toContain('Cadetes B');
    expect(clean(dialog())).toContain('Vóley Inscripto desde 05/03/2024');
    expect(el.querySelector('[role="menu"]')).toBeNull();

    button('Cancelar', dialog()!)!.click();
    await settle();
    expect(dialog()).toBeNull();
  });

  it('al darla de baja vuelve a pedir la lista y avisa cuántas quedan', async () => {
    await render([SWIMMING_YOUTH, VOLLEY_CADETS]);
    const counts: number[] = [];
    fixture.componentInstance.activeCount.subscribe((count) => counts.push(count));
    button('Dar de baja la inscripción', await openMenu(1))!.click();
    await settle();
    button('Dar de baja', dialog()!)!.click();
    await settle();
    http.expectOne('/api/enrollments/11/end').flush({});
    await settle();
    http.expectOne(URL).flush([SWIMMING_YOUTH]);
    await settle();
    expect(dialog()).toBeNull();
    expect(rows('Inscripciones vigentes')).toEqual(['Escuela juvenil Natación Desde 12/08/2025']);
    expect(counts).toEqual([1]);
  });

  it('modificar la tarifa abre el cambio con esa inscripción cargada', async () => {
    await render([SWIMMING_YOUTH, VOLLEY_CADETS]);
    button('Modificar tarifa asociada', await openMenu(0))!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Modificar tarifa asociada');
    expect(clean(dialog())).toContain('Escuela juvenil · Natación · Desde 12/08/2025');
  });

  it('inscribir avisa a la ficha, que abre la inscripción con el socio cargado', async () => {
    await render([]);
    let enrolled = 0;
    fixture.componentInstance.enroll.subscribe(() => enrolled++);
    button('Inscribir a una actividad')!.click();
    expect(enrolled).toBe(1);
  });

  it('con un clic afuera o Escape se cierra el menú', async () => {
    await render([VOLLEY_CADETS]);
    await openMenu(0);
    document.body.click();
    await settle();
    expect(el.querySelector('[role="menu"]')).toBeNull();
    await openMenu(0);
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await settle();
    expect(el.querySelector('[role="menu"]')).toBeNull();
  });

  describe('socio dado de baja', () => {
    const inactive = member({ status: 'INACTIVE', leftOn: '2026-06-30' });

    it('no ofrece inscribirlo, y sus actividades quedan de solo lectura', async () => {
      await render([], inactive);
      expect(button('Inscribir a una actividad')).toBeUndefined();
      const empty = el.querySelector('[data-testid="no-activities"]')!;
      expect(clean(empty.querySelector('div'))).toBe('Sin inscripciones activas');
      expect(clean(empty.querySelector('p'))).toBe('No participa de ninguna actividad.');
      await showClosed([FOOTBALL_SECOND]);
      expect(menuItems(await openMenu(0, 'Inscripciones cerradas'))).toEqual([
        'Ir a la ficha del grupo',
      ]);
    });

    it('ni dar de baja ni cambiar la tarifa de una que siga vigente', async () => {
      await render([VOLLEY_CADETS], inactive);
      expect(menuItems(await openMenu(0))).toEqual(['Ir a la ficha del grupo']);
    });
  });

  it('si falla la carga, permite reintentar', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: '**', children: [] }]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MemberActivities);
    fixture.componentRef.setInput('member', member());
    el = fixture.nativeElement as HTMLElement;
    await settle();
    http.expectOne(URL).flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(clean(el)).toContain('No pudimos cargar las actividades del socio.');
    button('Reintentar')!.click();
    await settle();
    http.expectOne(URL).flush([VOLLEY_CADETS]);
    await settle();
    expect(rows('Inscripciones vigentes')).toHaveLength(1);
  });
});
