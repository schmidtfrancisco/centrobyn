import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { formatDate, todayIso } from '../../shared/format/date';
import { BillableConcept } from '../billable-concepts/billable-concepts.service';
import { DisciplineGroupListItem } from '../discipline-groups/discipline-groups.service';
import { MemberListItem, MemberProfile } from '../members/members.service';
import { EnrollmentFormDialog } from './enrollment-form-dialog';
import { CreatedEnrollment, EnrollmentWarning } from './enrollments.service';
import { MEMBER_SEARCH_DELAY_MS } from './member-picker';

const VOLLEY = {
  id: 4,
  name: 'Vóley',
  icon: 'tabler:ball-volleyball',
  colorHex: '#7E22CE',
  isActive: true,
};

function group(overrides: Partial<DisciplineGroupListItem> = {}): DisciplineGroupListItem {
  return {
    id: 7,
    name: 'Sub-14',
    discipline: VOLLEY,
    minAge: null,
    maxAge: null,
    gender: null,
    capacity: 10,
    activeEnrollments: 8,
    isActive: true,
    headTeacher: null,
    ...overrides,
  };
}

const SENIORS = group({
  id: 9,
  name: 'Mayores',
  discipline: { ...VOLLEY, id: 5, name: 'Natación', icon: 'tabler:swimming' },
});

function member(birthDate: string | null = '2012-05-10'): MemberProfile {
  return {
    id: 5,
    memberNumber: 1204,
    status: 'ACTIVE',
    joinedOn: '2020-01-01',
    leftOn: null,
    isMinor: true,
    person: {
      id: 50,
      firstName: 'Rodrigo',
      lastName: 'Sosa',
      documentType: 'DNI',
      documentNumber: '45118740',
      birthDate,
      email: null,
      phone: null,
      address: null,
    },
    category: { id: 2, name: 'Cadete', isActive: true },
    familyGroup: null,
  };
}

function listItem(id: number, firstName: string, status: 'ACTIVE' | 'INACTIVE' = 'ACTIVE') {
  return {
    id,
    memberNumber: 1000 + id,
    firstName,
    lastName: 'Peralta',
    documentType: 'DNI',
    documentNumber: '47006812',
    category: { id: 2, name: 'Cadete', isActive: true },
    status,
  } satisfies MemberListItem;
}

function concept(id: number, name: string | null, currentPrice: number | null): BillableConcept {
  return {
    id,
    chargeType: 'ACTIVITY',
    code: null,
    name,
    fullName: '',
    isDefault: name === null,
    isActive: true,
    group: null,
    category: null,
    account: null,
    currentPrice,
    isApplicable: false,
  };
}

const GENERAL = concept(1, null, 8500);
const HALF = concept(2, 'Medio mes', 4250);
const CADET = { ...concept(3, 'Cadete', 5100), isApplicable: true };
const OLD = { ...concept(4, 'Vieja', 100), isActive: false };
const FEES = [GENERAL, HALF, CADET, OLD];

function created(warnings: EnrollmentWarning[] = []): CreatedEnrollment {
  return {
    id: 77,
    enrolledOn: '2026-09-14',
    endedOn: null,
    isActive: true,
    member: { id: 5, memberNumber: 1204, firstName: 'Rodrigo', lastName: 'Sosa' },
    group: { id: 7, name: 'Sub-14', discipline: { id: 4, name: 'Vóley' } },
    concept: null,
    warnings,
  };
}

