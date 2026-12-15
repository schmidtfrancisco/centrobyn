import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Account } from '../accounts/accounts.service';
import { Discipline } from '../disciplines/disciplines.service';
import { discipline } from '../disciplines/testing';
import { DisciplineGroupFormDialog } from './discipline-group-form-dialog';
import { DisciplineGroup, DisciplineGroupListItem } from './discipline-groups.service';

const URL = '/api/discipline-groups';
const ALL_MONTHS = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12];

function account(id: number, numberCode: string, name: string, extra: Partial<Account> = {}) {
  return {
    id,
    parentId: 1,
    numberCode,
    code: null,
    name,
    accountType: 'INCOME',
    isPostable: true,
    isActive: true,
    ...extra,
  } as Account;
}

const PLAN: Account[] = [
  account(1, '4', 'Ingresos', { parentId: null, isPostable: false }),
  account(3, '4.1.03', 'Escuelas'),
  account(4, '4.1.04', 'Actividades'),
  account(5, '4.1.05', 'Ingresos viejos', { isActive: false }),
];

const VOLLEY = discipline({
  id: 1,
  name: 'Vóley',
  suggestedFeeAmount: 9000,
  incomeAccount: { id: 3, numberCode: '4.1.03', name: 'Escuelas' },
});
const TENNIS = discipline({
  id: 2,
  name: 'Tenis',
  suggestedFeeAmount: null,
  incomeAccount: null,
});
const HOCKEY = discipline({ id: 3, name: 'Hockey', isActive: false });

const DETAIL: DisciplineGroup = {
  id: 10,
  discipline: {
    id: 1,
    name: 'Vóley',
    icon: VOLLEY.icon,
    colorHex: VOLLEY.colorHex,
    isActive: true,
  },
  name: 'Sub-14',
  minAge: 12,
  maxAge: 14,
  gender: 'FEMALE',
  capacity: 16,
  isActive: true,
  incomeAccount: { id: 3, numberCode: '4.1.03', name: 'Escuelas' },
  billingMonths: [3, 4],
  activeEnrollments: 14,
};

const LIST_ITEM: DisciplineGroupListItem = { ...DETAIL, discipline: VOLLEY, headTeacher: null };

