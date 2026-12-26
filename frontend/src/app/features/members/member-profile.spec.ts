import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { By } from '@angular/platform-browser';
import { RouterTestingHarness } from '@angular/router/testing';
import { ageOn, todayIso } from '../../shared/format/date';
import { EnrollmentFormDialog } from '../enrollments/enrollment-form-dialog';
import { PendingCharge } from './member-charges.service';
import { MemberProfilePage } from './member-profile';
import { MemberAccountStatus, MemberProfile } from './members.service';
import { MemberEnrollment } from './member-enrollments.service';

const PERSON: MemberProfile['person'] = {
  id: 50,
  firstName: 'Marcelo Fabián',
  lastName: 'Sosa',
  documentType: 'DNI',
  documentNumber: '24905771',
  birthDate: '1975-08-12',
  email: 'marcelo.sosa@correo.com.ar',
  phone: '351 415-2280',
  address: 'Belgrano 1447',
};

function profile(overrides: Partial<MemberProfile> = {}): MemberProfile {
  return {
    id: 5,
    memberNumber: 612,
    status: 'ACTIVE',
    joinedOn: '2016-04-03',
    leftOn: null,
    isMinor: false,
    person: PERSON,
    category: { id: 1, name: 'Activo mayor', isActive: true },
    familyGroup: null,
    ...overrides,
  };
}

const INACTIVE = profile({ status: 'INACTIVE', leftOn: '2026-06-30' });
const UP_TO_DATE: MemberAccountStatus = {
  status: 'UP_TO_DATE',
  daysOverdue: 0,
  oldestDueDate: null,
  gracePeriodDays: 10,
};

const GROUP: NonNullable<MemberProfile['familyGroup']> = {
  id: 7,
  name: 'Familia Sosa Bianchi',
  members: [
    {
      id: 9,
      memberNumber: 894,
      firstName: 'Héctor Raúl',
      lastName: 'Bianchi',
      documentNumber: null,
      status: 'INACTIVE',
    },
    {
      id: 8,
      memberNumber: 1079,
      firstName: 'Lucía Belén',
      lastName: 'Sosa Bianchi',
      documentNumber: '46870112',
      status: 'ACTIVE',
    },
  ],
};