describe('EnrollmentFormDialog', () => {
  let fixture: ComponentFixture<EnrollmentFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let events: string[];

  async function open(inputs: Record<string, unknown>): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: '**', children: [] }]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(EnrollmentFormDialog);
    for (const [name, value] of Object.entries(inputs)) {
      fixture.componentRef.setInput(name, value);
    }
    events = [];
    fixture.componentInstance.enrolled.subscribe(() => events.push('enrolled'));
    fixture.componentInstance.closed.subscribe(() => events.push('closed'));
    el = fixture.nativeElement as HTMLElement;
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const clean = (element: Element | null | undefined) =>
    element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const all = (selector: string) => Array.from(el.querySelectorAll<HTMLElement>(selector));
  const byId = (id: string) => el.querySelector<HTMLElement>(`[data-testid="${id}"]`);
  const button = (label: string) => all('button').find((b) => clean(b) === label);
  const confirm = () => el.querySelector<HTMLButtonElement>('button[type="submit"]')!;
  const feeButton = () => el.querySelector<HTMLButtonElement>('#in-tarifa')!;
  const dateInput = () => el.querySelector<HTMLInputElement>('#in-fecha')!;
  const notices = () => all('[data-testid="notice"]').map(clean);
  const alert = () => clean(el.querySelector('[role="alert"]'));

  async function click(element: HTMLElement | undefined): Promise<void> {
    element!.click();
    await settle();
  }

  async function type(input: HTMLInputElement, value: string): Promise<void> {
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await settle();
  }

  function expectFees(groupId: number, memberId: number | null): TestRequest {
    return http.expectOne(
      (r) =>
        r.url === '/api/billable-concepts' &&
        r.params.get('disciplineGroupId') === String(groupId) &&
        r.params.get('memberId') === (memberId === null ? null : String(memberId)),
    );
  }

  /** Desde la ficha del socio, con los grupos cargados. */
  async function fromMember(groups = [group(), SENIORS], profile = member()): Promise<void> {
    await open({ member: profile });
    const request = http.expectOne('/api/discipline-groups');
    request.flush(groups);
    await settle();
  }

  async function pickGroup(fees: BillableConcept[] = FEES): Promise<void> {
    await click(el.querySelector<HTMLElement>('[aria-label="Seleccionar Vóley — Sub-14"]')!);
    expectFees(7, 5).flush(fees);
    await settle();
  }

  async function pickFee(label: string): Promise<void> {
    await click(feeButton());
    await click(all('[role="option"]').find((o) => clean(o).startsWith(label)));
  }

  /** Confirma y devuelve el pedido de alta. */
  async function submit(): Promise<TestRequest> {
    await click(confirm());
    return http.expectOne({ method: 'POST', url: '/api/enrollments' });
  }

  async function reject(status: number, code: string, details?: unknown): Promise<void> {
    const request = await submit();
    request.flush({ status, title: '', code, details }, { status, statusText: code });
    await settle();
  }

  describe('desde la ficha del socio', () => {
    it('trae el socio fijo y la fecha de hoy, y no confirma sin grupo', async () => {
      await fromMember();
      expect(clean(byId('fixed-member'))).toContain('Sosa, Rodrigo');
      expect(clean(byId('fixed-member'))).toContain('N° 1204');
      expect(button('Cambiar')).toBeUndefined();
      expect(dateInput().value).toBe(formatDate(todayIso()));
      expect(confirm().disabled).toBe(true);
      expect(feeButton().disabled).toBe(true);
    });

    it('busca grupos por nombre o disciplina, sin importar tildes', async () => {
      await fromMember();
      const names = () => all('[aria-label="Grupos encontrados"] button').map((b) => b.ariaLabel);
      const search = el.querySelector<HTMLInputElement>('#in-grupo')!;
      expect(names()).toHaveLength(2);
      await type(search, 'voley');
      expect(names()).toEqual(['Seleccionar Vóley — Sub-14']);
      await type(search, 'natacion may');
      expect(names()).toEqual(['Seleccionar Natación — Mayores']);
      await type(search, 'tenis');
      expect(clean(el)).toContain('No se encontraron grupos activos');
    });

    it('inscribe sin tarifa fija, avisa y se cierra', async () => {
      await fromMember();
      await pickGroup();
      expect(notices()).toEqual([]);
      await type(dateInput(), '14/09/2026');
      const request = await submit();
      expect(request.request.body).toEqual({
        memberId: 5,
        disciplineGroupId: 7,
        enrolledOn: '2026-09-14',
        conceptId: null,
      });
      request.flush(created());
      await settle();
      expect(events).toEqual(['enrolled', 'closed']);
    });

    it('ofrece las tarifas activas con su precio y señala la que corresponde', async () => {
      await fromMember();
      await pickGroup([...FEES, concept(6, 'Sin cargar', null)]);
      await click(feeButton());
      expect(all('[role="option"]').map(clean)).toEqual([
        'Sin seleccionar — se aplica automáticamente',
        'General $8.500',
        'Medio mes $4.250',
        'Cadete (la que correspondería)$5.100',
        'Sin cargar Sin precio',
      ]);
    });

    it('manda la tarifa elegida', async () => {
      await fromMember();
      await pickGroup();
      await pickFee('Medio mes');
      expect(clean(feeButton())).toBe('Medio mes$4.250');
      expect(((await submit()).request.body as { conceptId: number }).conceptId).toBe(2);
    });

    it('al cambiar de grupo olvida la tarifa', async () => {
      await fromMember();
      await pickGroup();
      await pickFee('Medio mes');
      await click(button('Cambiar'));
      http.expectOne('/api/discipline-groups').flush([group()]);
      await settle();
      await pickGroup();
      expect(clean(feeButton())).toContain('Sin seleccionar');
    });

    it('avisa antes de confirmar el cupo completo y la edad fuera de rango', async () => {
      await fromMember([group({ capacity: 12, activeEnrollments: 12, minAge: 18, maxAge: 30 })]);
      await pickGroup();
      await type(dateInput(), '09/05/2026');
      expect(notices()).toEqual([
        'Este grupo ya alcanzó su cupo (12/12). Se anotará igual y quedará excedido.',
        'La edad del socio (13 años) está fuera del rango del grupo (18 a 30 años).',
      ]);
      await type(dateInput(), '10/05/2026');
      expect(notices()[1]).toContain('(14 años)');
      expect(confirm().disabled).toBe(false);
    });

    it('sin fecha de nacimiento no avisa la edad', async () => {
      await fromMember([group({ minAge: 18 })], member(null));
      await pickGroup();
      expect(notices()).toEqual([]);
    });

    it('avisa si la tarifa que se aplicaría no tiene precio, o si no hay ninguna', async () => {
      await fromMember();
      await pickGroup([GENERAL, { ...CADET, currentPrice: null }]);
      expect(notices()).toEqual([
        'La tarifa Cadete no tiene precio vigente: no se le va a poder facturar hasta que se cargue el precio.',
      ]);
      await pickFee('General');
      expect(notices()).toEqual([]);
      await click(button('Cambiar'));
      http.expectOne('/api/discipline-groups').flush([group()]);
      await settle();
      await pickGroup([]);
      expect(notices()[0]).toContain('El grupo no tiene ninguna tarifa para este socio');
    });

    it('si se guardó con avisos, los muestra antes de cerrarse', async () => {
      await fromMember();
      await pickGroup();
      (await submit()).flush(
        created([
          { code: 'CAPACITY_EXCEEDED', details: { capacity: 10, activeEnrollments: 11 } },
          { code: 'AGE_OUT_OF_RANGE', details: { age: 14, minAge: 18, maxAge: null } },
          { code: 'NO_CURRENT_PRICE', details: { concept: { id: 1, name: null } } },
        ]),
      );
      await settle();
      expect(events).toEqual(['enrolled']);
      expect(clean(el)).toContain('La inscripción de Sosa, Rodrigo a Vóley — Sub-14');
      expect(all('[data-testid="result-warning"]').map(clean)).toEqual([
        'El grupo quedó excedido: 11 inscriptos para un cupo de 10.',
        'La edad del socio (14 años) está fuera del rango del grupo (18 años en adelante).',
        'La tarifa General no tiene precio vigente: no se le va a poder facturar hasta que se cargue el precio.',
      ]);
      await click(button('Cerrar'));
      expect(events).toEqual(['enrolled', 'closed']);
    });

    it.each([
      ['', 'Ingresá la fecha de inscripción.'],
      ['31/02/2026', 'Ingresá una fecha válida (DD/MM/AAAA).'],
      ['01/01/2999', 'La fecha no puede ser posterior a hoy.'],
    ])('con la fecha «%s» no manda nada', async (date, message) => {
      await fromMember();
      await pickGroup();
      await type(dateInput(), date);
      await click(confirm());
      expect(alert() || clean(el.querySelector('#in-fecha-error'))).toContain(message);
      expect(dateInput().getAttribute('aria-invalid')).toBe('true');
    });

    it.each([
      ['FUTURE_ENROLLMENT_DATE', undefined, 'La fecha no puede ser posterior a hoy.'],
      ['BEFORE_MEMBER_JOINED', { joinedOn: '2020-01-01' }, 'Es socio desde el 01/01/2020'],
      [
        'ENROLLMENT_OVERLAP',
        { enrolledOn: '2025-03-01', endedOn: '2025-11-30' },
        'Se superpone con su inscripción del 01/03/2025 al 30/11/2025.',
      ],
    ])('%s se muestra en la fecha', async (code, details, message) => {
      await fromMember();
      await pickGroup();
      await reject(409, code, details);
      expect(clean(el.querySelector('#in-fecha-error'))).toContain(message);
      expect(events).toEqual([]);
    });

    it.each([
      [
        'ALREADY_ENROLLED',
        { enrolledOn: '2026-03-14', endedOn: null },
        'El socio ya está anotado en este grupo desde el 14/03/2026.',
      ],
      [
        'ALREADY_ENROLLED',
        { enrolledOn: '2026-03-14', endedOn: '2099-12-31' },
        'desde el 14/03/2026, con la baja programada para el 31/12/2099.',
      ],
      ['MEMBER_INACTIVE', undefined, 'primero hay que reactivarlo'],
      ['GROUP_INACTIVE', { reason: 'GROUP' }, 'El grupo está desactivado'],
      ['GROUP_INACTIVE', { reason: 'DISCIPLINE' }, 'La disciplina del grupo está desactivada'],
      ['OTRO', undefined, 'No pudimos guardar la inscripción'],
    ])('%s se informa arriba del formulario', async (code, details, message) => {
      await fromMember();
      await pickGroup();
      await reject(409, code, details);
      expect(alert()).toContain(message);
      expect(confirm().disabled).toBe(false);
    });

    it('con la tarifa desactivada vuelve a pedirlas y no confirma hasta elegir de nuevo', async () => {
      await fromMember();
      await pickGroup();
      await pickFee('Medio mes');
      await reject(409, 'CONCEPT_INACTIVE');
      expectFees(7, 5).flush([GENERAL, CADET]);
      await settle();
      expect(clean(el.querySelector('#in-tarifa-error'))).toBe(
        'La tarifa elegida ya no está disponible. Volvé a seleccionar.',
      );
      expect(confirm().disabled).toBe(true);
      await pickFee('Sin seleccionar');
      expect(el.querySelector('#in-tarifa-error')).toBeNull();
      expect(confirm().disabled).toBe(false);
    });
  });

  describe('desde la ficha del grupo', () => {
    async function fromGroup(data = group()): Promise<void> {
      await open({ group: data });
      expectFees(7, null).flush(FEES.map((fee) => ({ ...fee, isApplicable: undefined })));
      await settle();
    }

    async function search(text: string): Promise<void> {
      await type(el.querySelector<HTMLInputElement>('#in-socio')!, text);
      await new Promise((resolve) => setTimeout(resolve, MEMBER_SEARCH_DELAY_MS + 20));
      const items = [listItem(1, 'Ana'), listItem(2, 'Ignacio', 'INACTIVE'), listItem(3, 'Juana')];
      const request = http.expectOne((r) => r.url === '/api/members');
      expect(request.request.params.get('search')).toBe(text);
      expect(request.request.params.get('status')).toBe('ALL');
      request.flush({ items, page: 0, size: 25, total: 3 });
      http.expectOne('/api/discipline-groups/7/enrollments').flush([
        {
          id: 30,
          enrolledOn: '2026-03-14',
          endedOn: '2099-12-31',
          isActive: true,
          member: { id: 1, memberNumber: 1001, firstName: 'Ana', lastName: 'Peralta' },
        },
      ]);
      await settle();
    }

    it('trae el grupo fijo, sin señalar tarifa hasta elegir el socio', async () => {
      await fromGroup();
      expect(clean(byId('fixed-group'))).toContain('Vóley — Sub-14');
      expect(button('Cambiar')).toBeUndefined();
      expect(confirm().disabled).toBe(true);
      expect(notices()).toEqual([]);
      await click(feeButton());
      expect(clean(el)).not.toContain('la que correspondería');
    });

    it('solo deja elegir socios activos que no estén ya inscriptos', async () => {
      await fromGroup();
      await search('peralta');
      const rows = all('[aria-label="Socios encontrados"] > li');
      expect(clean(rows[0])).toContain('Ya inscripto');
      expect(clean(rows[1])).toContain('Ya está dado de baja');
      expect(rows.map((row) => row.querySelector('button') !== null)).toEqual([false, false, true]);
      expect(clean(rows[2])).toContain('DNI 47.006.812 · N° 1003');
    });

    it('con el socio elegido señala su tarifa, avisa la edad e inscribe', async () => {
      await fromGroup(group({ minAge: 18 }));
      await search('juana');
      await click(el.querySelector<HTMLElement>('[aria-label="Seleccionar a Peralta, Juana"]')!);
      expectFees(7, 3).flush(FEES);
      http.expectOne('/api/members/3').flush({ ...member('2015-01-01'), id: 3 });
      await settle();
      expect(clean(byId('chosen-member'))).toContain('Peralta, Juana');
      expect(notices()[0]).toContain('está fuera del rango del grupo (18 años en adelante)');
      await click(feeButton());
      expect(clean(el)).toContain('Cadete (la que correspondería)');
      const request = await submit();
      expect(request.request.body).toMatchObject({ memberId: 3, disciplineGroupId: 7 });
      request.flush(created());
      await settle();
      expect(events).toEqual(['enrolled', 'closed']);
    });
  });
});
