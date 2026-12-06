import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Account } from '../accounts/accounts.service';
import { DisciplineFormDialog } from './discipline-form-dialog';
import { Discipline } from './disciplines.service';
import { discipline } from './testing';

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
  account(3, '4.1.03', 'Ingresos por fútbol'),
  account(4, '4.1.04', 'Ingresos por natación'),
  account(5, '4.1.05', 'Ingresos viejos', { isActive: false }),
  account(6, '1.1.01', 'Caja', { parentId: null, accountType: 'ASSET' }),
];

describe('DisciplineFormDialog', () => {
  let fixture: ComponentFixture<DisciplineFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: Discipline[];
  let closed: number;

  async function render(existing: Discipline | null = null): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(DisciplineFormDialog);
    fixture.componentRef.setInput('discipline', existing);
    el = fixture.nativeElement as HTMLElement;
    saved = [];
    closed = 0;
    fixture.componentInstance.saved.subscribe((d) => saved.push(d));
    fixture.componentInstance.closed.subscribe(() => closed++);
    fixture.detectChanges();
    http.expectOne('/api/accounts').flush(PLAN);
    await settle();
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const text = () => el.textContent!.replace(/\s+/g, ' ');
  const submitButton = () => el.querySelector('button[type="submit"]') as HTMLButtonElement;
  const preview = () => el.querySelector('[data-preview]')!.textContent!.trim();

  async function type(selector: string, value: string): Promise<void> {
    const input = el.querySelector(selector) as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await settle();
  }

  async function click(selector: string): Promise<void> {
    (el.querySelector(selector) as HTMLElement).click();
    await settle();
  }

  async function fillRequired(): Promise<void> {
    await type('#discipline-name', 'Handball');
    await click('[data-icon="tabler:play-handball"]');
    await click('[aria-label="Color #0F766E"]');
  }

  async function reject(status: number, code: string, details?: object): Promise<void> {
    await click('button[type="submit"]');
    http
      .expectOne((r) => r.url.startsWith('/api/disciplines'))
      .flush({ status, title: '', code, details }, { status, statusText: 'Error' });
    await settle();
  }

  it('no deja confirmar hasta tener nombre, ícono y color, y ahí muestra la vista previa', async () => {
    await render();
    expect(submitButton().disabled).toBe(true);
    await type('#discipline-name', 'Handball');
    expect(submitButton().disabled).toBe(true);
    await click('[data-icon="tabler:play-handball"]');
    expect(submitButton().disabled).toBe(true);
    expect(preview()).toBe('Completá nombre, ícono y color para verla.');
    await click('[aria-label="Color #0F766E"]');
    expect(submitButton().disabled).toBe(false);
    expect(preview()).toBe('Handball');
    await type('#discipline-name', '   ');
    expect(submitButton().disabled).toBe(true);
    expect(text()).toContain('El nombre es obligatorio.');
  });

  it('sin los opcionales manda null; con precio 0 manda 0', async () => {
    await render();
    await fillRequired();
    await type('#discipline-code', '  ');
    await click('button[type="submit"]');
    const empty = http.expectOne({ method: 'POST', url: '/api/disciplines' });
    expect(empty.request.body).toEqual({
      code: null,
      name: 'Handball',
      description: null,
      icon: 'tabler:play-handball',
      colorHex: '#0F766E',
      suggestedFeeAmount: null,
      incomeAccountId: null,
    });
    empty.flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(text()).toContain('No pudimos guardar la disciplina.');

    await type('#discipline-fee', '0');
    await click('button[type="submit"]');
    const free = http.expectOne('/api/disciplines');
    expect(free.request.body.suggestedFeeAmount).toBe(0);
    free.flush(discipline());
    await settle();
    expect(saved).toHaveLength(1);
  });

  it('el precio se completa con punto de miles y no acepta negativos ni texto', async () => {
    await render();
    await fillRequired();
    await type('#discipline-fee', '8500,5');
    expect((el.querySelector('#discipline-fee') as HTMLInputElement).value).toBe('8.500,50');
    await type('#discipline-fee', '-500');
    expect(text()).toContain('El precio no puede ser negativo.');
    expect(submitButton().disabled).toBe(true);
    await type('#discipline-fee', 'mucho');
    expect(text()).toContain('Ingresá un importe válido');
    expect(submitButton().disabled).toBe(true);
  });

  it('busca el ícono por deporte, sin importar acentos', async () => {
    await render();
    const sports = () =>
      Array.from(el.querySelectorAll('app-icon-field [role="group"]')).map((g) =>
        g.getAttribute('aria-label'),
      );
    expect(sports()).toHaveLength(26);
    await type('#discipline-icon', 'NATACION');
    expect(sports()).toEqual(['Natación']);
    await type('#discipline-icon', 'xyz');
    expect(text()).toContain('No encontramos ese deporte');
  });

  it('permite cualquier color y avisa si se ve poco, sin impedir guardar', async () => {
    await render();
    await fillRequired();
    await click('[aria-label="Elegir otro color"]');
    await type('[aria-label="Código del color"]', '#fde047');
    expect(el.querySelector('[aria-label="Color #0F766E"]')!.getAttribute('aria-pressed')).toBe(
      'true',
    );
    await click('app-color-picker button:last-child');
    expect(el.querySelector('app-color-picker')).toBeNull();
    expect(text()).toContain('Este color casi no se ve sobre fondo blanco.');
    expect(submitButton().disabled).toBe(false);
    await click('button[type="submit"]');
    const request = http.expectOne('/api/disciplines');
    expect(request.request.body.colorHex).toBe('#FDE047');
    request.flush(discipline());
  });

  it('Escape cierra el selector de color, no el modal', async () => {
    await render();
    await click('[aria-label="Elegir otro color"]');
    const escape = () => new KeyboardEvent('keydown', { key: 'Escape', bubbles: true });
    document.body.appendChild(el);
    el.querySelector('app-color-picker input')!.dispatchEvent(escape());
    await settle();
    expect(el.querySelector('app-color-picker')).toBeNull();
    expect(closed).toBe(0);
    el.querySelector('#discipline-name')!.dispatchEvent(escape());
    expect(closed).toBe(1);
    el.remove();
  });

  it('solo ofrece cuentas de ingreso activas e imputables', async () => {
    await render();
    await click('[aria-haspopup="listbox"]');
    const options = Array.from(el.querySelectorAll('[role="option"]'));
    const names = (disabled: boolean) =>
      options
        .filter((o) => o.hasAttribute('aria-disabled') === disabled)
        .map((o) => o.textContent!.trim());
    expect(names(false)).toEqual([
      'Sin asignar',
      '4.1.03Ingresos por fútbol',
      '4.1.04Ingresos por natación',
    ]);
    expect(names(true)).toEqual(['4Ingresos']);
  });

  it('informa qué está repetido y quién tiene el código, y se limpia al corregirlo', async () => {
    await render();
    await fillRequired();
    await type('#discipline-code', 'VOL');
    await reject(409, 'DUPLICATE_VALUE', {
      fields: ['code', 'name'],
      discipline: { id: 9, name: 'Vóley' },
    });
    expect(text()).toContain('Ese código ya lo usa la disciplina Vóley.');
    expect(text()).toContain('Ya existe una disciplina con ese nombre.');
    expect(submitButton().disabled).toBe(true);

    await type('#discipline-code', 'HAND');
    expect(text()).not.toContain('Ese código ya lo usa');
    expect(submitButton().disabled).toBe(true);
    await type('#discipline-name', 'Handball mixto');
    expect(submitButton().disabled).toBe(false);
  });

  it('si la cuenta dejó de estar disponible dice por qué y deja elegir otra', async () => {
    await render(discipline());
    await type('#discipline-name', 'Fútbol 11');
    await reject(409, 'INVALID_ACCOUNT', { reason: 'INACTIVE' });
    http
      .expectOne('/api/accounts')
      .flush(PLAN.map((a) => (a.id === 3 ? { ...a, isActive: false } : a)));
    await settle();
    expect(el.querySelector('[role="alert"]')!.textContent!.trim()).toBe(
      'La cuenta 4.1.03 Ingresos por fútbol ya no se puede usar: se desactivó. Elegí otra.',
    );
    expect(submitButton().disabled).toBe(true);

    await click('[aria-haspopup="listbox"]');
    await click('#income-account-4');
    expect(el.querySelector('[role="alert"]')).toBeNull();
    expect(submitButton().disabled).toBe(false);
  });

  it('al editar precarga los datos y avisa que los grupos no cambian solo si cambia una sugerencia', async () => {
    await render(discipline());
    expect((el.querySelector('#discipline-fee') as HTMLInputElement).value).toBe('12.000');
    expect(submitButton().disabled).toBe(true);
    await type('#discipline-name', 'Fútbol 11');
    expect(submitButton().disabled).toBe(false);
    expect(text()).not.toContain('conservan');
    await type('#discipline-fee', '13500');
    expect(text()).toContain(
      'Los 4 grupos de Fútbol conservan el precio y la cuenta que tienen. Lo nuevo se usa en los grupos que crees desde ahora.',
    );
  });

  it('mientras guarda no se puede confirmar de nuevo ni cerrar', async () => {
    await render();
    await fillRequired();
    await click('button[type="submit"]');
    expect(submitButton().textContent).toContain('Guardando…');
    expect(submitButton().disabled).toBe(true);
    await click('[aria-label="Cerrar"]');
    expect(closed).toBe(0);
    http.expectOne('/api/disciplines').flush(discipline());
    await settle();
    expect(saved).toHaveLength(1);
  });
});
