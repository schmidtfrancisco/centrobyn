import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Account } from '../accounts/accounts.service';
import { MemberCategory } from './member-categories.service';
import { MemberCategoryFormDialog } from './member-category-form-dialog';
import { memberCategory } from './testing';

function account(
  id: number,
  parentId: number | null,
  numberCode: string,
  name: string,
  extra: Partial<Account> = {},
): Account {
  return {
    id,
    parentId,
    numberCode,
    code: null,
    name,
    accountType: 'INCOME',
    isPostable: true,
    isActive: true,
    ...extra,
  };
}

const PLAN: Account[] = [
  account(1, null, '4', 'Ingresos', { isPostable: false }),
  account(3, 1, '4.1.01', 'Cuotas sociales'),
  account(4, 1, '4.1.02', 'Cuotas de actividades'),
  account(5, 1, '4.1.03', 'Cuotas de pileta', { isActive: false }),
  account(6, null, '1.1.01', 'Caja', { accountType: 'ASSET' }),
];

const CADETE = memberCategory();

describe('MemberCategoryFormDialog', () => {
  let fixture: ComponentFixture<MemberCategoryFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: MemberCategory[];

  async function render(
    existing: MemberCategory | null = null,
    categories: MemberCategory[] = [CADETE],
    plan = PLAN,
  ): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MemberCategoryFormDialog);
    if (existing) {
      fixture.componentRef.setInput('category', existing);
    }
    fixture.componentRef.setInput('categories', categories);
    saved = [];
    fixture.componentInstance.saved.subscribe((c) => saved.push(c));
    fixture.detectChanges();
    http.expectOne('/api/accounts').flush(plan);
    await settle();
    el = fixture.nativeElement as HTMLElement;
  }

  /** Deja que terminen las promesas pendientes (las respuestas de la API) y se dibuje el resultado. */
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const submitButton = () => el.querySelector('button[type="submit"]') as HTMLButtonElement;
  /** Texto visible normalizado: los separadores «·» se dibujan con espacio (gap) aunque no lo haya en el DOM. */
  const squash = (value: string) =>
    value
      .replace(/\s+/g, ' ')
      .replace(/\s*·\s*/g, ' · ')
      .trim();
  const text = () => squash(el.textContent!);

  async function type(selector: string, value: string): Promise<void> {
    const input = el.querySelector(selector) as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
  }

  async function chooseAccount(name: string): Promise<void> {
    (el.querySelector('button[aria-haspopup="listbox"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    const option = Array.from(el.querySelectorAll('[role="option"]')).find((o) =>
      o.textContent!.includes(name),
    ) as HTMLElement;
    option.click();
    await fixture.whenStable();
  }

  async function submit(): Promise<void> {
    submitButton().click();
    await fixture.whenStable();
  }

  async function respondWithProblem(
    method: string,
    url: string,
    status: number,
    code: string,
    details?: Record<string, unknown>,
  ): Promise<void> {
    const request = http.expectOne({ method, url });
    request.flush(
      { status, title: 'Error', code, ...(details ? { details } : {}) },
      { status, statusText: 'Error' },
    );
    await settle();
  }

  // ---- Alta --------------------------------------------------------------

  it('el botón de crear se habilita recién con un nombre', async () => {
    await render();
    expect(submitButton().disabled).toBe(true);
    expect(submitButton().textContent).toContain('Crear categoría');

    await type('#mc-name', '   ');
    expect(submitButton().disabled).toBe(true);
    expect(text()).toContain('El nombre es obligatorio.');

    await type('#mc-name', 'Juvenil');
    expect(submitButton().disabled).toBe(false);
  });

  it('crea con solo el nombre: sin código, rango ni cuenta', async () => {
    await render();
    expect(text()).toContain('se genera su concepto de cuota societaria');
    await type('#mc-name', ' Juvenil ');
    await submit();

    const request = http.expectOne({ method: 'POST', url: '/api/member-categories' });
    expect(request.request.body).toEqual({
      code: null,
      name: 'Juvenil',
      description: null,
      minAge: null,
      maxAge: null,
      incomeAccountId: null,
      chargesEnrollment: false,
    });
    const created = memberCategory({ id: 9, name: 'Juvenil' });
    request.flush(created);
    await settle();
    expect(saved).toEqual([created]);
  });

  it('manda todos los datos cargados', async () => {
    await render();
    await type('#mc-code', 'JUV');
    await type('#mc-name', 'Juvenil');
    await type('#mc-description', 'De 18 a 21');
    await type('#mc-min-age', '18');
    await type('#mc-max-age', '21');
    await chooseAccount('Cuotas de actividades');
    (el.querySelector('[role="switch"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    await submit();

    const request = http.expectOne({ method: 'POST', url: '/api/member-categories' });
    expect(request.request.body).toEqual({
      code: 'JUV',
      name: 'Juvenil',
      description: 'De 18 a 21',
      minAge: 18,
      maxAge: 21,
      incomeAccountId: 4,
      chargesEnrollment: true,
    });
    request.flush(memberCategory());
    await settle();
  });

  it('solo ofrece cuentas de ingreso activas e imputables, y «Sin asignar»', async () => {
    await render();
    (el.querySelector('button[aria-haspopup="listbox"]') as HTMLButtonElement).click();
    await fixture.whenStable();

    const options = Array.from(el.querySelectorAll('[role="option"]:not([aria-disabled])')).map(
      (o) => squash(o.textContent!),
    );
    expect(options).toEqual([
      'Sin asignar',
      '4.1.01 · Cuotas sociales',
      '4.1.02 · Cuotas de actividades',
    ]);
  });

  it('una edad mínima mayor que la máxima no deja confirmar', async () => {
    await render();
    await type('#mc-name', 'Juvenil');
    await type('#mc-min-age', '20');
    await type('#mc-max-age', '14');

    expect(text()).toContain('La edad mínima no puede ser mayor que la máxima.');
    expect(submitButton().disabled).toBe(true);
  });

  it('una edad fuera de 0 a 120 no deja confirmar', async () => {
    await render();
    await type('#mc-name', 'Juvenil');
    await type('#mc-max-age', '130');

    expect(text()).toContain('Ingresá una edad entre 0 y 120.');
    expect(submitButton().disabled).toBe(true);
  });

  it('avisa con qué categoría activa se superpone el rango, pero deja crear', async () => {
    await render(null, [
      CADETE,
      memberCategory({ id: 2, name: 'Adherente', minAge: 10, maxAge: 30, isActive: false }),
    ]);
    await type('#mc-name', 'Juvenil');
    await type('#mc-min-age', '14');
    await type('#mc-max-age', '20');

    expect(text()).toContain('Este rango se superpone con Cadete (13 a 17 años).');
    expect(text()).not.toContain('Adherente');
    expect(submitButton().disabled).toBe(false);

    await submit();
    http.expectOne({ method: 'POST', url: '/api/member-categories' }).flush(memberCategory());
    await settle();
  });

  it('un rango con solo mínimo vale desde esa edad en adelante', async () => {
    await render();
    await type('#mc-name', 'Mayores');
    await type('#mc-min-age', '17');
    expect(text()).toContain('Este rango se superpone con Cadete');

    await type('#mc-min-age', '18');
    expect(text()).not.toContain('se superpone');
  });

  it('marca el código y el nombre repetidos que informa el servidor', async () => {
    await render();
    await type('#mc-code', 'CAD');
    await type('#mc-name', 'Cadete');
    await submit();
    await respondWithProblem('POST', '/api/member-categories', 409, 'DUPLICATED_VALUE', {
      fields: ['code', 'name'],
    });

    expect(text()).toContain('Ya existe una categoría con este código.');
    expect(text()).toContain('Ya existe una categoría con este nombre.');
    expect(submitButton().disabled).toBe(true);

    await type('#mc-code', 'JUV');
    expect(text()).not.toContain('con este código');
    expect(submitButton().disabled).toBe(true);
    await type('#mc-name', 'Juvenil');
    expect(submitButton().disabled).toBe(false);
  });

  it('si la cuenta se desactivó mientras cargaba, informa el motivo y vuelve a pedir el plan', async () => {
    await render();
    await type('#mc-name', 'Juvenil');
    await chooseAccount('Cuotas sociales');
    await submit();
    await respondWithProblem('POST', '/api/member-categories', 409, 'INVALID_ACCOUNT', {
      reason: 'INACTIVE',
    });

    expect(text()).toContain('Esta cuenta se desactivó. Elegí otra.');
    expect(submitButton().disabled).toBe(true);
    http
      .expectOne('/api/accounts')
      .flush(PLAN.map((a) => (a.id === 3 ? { ...a, isActive: false } : a)));
    await settle();

    await chooseAccount('Cuotas de actividades');
    expect(text()).not.toContain('se desactivó');
    expect(submitButton().disabled).toBe(false);
  });

  it('informa cuando la cuenta dejó de ser imputable o de ingreso', async () => {
    await render();
    await type('#mc-name', 'Juvenil');
    await chooseAccount('Cuotas sociales');
    await submit();
    await respondWithProblem('POST', '/api/member-categories', 409, 'INVALID_ACCOUNT', {
      reason: 'NOT_INCOME',
    });
    http.expectOne('/api/accounts').flush(PLAN);
    await settle();

    expect(text()).toContain('Esta cuenta dejó de ser de ingreso. Elegí otra.');
  });

  it('sin permiso, avisa que solo un administrador puede hacerlo', async () => {
    await render();
    await type('#mc-name', 'Juvenil');
    await submit();
    await respondWithProblem('POST', '/api/member-categories', 403, 'FORBIDDEN');

    expect(text()).toContain('Solo un administrador puede crear o editar categorías.');
  });

  // ---- Edición -----------------------------------------------------------

  it('al editar trae los datos y no deja guardar sin cambios', async () => {
    await render(CADETE);

    expect(text()).toContain('Editar categoría');
    expect((el.querySelector('#mc-code') as HTMLInputElement).value).toBe('CAD');
    expect((el.querySelector('#mc-min-age') as HTMLInputElement).value).toBe('13');
    expect(text()).toContain('4.1.01 · Cuotas sociales');
    expect(text()).toContain('Los cargos ya emitidos mantienen su descripción.');
    expect(text()).toContain('No cambia la categoría de los socios que ya la tienen.');
    expect(text()).toContain('Los cargos ya emitidos siguen imputados a la cuenta anterior.');
    expect(text()).toContain('Afecta solo a las altas posteriores.');
    expect(text()).not.toContain('se genera su concepto');
    expect(submitButton().textContent).toContain('Guardar cambios');
    expect(submitButton().disabled).toBe(true);
  });

  it('su propio rango no se avisa como superpuesto', async () => {
    await render(CADETE);
    expect(text()).not.toContain('se superpone');
  });

  it('guarda los cambios con PUT', async () => {
    await render(CADETE);
    await type('#mc-name', 'Cadetes');
    await chooseAccount('Sin asignar');
    expect(submitButton().disabled).toBe(false);
    await submit();

    const request = http.expectOne({ method: 'PUT', url: '/api/member-categories/1' });
    expect(request.request.body).toEqual({
      code: 'CAD',
      name: 'Cadetes',
      description: 'Socios de 13 a 17 años.',
      minAge: 13,
      maxAge: 17,
      incomeAccountId: null,
      chargesEnrollment: true,
    });
    request.flush(memberCategory({ name: 'Cadetes', incomeAccount: null }));
    await settle();
    expect(saved).toHaveLength(1);
  });

  it('si su cuenta de ingreso ya está inactiva, lo avisa al abrir', async () => {
    await render(
      memberCategory({ incomeAccount: { id: 5, numberCode: '4.1.03', name: 'Cuotas de pileta' } }),
    );

    expect(text()).toContain('Esta cuenta se desactivó. Elegí otra.');
    expect(submitButton().disabled).toBe(true);
  });
});