describe('MemberProfilePage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  async function open(url = '/socios/5'): Promise<void> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'socios/:id', component: MemberProfilePage },
          { path: '**', children: [] },
        ]),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create(url);
  }

  async function render(
    member: MemberProfile,
    enrollments: MemberEnrollment[] = [],
    account = UP_TO_DATE,
  ): Promise<void> {
    await open();
    http.expectOne('/api/members/5').flush(member);
    await settle();
    flushActiveEnrollments(member.id, enrollments);
    flushAccount(member.id, account);
    await settle();
  }

  function flushAccount(memberId: number, account = UP_TO_DATE): void {
    http.expectOne(`/api/members/${memberId}/account-status`).flush(account);
  }

  /** Con la ficha, se piden las inscripciones vigentes para el resumen del encabezado. */
  function flushActiveEnrollments(memberId: number, enrollments: MemberEnrollment[] = []): void {
    http
      .expectOne(
        (r) => r.url === `/api/members/${memberId}/enrollments` && !r.params.has('includeClosed'),
      )
      .flush(enrollments);
  }

  async function fail(status: number, code: string): Promise<void> {
    await open();
    http
      .expectOne('/api/members/5')
      .flush({ status, title: '', code }, { status, statusText: code });
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  afterEach(() => http.verify());

  const clean = (element: Element | null) =>
    element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  const el = () => harness.fixture.nativeElement as HTMLElement;
  const header = () => el().querySelector('[data-testid="full-header"]') as HTMLElement;
  const compactHeader = () => el().querySelector('[data-testid="compact-header"]') as HTMLElement;
  const panel = () => el().querySelector('[role="tabpanel"]') as HTMLElement;
  const tabs = () => Array.from(el().querySelectorAll<HTMLElement>('[role="tab"]'));
  const dialog = () => el().querySelector('[role="dialog"]');
  const find = (root: Element, label: string) =>
    Array.from(root.querySelectorAll<HTMLElement>('a, button')).find((e) =>
      clean(e).startsWith(label),
    );

  it('abre la solapa Acciones desde el enlace de reclasificación', async () => {
    await open('/socios/5?solapa=acciones');
    http.expectOne('/api/members/5').flush(profile());
    await settle();
    flushActiveEnrollments(5);
    flushAccount(5);
    await settle();

    expect(tabs().find((tab) => tab.getAttribute('aria-selected') === 'true')?.textContent)
      .toContain('Acciones');
    expect(find(panel(), 'Cambiar categoría')).toBeTruthy();
  });

  async function openTab(label: string, items: PendingCharge[] = []): Promise<void> {
    tabs()
      .find((tab) => clean(tab) === label)!
      .click();
    await settle();
    // La solapa de actividades pide las inscripciones del socio (US-31).
    for (const request of http.match((r) => r.url.endsWith('/enrollments'))) {
      request.flush([]);
    }
    // La de cuotas y pagos, sus cargos pendientes (US-47).
    for (const request of http.match((r) => r.url.endsWith('/charges/pending'))) {
      const totalDue = items.reduce((total, item) => total + item.amount, 0);
      request.flush({ items, totalDue, billedTo: null, suggestedPayer: null });
    }
    await settle();
  }

  /** Los títulos de las acciones de la solapa, en orden. */
  const actionLabels = () =>
    Array.from(panel().querySelectorAll('a, button')).map((e) =>
      clean(e.querySelector('.truncate')),
    );

  it('muestra los datos de socio y los personales', async () => {
    await render(profile());
    const head = clean(header());
    expect(head).toContain('MS');
    expect(head).toContain('Sosa, Marcelo Fabián');
    expect(head).toContain('Activo');
    expect(head).toContain('N° de socio 0612');
    expect(head).toContain('Categoría Activo mayor');
    expect(head).toContain('Socio desde 03/04/2016');
    expect(head).not.toContain('Baja');
    expect(head).not.toContain('desactivada');

    const data = clean(panel()).replace(/\s/g, '');
    const age = ageOn('1975-08-12', todayIso());
    expect(data).toBe(
      `DatospersonalesDNI24.905.771Fechadenacimiento12/08/1975(${age}años)Teléfono351415-2280` +
        'Emailmarcelo.sosa@correo.com.arDirecciónBelgrano1447',
    );
  });

  it('la vista principal no tiene nada editable', async () => {
    await render(profile());
    expect(el().querySelectorAll('input, select, textarea, [contenteditable]')).toHaveLength(0);
    expect(panel().querySelectorAll('a, button')).toHaveLength(0);
  });

  it('dice qué datos faltan', async () => {
    await render(
      profile({
        person: {
          ...PERSON,
          documentType: null,
          documentNumber: null,
          birthDate: null,
          email: null,
          phone: null,
          address: null,
        },
      }),
    );
    expect(Array.from(panel().querySelectorAll('dt')).map(clean)[0]).toBe('Documento');
    expect(Array.from(panel().querySelectorAll('dd')).map(clean)).toEqual(
      Array(5).fill('Sin cargar'),
    );
  });

  it('muestra la baja con su fecha y la categoría desactivada', async () => {
    await render({ ...INACTIVE, category: { id: 1, name: 'Activo mayor', isActive: false } });
    expect(clean(header())).toMatch(/Inactivo ?· Baja: 30\/06\/2026/);
    expect(clean(header())).toMatch(/Activo mayor ?\(categoría desactivada\)/);
  });

  it('un mayor sin grupo no tiene las solapas de responsables ni de grupo familiar', async () => {
    await render(profile());
    expect(tabs().map(clean)).toEqual([
      'Datos personales',
      'Actividades',
      'Cuotas y pagos',
      'Acciones',
    ]);
  });

  it('un menor con grupo tiene todas las solapas, con sus acciones en cada una', async () => {
    await render(profile({ isMinor: true, familyGroup: GROUP }));
    expect(tabs().map(clean)).toEqual([
      'Datos personales',
      'Responsables',
      'Grupo familiar',
      'Actividades',
      'Cuotas y pagos',
      'Acciones',
    ]);
    await openTab('Responsables');
    http.expectOne('/api/members/5/guardians').flush([]);
    await settle();
    expect(find(panel(), 'Vincular responsable')).toBeTruthy();
    await openTab('Actividades');
    expect(find(panel(), 'Inscribir a una actividad')).toBeTruthy();
    await openTab('Cuotas y pagos');
    expect(find(panel(), 'Emitir cargos')).toBeTruthy();
  });

  it('emitir cargos desde la solapa de cuotas y pagos lleva a la emisión con el socio cargado', async () => {
    await render(profile());
    await openTab('Cuotas y pagos');
    expect(clean(panel())).toContain('Está al día');
    find(panel(), 'Emitir cargos')!.click();
    await settle();
    expect(TestBed.inject(Router).url).toBe('/cargos/emitir?socio=5');
  });

  it('a un socio dado de baja no le ofrece emitir cargos', async () => {
    await render(INACTIVE);
    await openTab('Cuotas y pagos');
    expect(find(panel(), 'Emitir cargos')).toBeFalsy();
  });

  it('inscribir desde la solapa de actividades abre la inscripción con el socio cargado', async () => {
    await render(profile());
    await openTab('Actividades');
    expect(clean(panel())).toContain('Sin inscripciones activas');
    find(panel(), 'Inscribir a una actividad')!.click();
    await settle();
    http.expectOne('/api/discipline-groups').flush([]);
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Inscribir a un grupo');
    expect(clean(dialog())).toContain('Sosa, Marcelo Fabián');
    expect(clean(dialog())).toContain('N° 0612');
  });

  it('al inscribirlo se actualizan el resumen y la solapa de actividades', async () => {
    await render(profile());
    await openTab('Actividades');
    find(panel(), 'Inscribir a una actividad')!.click();
    await settle();
    http.expectOne('/api/discipline-groups').flush([]);
    harness.fixture.debugElement
      .query(By.directive(EnrollmentFormDialog))
      .componentInstance.enrolled.emit();
    await settle();
    const requests = http.match('/api/members/5/enrollments');
    expect(requests).toHaveLength(2);
    for (const request of requests) {
      request.flush([
        {
          id: 9,
          enrolledOn: '2026-03-01',
          endedOn: null,
          isActive: true,
          group: {
            id: 21,
            name: 'Cadetes B',
            discipline: { id: 4, name: 'Vóley', icon: 'tabler:swimming', colorHex: '#17B7D1' },
          },
        },
      ]);
    }
    await settle();
    expect(clean(header())).toContain('1 inscripción activa');
    expect(clean(panel())).toContain('Cadetes B');
  });

  it('muestra el grupo y sus otros integrantes, y lleva a la ficha de cada uno', async () => {
    await render(profile({ familyGroup: GROUP }));
    await openTab('Grupo familiar');
    expect(clean(panel())).toContain('Familia Sosa Bianchi');
    const rows = Array.from(panel().querySelectorAll('tbody tr')).map((row) =>
      Array.from(row.querySelectorAll('td')).map(clean),
    );
    expect(rows).toEqual([
      ['Bianchi, Héctor Raúl', 'N° 0894', 'Sin cargar', 'Inactivo'],
      ['Sosa Bianchi, Lucía Belén', 'N° 1079', '46.870.112', 'Activo'],
    ]);

    find(panel(), 'Sosa Bianchi, Lucía')!.click();
    await settle();
    http
      .expectOne('/api/members/8')
      .flush(profile({ id: 8, person: { ...PERSON, firstName: 'Lucía Belén' } }));
    await settle();
    flushActiveEnrollments(8);
    flushAccount(8);
    await settle();
    expect(clean(header())).toContain('Sosa, Lucía Belén');
    expect(tabs()[0].getAttribute('aria-selected')).toBe('true');
  });

  it('avisa si es el único socio del grupo', async () => {
    await render(profile({ familyGroup: { ...GROUP, members: [] } }));
    await openTab('Grupo familiar');
    expect(clean(panel())).toContain('Sin otros integrantes');
  });

  it('ofrece todas las acciones de un socio activo', async () => {
    await render(profile());
    expect(find(header(), 'Registrar cobro')).toBeTruthy();
    expect(find(header(), 'Editar')).toBeTruthy();
    await openTab('Acciones');
    expect(actionLabels()).toEqual([
      'Registrar cobro',
      'Inscribir a una actividad',
      'Editar',
      'Cambiar categoría',
      'Generar cargo',
      'Ver historial',
      'Incorporar a un grupo familiar',
      'Dar de baja',
    ]);
  });

  it('a quien ya tiene grupo le ofrece sacarlo en lugar de incorporarlo', async () => {
    await render(profile({ familyGroup: GROUP }));
    await openTab('Acciones');
    expect(actionLabels()).toContain('Sacar del grupo familiar');
    expect(actionLabels()).not.toContain('Incorporar a un grupo familiar');
  });

  it('a un socio inactivo le ofrece reactivarlo, y en ningún lado inscribirlo', async () => {
    await render(INACTIVE);
    for (const tab of tabs().map(clean)) {
      await openTab(tab);
      expect(clean(el())).not.toContain('Inscribir');
      expect(clean(el())).not.toContain('Dar de baja');
    }
    expect(actionLabels()).toEqual([
      'Registrar cobro',
      'Editar',
      'Cambiar categoría',
      'Ver historial',
      'Reactivar',
    ]);
  });

  it('registrar un pago lleva a la cobranza con el socio cargado', async () => {
    await render(profile());
    await openTab('Acciones');
    expect(find(panel(), 'Registrar cobro')!.getAttribute('href')).toBe('/cobros/nuevo?socio=5');
    find(header(), 'Registrar cobro')!.click();
    await settle();
    expect(TestBed.inject(Router).url).toBe('/cobros/nuevo?socio=5');
  });

  it('las demás acciones abren su modal con el socio cargado', async () => {
    await render(profile());
    find(header(), 'Editar')!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Editar socio');
    expect(clean(dialog())).toContain('Sosa, Marcelo Fabián · N° 0612');
    Array.from(dialog()!.querySelectorAll('button'))
      .find((b) => clean(b) === 'Cerrar')!
      .click();
    await settle();
    expect(dialog()).toBeNull();

    await openTab('Acciones');
    find(panel(), 'Dar de baja')!.click();
    await settle();
    expect(dialog()!.getAttribute('aria-label')).toBe('Dar de baja');
  });

  it('muestra el encabezado completo en Datos y Acciones, y el achicado en las otras solapas', async () => {
    await render(profile());
    expect(header().hasAttribute('inert')).toBe(false);
    expect(compactHeader().hasAttribute('inert')).toBe(true);

    await openTab('Actividades');
    expect(header().hasAttribute('inert')).toBe(true);
    expect(compactHeader().hasAttribute('inert')).toBe(false);
    expect(find(compactHeader(), 'Registrar cobro')).toBeTruthy();

    await openTab('Acciones');
    expect(header().hasAttribute('inert')).toBe(false);
    expect(compactHeader().hasAttribute('inert')).toBe(true);
  });

  it('avisa si el socio no existe', async () => {
    await fail(404, 'MEMBER_NOT_FOUND');
    expect(clean(el())).toContain('No encontramos al socio');
  });

  it('rechaza a quien no es de secretaría ni administración', async () => {
    await fail(403, 'FORBIDDEN');
    expect(clean(el())).toContain('No tenés acceso a la ficha del socio');
    expect(tabs()).toHaveLength(0);
  });

  it('si falla la carga, deja reintentar', async () => {
    await fail(500, 'INTERNAL');
    find(el(), 'Reintentar')!.click();
    await settle();
    http.expectOne('/api/members/5').flush(profile());
    await settle();
    flushActiveEnrollments(5);
    flushAccount(5);
    await settle();
    expect(clean(header())).toContain('Sosa, Marcelo Fabián');
  });

  describe('situación de cuenta', () => {
    const pending = (dueDate: string): PendingCharge => ({
      id: 1,
      period: { year: 2026, month: 9 },
      description: 'Cuota social',
      dueDate,
      amount: 11500,
      inDebit: false,
    });

    it.each([
      ['UP_TO_DATE', 0, null, 'Al día', 'text-success', 'Sin cargos pendientes'],
      ['GRACE', 1, '2026-09-23', 'En tolerancia · 1 día', 'text-warning', '1 día de atraso'],
      ['DELINQUENT', 11, '2026-09-13', 'Moroso · 11 días', 'text-danger', '11 días de atraso'],
    ] as const)('muestra %s en ambos encabezados y en la solapa', async (
      status, daysOverdue, oldestDueDate, cardText, color, detail,
    ) => {
      await render(profile(), [], { status, daysOverdue, oldestDueDate, gracePeriodDays: 10 });

      for (const root of [header(), compactHeader()]) {
        const card = Array.from(root.querySelectorAll('div'))
          .find((label) => clean(label) === 'Cuenta')?.nextElementSibling;
        expect(clean(card ?? null)).toBe(cardText);
        expect(card?.className).toContain(color);
      }

      await openTab('Cuotas y pagos', oldestDueDate ? [pending(oldestDueDate)] : []);
      const account = panel().querySelector('[aria-label="Situación de cuenta"]');
      expect(clean(account)).toContain(detail);
      if (oldestDueDate) {
        expect(clean(account)).toContain('Debe $11.500');
        expect(clean(account)).toContain(`vencido el ${oldestDueDate.slice(-2)}/09/2026`);
        expect(clean(account)).toContain('tolerancia vigente: 10 días');
      }
    });

    it('muestra el vencimiento de hoy con los datos de cargos pendientes', async () => {
      await render(profile());
      await openTab('Cuotas y pagos', [pending(todayIso())]);
      const account = panel().querySelector('[aria-label="Situación de cuenta"]');
      expect(clean(account)).toContain('Al día');
      expect(clean(account)).toContain('0 días de atraso');
      expect(clean(account)).toContain('Debe $11.500 · el cargo pendiente más viejo vence hoy');
    });

    it('permite reintentar la situación de cuenta si falla su consulta', async () => {
      await open();
      http.expectOne('/api/members/5').flush(profile());
      await settle();
      flushActiveEnrollments(5);
      http.expectOne('/api/members/5/account-status').flush(null, { status: 500, statusText: 'Error' });
      await openTab('Cuotas y pagos');
      expect(clean(panel())).toContain('No pudimos cargar la situación de cuenta.');
      find(panel(), 'Reintentar')!.click();
      flushAccount(5);
      await settle();
      expect(clean(panel().querySelector('[aria-label="Situación de cuenta"]'))).toContain('Al día');
    });
  });

  describe('resumen de actividades', () => {
    const enrollment = (id: number, isActive = true): MemberEnrollment => ({
      id,
      enrolledOn: '2026-03-01',
      endedOn: isActive ? null : '2026-06-30',
      isActive,
      group: {
        id: 10 + id,
        name: `Grupo ${id}`,
        discipline: { id: 1, name: 'Vóley', icon: 'ball-volleyball', colorHex: '#2563EB' },
      },
    });
    const summaryCard = () =>
      Array.from(header().querySelectorAll<HTMLElement>('.data-label')).find(
        (label) => clean(label) === 'Actividades',
      )!.nextElementSibling as HTMLElement;

    it('cuenta las inscripciones vigentes', async () => {
      await render(profile(), [enrollment(1), enrollment(2)]);
      expect(clean(summaryCard())).toBe('2 inscripciones activas');
      expect(summaryCard().className).toContain('text-neutral-900');
    });

    it('usa el singular con una sola', async () => {
      await render(profile(), [enrollment(1)]);
      expect(clean(summaryCard())).toBe('1 inscripción activa');
    });

    it('sin inscripciones vigentes lo dice apagado', async () => {
      await render(profile());
      expect(clean(summaryCard())).toBe('Sin inscripciones activas');
      expect(summaryCard().className).toContain('text-neutral-400');
    });

    it('mientras carga y si falla, lo avisa', async () => {
      await open();
      http.expectOne('/api/members/5').flush(profile());
      await settle();
      flushAccount(5);
      expect(clean(summaryCard())).toBe('Cargando…');
      http
        .expectOne('/api/members/5/enrollments')
        .flush({ status: 500, title: '', code: 'INTERNAL' }, { status: 500, statusText: 'x' });
      await settle();
      expect(clean(summaryCard())).toBe('No se pudo cargar');
    });

    it('se actualiza con lo que trae la solapa de actividades', async () => {
      await render(profile());
      tabs()
        .find((tab) => clean(tab) === 'Actividades')!
        .click();
      await settle();
      http.expectOne('/api/members/5/enrollments').flush([enrollment(1)]);
      await settle();
      expect(clean(summaryCard())).toBe('1 inscripción activa');

      // Con las cerradas a la vista, cuenta solo las vigentes.
      (panel().querySelector('[role="switch"]') as HTMLElement).click();
      await settle();
      http
        .expectOne((r) => r.params.get('includeClosed') === 'true')
        .flush([enrollment(1), enrollment(2), enrollment(3, false)]);
      await settle();
      expect(clean(summaryCard())).toBe('2 inscripciones activas');
    });
  });
});