describe('DisciplineGroupFormDialog', () => {
  let fixture: ComponentFixture<DisciplineGroupFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: DisciplineGroup[];
  let closed: number;

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  async function render(group: DisciplineGroupListItem | null = null): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(DisciplineGroupFormDialog);
    fixture.componentRef.setInput('group', group);
    el = fixture.nativeElement as HTMLElement;
    saved = [];
    closed = 0;
    fixture.componentInstance.saved.subscribe((g) => saved.push(g));
    fixture.componentInstance.closed.subscribe(() => closed++);
    fixture.detectChanges();
    http.expectOne('/api/accounts').flush(PLAN);
    if (group) {
      http.expectOne(`${URL}/${group.id}`).flush(DETAIL);
    } else {
      respondDisciplines([HOCKEY, TENNIS, VOLLEY]);
    }
    await settle();
  }

  const respondDisciplines = (list: Discipline[]) => http.expectOne('/api/disciplines').flush(list);

  afterEach(() => http.verify());

  const text = () => el.textContent!.replace(/\s+/g, ' ');
  const submitButton = () => el.querySelector('button[type="submit"]') as HTMLButtonElement;
  const value = (selector: string) => (el.querySelector(selector) as HTMLInputElement).value;
  const alert = () => el.querySelector('[role="alert"]')?.textContent!.replace(/\s+/g, ' ').trim();
  const accountText = () =>
    el.querySelector('app-income-account-select button')!.textContent!.trim();
  const options = () => Array.from(el.querySelectorAll<HTMLElement>('[role="option"]'));
  const pressedMonths = () =>
    Array.from(el.querySelectorAll('[aria-labelledby="group-months"] [aria-pressed="true"]')).map(
      (b) => b.textContent!.trim(),
    );

  async function type(selector: string, text: string): Promise<void> {
    const input = el.querySelector(selector) as HTMLInputElement;
    input.value = text;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await settle();
  }

  async function click(target: string | HTMLElement): Promise<void> {
    (typeof target === 'string' ? (el.querySelector(target) as HTMLElement) : target).click();
    await settle();
  }

  async function clickButton(label: string): Promise<void> {
    await click(
      Array.from(el.querySelectorAll('button')).find((b) => b.textContent!.trim() === label)!,
    );
  }

  async function choose(name: string): Promise<void> {
    await click('app-discipline-select button');
    await click(options().find((o) => o.textContent!.trim() === name)!);
  }

  async function fillRequired(): Promise<void> {
    await choose('Vóley');
    await type('#group-name', ' Sub-14 ');
  }

  async function reject(status: number, code: string, details?: object): Promise<void> {
    await click('button[type="submit"]');
    http
      .expectOne((r) => r.url.startsWith(URL))
      .flush({ status, title: '', code, details }, { status, statusText: 'Error' });
    await settle();
  }

  // ---- Alta ---------------------------------------------------------------

  it('solo ofrece disciplinas activas y pide disciplina y nombre para crear', async () => {
    await render();
    expect(submitButton().disabled).toBe(true);
    await click('app-discipline-select button');
    expect(options().map((o) => o.textContent!.trim())).toEqual(['Tenis', 'Vóley']);
    await click(options()[1]);
    expect(submitButton().disabled).toBe(true);
    await type('#group-name', 'Sub-14');
    expect(submitButton().disabled).toBe(false);
    await type('#group-name', '  ');
    expect(text()).toContain('El nombre es obligatorio.');
    expect(submitButton().disabled).toBe(true);
  });

  it('manda lo sugerido por la disciplina y los doce meses', async () => {
    await render();
    await fillRequired();
    expect(accountText()).toContain('4.1.03');
    expect(value('#group-price')).toBe('9.000');
    expect(text()).toContain('Sugerida por la disciplina.');
    expect(text()).toContain('Sugerido por la disciplina.');

    await click('button[type="submit"]');
    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toEqual({
      disciplineId: 1,
      name: 'Sub-14',
      minAge: null,
      maxAge: null,
      gender: null,
      capacity: null,
      incomeAccountId: 3,
      price: 9000,
      billingMonths: ALL_MONTHS,
    });
    request.flush(DETAIL);
    await settle();
    expect(saved).toEqual([DETAIL]);
  });

  it('lo sugerido se puede cambiar o vaciar', async () => {
    await render();
    await fillRequired();
    await type('#group-price', '');
    await click('app-income-account-select button');
    await click('#income-account-0');
    expect(accountText()).toBe('Elegí una cuenta');
    expect(text()).not.toContain('por la disciplina.');

    await type('#group-min-age', '0');
    await type('#group-capacity', '16');
    await clickButton('Femenino');
    await clickButton('Ene');
    await clickButton('Feb');
    await click('button[type="submit"]');
    const request = http.expectOne(URL);
    expect(request.request.body).toMatchObject({
      minAge: 0,
      gender: 'FEMALE',
      capacity: 16,
      incomeAccountId: null,
      price: null,
      billingMonths: ALL_MONTHS.slice(2),
    });
    request.flush(DETAIL);
    await settle();
  });

  it('al pasar a una disciplina sin sugerencias saca las de la anterior, no lo cargado a mano', async () => {
    await render();
    await choose('Vóley');
    await choose('Tenis');
    expect(value('#group-price')).toBe('');
    expect(accountText()).toBe('Elegí una cuenta');

    await choose('Vóley');
    await type('#group-price', '7500');
    await choose('Tenis');
    expect(value('#group-price')).toBe('7.500');
  });

  it('los meses vienen todos marcados y hace falta al menos uno', async () => {
    await render();
    await fillRequired();
    expect(pressedMonths()).toHaveLength(12);
    await clickButton('Limpiar');
    expect(pressedMonths()).toEqual([]);
    expect(text()).toContain('Elegí al menos un mes de cobro.');
    expect(submitButton().disabled).toBe(true);
    await clickButton('Mar');
    expect(pressedMonths()).toEqual(['Mar']);
    expect(submitButton().disabled).toBe(false);
    await clickButton('Todo el año');
    expect(pressedMonths()).toHaveLength(12);
  });

  it('no deja confirmar con edades invertidas, cupo en cero o precio negativo', async () => {
    await render();
    await fillRequired();
    const cases = [
      ['#group-min-age', '-1', 'Ingresá una edad entre 0 y 120.'],
      ['#group-max-age', 'doce', 'Ingresá una edad entre 0 y 120.'],
      ['#group-capacity', '0', 'El cupo tiene que ser mayor que cero.'],
      ['#group-capacity', '-2', 'El cupo tiene que ser mayor que cero.'],
      ['#group-capacity', '1,5', 'Ingresá un número entero.'],
      ['#group-capacity', '40000', 'El cupo no puede ser mayor que 32.767.'],
      ['#group-price', '-500', 'El precio no puede ser negativo.'],
      ['#group-price', 'mucho', 'Ingresá un importe válido'],
    ];
    for (const [selector, invalid, message] of cases) {
      await type(selector, invalid);
      expect(text()).toContain(message);
      expect(submitButton().disabled).toBe(true);
      await type(selector, '');
      expect(submitButton().disabled).toBe(false);
    }
    await type('#group-min-age', '14');
    await type('#group-max-age', '12');
    expect(text()).toContain('La edad mínima no puede ser mayor que la máxima.');
    expect(submitButton().disabled).toBe(true);
  });

  it('informa el nombre repetido hasta que se cambia el nombre o la disciplina', async () => {
    await render();
    await fillRequired();
    await reject(409, 'DUPLICATE_VALUE', { fields: ['name'] });
    expect(text()).toContain('Ya existe un grupo llamado “Sub-14” en esta disciplina.');
    expect(submitButton().disabled).toBe(true);
    await choose('Tenis');
    expect(text()).not.toContain('Ya existe un grupo');
    expect(submitButton().disabled).toBe(false);
  });

  it('si la disciplina se desactivó lo dice, deja de ofrecerla y pide otra', async () => {
    await render();
    await fillRequired();
    await reject(409, 'DISCIPLINE_INACTIVE');
    respondDisciplines([TENNIS, { ...VOLLEY, isActive: false }]);
    await settle();
    expect(alert()).toBe('La disciplina Vóley se desactivó. Elegí otra.');
    expect(submitButton().disabled).toBe(true);
    await click('app-discipline-select button');
    expect(options().map((o) => o.textContent!.trim())).toEqual(['Tenis']);
    await click(options()[0]);
    expect(alert()).toBeUndefined();
    expect(submitButton().disabled).toBe(false);
  });

  it('si la cuenta dejó de estar disponible dice por qué y deja elegir otra', async () => {
    await render();
    await fillRequired();
    await reject(409, 'INVALID_ACCOUNT', { reason: 'NOT_POSTABLE' });
    http
      .expectOne('/api/accounts')
      .flush(PLAN.map((a) => (a.id === 3 ? { ...a, isPostable: false } : a)));
    await settle();
    expect(alert()).toBe(
      'La cuenta 4.1.03 Escuelas ya no se puede usar: dejó de aceptar imputaciones. Elegí otra.',
    );
    expect(submitButton().disabled).toBe(true);
    await click('app-income-account-select button');
    await click('#income-account-4');
    expect(alert()).toBeUndefined();
    expect(submitButton().disabled).toBe(false);
  });

  it('informa qué hay que revisar de la categoría de socio pleno', async () => {
    await render();
    await fillRequired();
    await reject(409, 'FULL_MEMBER_CATEGORY_NOT_CONFIGURED', { reason: 'NOT_SET' });
    // La secretaría no entra a la configuración: no se le ofrece el link.
    expect(alert()).toContain(
      'Falta elegir la categoría de socio pleno en Configuración del club.',
    );
    expect(alert()).toContain('Pedíselo a un administrador.');
    expect(el.querySelector('[role="alert"] a')).toBeNull();
    expect(submitButton().disabled).toBe(true);
  });

  it('al administrador le ofrece ir a la configuración del club', async () => {
    await render();
    const session = TestBed.inject(AuthService).loadSession();
    http.expectOne('/api/auth/me').flush({ id: 1, roles: ['ADMIN'] });
    await session;
    await fillRequired();
    await reject(409, 'FULL_MEMBER_CATEGORY_NOT_CONFIGURED', { reason: 'INACTIVE' });
    expect(alert()).toContain('La categoría de socio pleno está desactivada.');
    expect(el.querySelector('[role="alert"] a')!.getAttribute('href')).toBe('/configuracion');
  });

  it('Escape cierra la lista de disciplinas, no el modal', async () => {
    await render();
    document.body.appendChild(el);
    const trigger = el.querySelector('app-discipline-select button') as HTMLElement;
    const escape = () => new KeyboardEvent('keydown', { key: 'Escape', bubbles: true });
    await click(trigger);
    trigger.dispatchEvent(escape());
    await settle();
    expect(options()).toHaveLength(0);
    expect(closed).toBe(0);
    trigger.dispatchEvent(escape());
    expect(closed).toBe(1);
    el.remove();
  });

  // ---- Edición ------------------------------------------------------------

  it('al editar no se tocan la disciplina, los meses ni el precio', async () => {
    await render(LIST_ITEM);
    expect(text()).toContain('La disciplina no se puede cambiar.');
    expect(el.querySelector('app-discipline-select')).toBeNull();
    expect(el.querySelector('#group-price')).toBeNull();
    expect(el.querySelector('[aria-labelledby="group-months"]')).toBeNull();
    const links = Array.from(el.querySelectorAll('a')).map((a) => a.getAttribute('href'));
    expect(links).toEqual(['/conceptos']);
    expect(text()).toContain('Editar meses de cobro');

    expect(value('#group-name')).toBe('Sub-14');
    expect(submitButton().disabled).toBe(true);
    await type('#group-name', '');
    expect(submitButton().disabled).toBe(true);
    await type('#group-name', 'Sub-15');
    await clickButton('Femenino');
    await click('button[type="submit"]');
    const request = http.expectOne({ method: 'PUT', url: `${URL}/10` });
    expect(request.request.body).toEqual({
      name: 'Sub-15',
      minAge: 12,
      maxAge: 14,
      gender: null,
      capacity: 16,
      incomeAccountId: 3,
    });
    request.flush({ ...DETAIL, name: 'Sub-15' });
    await settle();
    expect(saved).toHaveLength(1);
  });

  it('avisa si el cupo queda por debajo de los inscriptos, sin impedir guardar', async () => {
    await render(LIST_ITEM);
    await type('#group-capacity', '14');
    expect(text()).not.toContain('El cupo es menor');
    await type('#group-capacity', '10');
    expect(text()).toContain(
      'Hay 14 inscriptos y el cupo es 10. Los inscriptos actuales no se modifican.',
    );
    expect(submitButton().disabled).toBe(false);
  });

  it('si el grupo ya no existe lo informa', async () => {
    await render(LIST_ITEM);
    await type('#group-name', 'Sub-15');
    await reject(404, 'GROUP_NOT_FOUND');
    expect(alert()).toContain('Este grupo ya no existe.');
  });
});
