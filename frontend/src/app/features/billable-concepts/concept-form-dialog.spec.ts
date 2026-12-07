import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Account } from '../accounts/accounts.service';
import { BillableConcept } from './billable-concepts.service';
import { ConceptFormDialog } from './concept-form-dialog';
import { activityConcept, membershipConcept, otherConcept } from './testing';

const URL = '/api/billable-concepts';

function account(id: number, numberCode: string, overrides: Partial<Account> = {}): Account {
  return {
    id,
    parentId: null,
    numberCode,
    code: null,
    name: `Cuenta ${numberCode}`,
    accountType: 'INCOME',
    isPostable: true,
    isActive: true,
    ...overrides,
  };
}

const ACCOUNTS = [
  account(42, '4.2.1'),
  account(43, '4.2.2', { isActive: false }),
  account(50, '5.1.1', { accountType: 'EXPENSE' }),
];
const GROUPS = [
  {
    id: 14,
    name: 'Sub-14',
    isActive: true,
    discipline: { id: 7, name: 'Vóley', icon: 'lucide:volleyball', colorHex: '#BE185D' },
  },
];
const CATEGORIES = [
  { id: 2, name: 'Cadete', isActive: true },
  { id: 3, name: 'Honorario', isActive: false },
];

describe('ConceptFormDialog', () => {
  let fixture: ComponentFixture<ConceptFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: BillableConcept[];

  async function render(concept: BillableConcept | null = null): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ConceptFormDialog);
    fixture.componentRef.setInput('concept', concept);
    saved = [];
    fixture.componentInstance.saved.subscribe((value) => saved.push(value));
    el = fixture.nativeElement as HTMLElement;
    await settle();
    if (!concept || concept.chargeType === 'OTHER') {
      http.expectOne('/api/accounts').flush(ACCOUNTS);
    }
    if (!concept) {
      http.expectOne('/api/discipline-groups').flush(GROUPS);
      http.expectOne('/api/member-categories').flush(CATEGORIES);
    }
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const text = () => el.textContent!.replace(/\s+/g, ' ');
  const submitButton = () => el.querySelector<HTMLButtonElement>('button[type="submit"]')!;

  async function type(id: string, value: string): Promise<void> {
    const input = el.querySelector<HTMLInputElement>(`#${id}`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await settle();
  }

  async function chooseType(label: string): Promise<void> {
    Array.from(el.querySelectorAll<HTMLButtonElement>('button[aria-pressed]'))
      .find((button) => button.textContent!.trim() === label)!
      .click();
    await settle();
  }

  async function openSelect(labelId: string): Promise<string[]> {
    el.querySelector<HTMLElement>(`button[aria-labelledby^="${labelId}"]`)!.click();
    await settle();
    return options().map((option) => option.textContent!.replace(/\s+/g, ' ').trim());
  }

  const options = () => Array.from(el.querySelectorAll<HTMLElement>('[role="option"]'));

  async function choose(labelId: string, label: string): Promise<void> {
    await openSelect(labelId);
    options()
      .find((option) => option.textContent!.includes(label))!
      .click();
    await settle();
  }

  async function submit(): Promise<void> {
    el.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    await settle();
  }

  async function reject(code: string, details?: Record<string, unknown>): Promise<void> {
    http
      .expectOne((request) => request.url.startsWith(URL))
      .flush({ status: 409, title: 'x', code, details }, { status: 409, statusText: 'Conflict' });
    await settle();
  }

  it('crea un esporádico sin cuenta y advierte que no se va a poder facturar', async () => {
    await render();
    expect(text()).toContain('Si no la asignás, no se va a poder facturar hasta que la tenga.');
    expect(submitButton().disabled).toBe(true);

    await type('concept-name', ' Reposición de carnet ');
    await type('concept-code', 'CAR-02');
    await submit();

    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toEqual({
      chargeType: 'OTHER',
      name: 'Reposición de carnet',
      code: 'CAR-02',
      incomeAccountId: null,
      disciplineGroupId: null,
      memberCategoryId: null,
    });
    request.flush(otherConcept());
    await settle();
    expect(saved).toHaveLength(1);
  });

  it('ofrece solo las cuentas de ingreso, activas e imputables', async () => {
    await render();
    expect(await openSelect('concept-account-label')).toEqual(['Sin asignar', '4.2.1Cuenta 4.2.1']);
  });

  it('crea la tarifa de un grupo para una categoría y muestra cómo se va a llamar', async () => {
    await render();
    await chooseType('De un grupo');
    expect(el.querySelector('#concept-code')).toBeNull();

    await choose('concept-group-label', 'Vóley · Sub-14');
    await type('concept-suffix', 'Cadetes');
    expect(text()).toContain('Se va a llamar: Vóley · Sub-14 — Cadetes');
    expect(await openSelect('concept-rate-label')).toEqual([
      'Aplica a cualquier categoría',
      'Cadete',
    ]);
    options()[1].click();
    await settle();
    await submit();

    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toEqual({
      chargeType: 'ACTIVITY',
      name: 'Cadetes',
      code: null,
      incomeAccountId: null,
      disciplineGroupId: 14,
      memberCategoryId: 2,
    });
    request.flush(activityConcept());
  });

  it('crea un concepto de una categoría; el agregado es obligatorio', async () => {
    await render();
    await chooseType('De una categoría');
    await choose('concept-category-label', 'Cadete');
    expect(submitButton().disabled).toBe(true);
    el.querySelector('#concept-suffix')!.dispatchEvent(new Event('blur'));
    await settle();
    expect(text()).toContain('El agregado es obligatorio.');

    await type('concept-suffix', 'Seguro');
    expect(text()).toContain('Se va a llamar: Cadete — Seguro');
    await submit();
    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toMatchObject({
      chargeType: 'MEMBERSHIP',
      name: 'Seguro',
      disciplineGroupId: null,
      memberCategoryId: 2,
    });
    request.flush(membershipConcept());
  });

  it('con un código repetido dice qué concepto lo tiene, hasta que se cambia', async () => {
    await render();
    await type('concept-name', 'Alquiler');
    await type('concept-code', 'ALQ-01');
    await submit();
    await reject('DUPLICATE_VALUE', {
      fields: ['code'],
      concept: { id: 30, fullName: 'Alquiler de cancha' },
    });
    expect(text()).toContain('Ya existe un concepto con este código: Alquiler de cancha.');
    expect(submitButton().disabled).toBe(true);

    await type('concept-code', 'ALQ-02');
    expect(submitButton().disabled).toBe(false);
  });

  it('marca el agregado y la tarifa repetidos en su campo', async () => {
    await render();
    await chooseType('De un grupo');
    await choose('concept-group-label', 'Vóley');
    await choose('concept-rate-label', 'Cadete');
    await type('concept-suffix', 'Matrícula');
    await submit();
    await reject('DUPLICATE_VALUE', { fields: ['name'] });
    expect(text()).toContain('Ya existe un concepto activo con este agregado en este grupo.');

    await type('concept-suffix', 'Otra');
    await submit();
    await reject('DUPLICATE_CATEGORY_RATE');
    expect(text()).toContain('Este grupo ya tiene una tarifa activa para Cadete.');
    expect(submitButton().disabled).toBe(true);

    await choose('concept-rate-label', 'Aplica a cualquier categoría');
    expect(submitButton().disabled).toBe(false);
  });

  it('si el grupo o la categoría se desactivaron, lo informa y vuelve a pedir las opciones', async () => {
    await render();
    await chooseType('De un grupo');
    await choose('concept-group-label', 'Vóley');
    await choose('concept-rate-label', 'Cadete');
    await type('concept-suffix', 'Matrícula');
    await submit();
    await reject('CATEGORY_INACTIVE');
    http.expectOne('/api/member-categories').flush([]);
    await settle();
    expect(text()).toContain('La categoría Cadete se desactivó. Elegí otra.');

    await choose('concept-rate-label', 'Aplica a cualquier categoría');
    await submit();
    await reject('GROUP_INACTIVE', { reason: 'GROUP' });
    http.expectOne('/api/discipline-groups').flush([]);
    await settle();
    expect(text()).toContain('El grupo Vóley · Sub-14 se desactivó. Elegí otro.');
    expect(submitButton().disabled).toBe(true);
  });

  it('si la cuenta dejó de servir, dice el motivo', async () => {
    await render(otherConcept({ account: { id: 42, numberCode: '4.2.1', name: 'Cuenta 4.2.1' } }));
    await type('concept-name', 'Alquiler');
    await submit();
    await reject('INVALID_ACCOUNT', { reason: 'INACTIVE' });
    http.expectOne('/api/accounts').flush([account(42, '4.2.1', { isActive: false })]);
    await settle();
    expect(text()).toContain(
      'La cuenta 4.2.1 Cuenta 4.2.1 ya no se puede usar: se desactivó. Elegí otra.',
    );
  });

  it('edita un esporádico solo si algo cambió', async () => {
    await render(otherConcept());
    expect(el.querySelector('button[aria-pressed]')).toBeNull();
    expect(submitButton().disabled).toBe(true);

    await type('concept-name', 'Alquiler del salón');
    await submit();
    const request = http.expectOne({ method: 'PUT', url: `${URL}/30` });
    expect(request.request.body).toEqual({
      name: 'Alquiler del salón',
      code: 'ALQ-01',
      incomeAccountId: 42,
    });
    request.flush(otherConcept());
  });

  it('de un concepto de grupo se edita solo el agregado', async () => {
    await render(
      activityConcept({
        id: 2,
        name: 'Matrícula',
        fullName: 'Vóley · Sub-14 — Matrícula',
        isDefault: false,
      }),
    );
    expect(el.querySelectorAll('input')).toHaveLength(1);
    expect(text()).toContain('De un grupo');
    expect(text()).toContain('4.1.2.07.001 · Vóley');
    expect(text()).toContain('La cuenta se cambia desde el grupo.');

    await type('concept-suffix', 'Inscripción');
    expect(text()).toContain('Se va a llamar: Vóley · Sub-14 — Inscripción');
    await submit();
    const request = http.expectOne({ method: 'PUT', url: `${URL}/2` });
    expect(request.request.body).toEqual({
      name: 'Inscripción',
      code: null,
      incomeAccountId: null,
    });
    request.flush(activityConcept());
  });

  it('el por defecto puede quedar sin agregado', async () => {
    await render(membershipConcept({ name: 'Cuota', fullName: 'Cadete — Cuota' }));
    expect(text()).toContain('La cuenta se cambia desde la categoría.');
    await type('concept-suffix', '');
    expect(text()).toContain('Se va a llamar: Cadete');
    await submit();
    const request = http.expectOne({ method: 'PUT', url: `${URL}/20` });
    expect(request.request.body.name).toBeNull();
    request.flush(membershipConcept());
  });
});
