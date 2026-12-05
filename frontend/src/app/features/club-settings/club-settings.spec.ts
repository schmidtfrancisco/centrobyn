import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { memberCategory } from '../member-categories/testing';
import { MemberCategory } from '../member-categories/member-categories.service';
import { ClubSettingsPage } from './club-settings';
import { ClubSettings, ClubSettingsRequest, OtherConcept } from './club-settings.service';
import { clubSettings, otherConcept } from './testing';

describe('ClubSettingsPage', () => {
  let fixture: ComponentFixture<ClubSettingsPage>;
  let http: HttpTestingController;
  let el: HTMLElement;

  const CATEGORIES: MemberCategory[] = [
    memberCategory({ id: 1, name: 'Pleno' }),
    memberCategory({ id: 2, name: 'Cadete' }),
    memberCategory({ id: 3, name: 'Vitalicio', isActive: false }),
  ];
  const CONCEPTS: OtherConcept[] = [
    otherConcept(),
    otherConcept({ id: 8, code: 'REINSC', name: 'Reinscripción', currentPrice: 8000 }),
    otherConcept({ id: 9, code: 'CARNET', name: 'Carnet', currentPrice: null }),
    otherConcept({ id: 10, code: 'VIEJO', name: 'Inscripción 2020', isActive: false }),
  ];

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  async function render(settings: ClubSettings = clubSettings()): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ClubSettingsPage);
    fixture.detectChanges();
    http.expectOne('/api/club-settings').flush(settings);
    http.expectOne('/api/member-categories').flush(CATEGORIES);
    http.expectOne('/api/billable-concepts?type=OTHER').flush(CONCEPTS);
    await settle();
    el = fixture.nativeElement as HTMLElement;
  }

  afterEach(() => http.verify());

  const text = (node: Element | null) => node!.textContent!.replace(/\s+/g, ' ').trim();
  const field = (id: string) => el.querySelector(`#${id}`) as HTMLInputElement;
  const button = (label: string) =>
    Array.from(el.querySelectorAll('button')).find((b) => text(b) === label) as HTMLButtonElement;
  const banners = () => Array.from(el.querySelectorAll('[role="status"]')).map(text);
  const selectTrigger = (labelId: string) =>
    el.querySelector(`button[aria-labelledby="${labelId}"]`) as HTMLButtonElement;
  const options = () => Array.from(el.querySelectorAll('[role="option"]')) as HTMLElement[];

  async function type(id: string, value: string): Promise<void> {
    const input = field(id);
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  async function click(target: HTMLElement): Promise<void> {
    target.click();
    await fixture.whenStable();
  }

  it('muestra los valores actuales de la configuración', async () => {
    await render();

    expect(field('cs-name').value).toBe('Centro Blanco y Negro');
    expect(field('cs-grace').value).toBe('10');
    expect(field('cs-due').value).toBe('10');
    expect(field('cs-morosity').value).toBe('90');
    expect(text(selectTrigger('cs-category-label'))).toBe('Pleno');
    expect(text(selectTrigger('cs-concept-label'))).toBe('Inscripción');
    expect(field('cs-first-desk').value).toBe('1521');
    expect(field('cs-first-collector').value).toBe('1');
    expect(field('cs-first-income').value).toBe('1');
    expect(text(el)).toContain('El primer recibo va a ser el N° 001521.');
    expect(banners()).toEqual([]);
    expect(button('Guardar cambios').disabled).toBe(true);
    expect(button('Descartar cambios').disabled).toBe(true);
  });

  it('avisa qué no se va a poder hacer si falta la categoría o el concepto', async () => {
    await render(clubSettings({ fullMemberCategory: null, enrollmentConcept: null }));

    expect(banners()).toEqual([
      'Falta elegir la categoría de socio pleno. Hasta que la elijas, no se van a poder crear grupos.',
      'Falta elegir el concepto de inscripción. Hasta que lo elijas, no se van a poder dar de alta socios que cobran inscripción.',
    ]);
    expect(text(selectTrigger('cs-category-label'))).toBe('Elegí una categoría');
    expect(text(selectTrigger('cs-concept-label'))).toBe('Elegí un concepto');
  });

  it('avisa si la categoría o el concepto configurados se desactivaron', async () => {
    await render(
      clubSettings({
        fullMemberCategory: { id: 3, name: 'Vitalicio', isActive: false },
        enrollmentConcept: {
          id: 10,
          name: 'Inscripción 2020',
          isActive: false,
          hasIncomeAccount: true,
          currentPrice: 15000,
        },
      }),
    );

    expect(banners()).toEqual([
      'La categoría de socio pleno «Vitalicio» está desactivada en Categorías. Elegí otra o reactivala.',
      'El concepto de inscripción «Inscripción 2020» está desactivado en Conceptos y precios. Elegí otro o reactivalo.',
    ]);
    expect(text(selectTrigger('cs-category-label'))).toBe('Vitalicio Inactiva');
    expect(text(selectTrigger('cs-concept-label'))).toBe('Inscripción 2020 Inactivo');
  });

  it('avisa si el concepto de inscripción no tiene precio vigente o cuenta de ingreso', async () => {
    const concept = clubSettings().enrollmentConcept!;
    await render(clubSettings({ enrollmentConcept: { ...concept, currentPrice: null } }));
    expect(banners()).toEqual([
      'El concepto de inscripción «Inscripción» no tiene precio vigente. Hasta que se lo cargues en Conceptos y precios, no se van a poder dar de alta socios que cobran inscripción.',
    ]);
    http.verify();
    TestBed.resetTestingModule();

    await render(clubSettings({ enrollmentConcept: { ...concept, hasIncomeAccount: false } }));
    expect(banners()[0]).toContain('«Inscripción» no tiene cuenta de ingreso. Hasta que');
  });

  it('con grupos creados, la categoría no se puede cambiar y se explica por qué', async () => {
    await render(
      clubSettings({
        hasGroups: true,
        fullMemberCategory: { id: 3, name: 'Vitalicio', isActive: false },
      }),
    );

    expect(selectTrigger('cs-category-label').disabled).toBe(true);
    expect(text(el)).toContain(
      'No se puede cambiar porque ya hay grupos creados: sus tarifas de socio pleno dependen de esta categoría.',
    );
    expect(banners()[0]).toBe(
      'La categoría de socio pleno «Vitalicio» está desactivada en Categorías. Como ya hay grupos, no se puede cambiar: reactivala en Categorías.',
    );
  });

  it('sin categoría configurada se puede elegir aunque haya grupos', async () => {
    await render(clubSettings({ hasGroups: true, fullMemberCategory: null }));

    expect(selectTrigger('cs-category-label').disabled).toBe(false);
  });

  it('ofrece solo las categorías activas', async () => {
    await render();

    await click(selectTrigger('cs-category-label'));

    expect(options().map(text)).toEqual(['Pleno', 'Cadete']);
    expect(options()[0].getAttribute('aria-selected')).toBe('true');
  });

  it('ofrece solo los conceptos esporádicos activos, con su precio vigente', async () => {
    await render();

    await click(selectTrigger('cs-concept-label'));

    const parts = (option: HTMLElement) =>
      Array.from(option.querySelectorAll('span'))
        .map(text)
        .filter((part) => part !== '');
    expect(options().map(parts)).toEqual([
      ['Inscripción', '$15.000'],
      ['Reinscripción', '$8.000'],
      ['Carnet', 'Sin precio'],
    ]);
  });

  it('un talonario con recibos muestra su próximo número sin poder editarlo; los otros siguen editables', async () => {
    await render(
      clubSettings({
        receiptBooks: {
          desk: { nextNumber: 1522, locked: true },
          collector: { nextNumber: 341, locked: true },
          income: { nextNumber: 1, locked: false },
        },
      }),
    );

    expect(field('cs-first-desk')).toBeNull();
    expect(field('cs-first-collector')).toBeNull();
    expect(field('cs-first-income').value).toBe('1');
    expect(text(el)).toContain('Próximo recibo N° 001522');
    expect(text(el)).toContain('Próximo recibo N° 000341');
    expect(text(el)).toContain(
      'Ya se emitieron recibos: la numeración sigue sola y no se puede cambiar.',
    );
  });

  it('valida los rangos e indica cuál es', async () => {
    await render();

    await type('cs-grace', '120');
    await type('cs-due', '31');

    expect(text(el)).toContain('Tiene que ser un número entre 0 y 90.');
    expect(text(el)).toContain('Tiene que ser un día entre 1 y 28.');
    expect(field('cs-grace').getAttribute('aria-invalid')).toBe('true');
    expect(button('Guardar cambios').disabled).toBe(true);
    expect(button('Descartar cambios').disabled).toBe(false);
  });

  it('la morosidad prolongada tiene que ser mayor que la tolerancia', async () => {
    await render();

    await type('cs-morosity', '10');
    expect(text(el)).toContain('Tiene que ser mayor que la tolerancia (10 días).');
    expect(button('Guardar cambios').disabled).toBe(true);

    await type('cs-morosity', '11');
    expect(text(el)).not.toContain('Tiene que ser mayor que la tolerancia (10 días).');
    expect(button('Guardar cambios').disabled).toBe(false);
  });

  it('sin nombre del club no se puede guardar', async () => {
    await render();

    await type('cs-name', '   ');

    expect(button('Guardar cambios').disabled).toBe(true);
  });

  it('guarda los cambios y manda solo los talonarios que cambiaron, con el primer número', async () => {
    await render();
    await type('cs-name', 'Club Blanco y Negro');
    await click(selectTrigger('cs-concept-label'));
    await click(options()[1]);
    await type('cs-first-income', '300');

    await click(button('Guardar cambios'));

    const request = http.expectOne({ method: 'PUT', url: '/api/club-settings' });
    expect(request.request.body as ClubSettingsRequest).toEqual({
      clubName: 'Club Blanco y Negro',
      gracePeriodDays: 10,
      paymentDueDay: 10,
      morosityProlongedDays: 90,
      fullMemberCategoryId: 1,
      enrollmentConceptId: 8,
      receiptBooks: {
        desk: { firstNumber: null },
        collector: { firstNumber: null },
        income: { firstNumber: 300 },
      },
    });
    expect(text(button('Guardando…'))).toBe('Guardando…');
    expect(button('Guardando…').disabled).toBe(true);

    request.flush(
      clubSettings({
        clubName: 'Club Blanco y Negro',
        enrollmentConcept: {
          id: 8,
          name: 'Reinscripción',
          isActive: true,
          hasIncomeAccount: true,
          currentPrice: 8000,
        },
        receiptBooks: {
          desk: { nextNumber: 1521, locked: false },
          collector: { nextNumber: 1, locked: false },
          income: { nextNumber: 300, locked: false },
        },
      }),
    );
    await settle();

    expect(text(el)).toContain('Cambios guardados');
    expect(button('Guardar cambios').disabled).toBe(true);
    expect(text(selectTrigger('cs-concept-label'))).toBe('Reinscripción');
  });

  it('antes de guardar un cambio de tolerancia advierte que cambia el estado de los socios con deuda', async () => {
    await render();
    await type('cs-grace', '15');

    await click(button('Guardar cambios'));

    const dialog = el.querySelector('[role="dialog"]')!;
    expect(dialog.getAttribute('aria-label')).toBe('Cambiar los días de tolerancia');
    expect(text(dialog)).toContain(
      'Pasás de 10 a 15 días de tolerancia. Desde que guardes, el estado de todos los socios con deuda se calcula con el valor nuevo',
    );
    http.expectNone({ method: 'PUT' });

    await click(Array.from(dialog.querySelectorAll('button')).find((b) => text(b) === 'Cancelar')!);
    expect(el.querySelector('[role="dialog"]')).toBeNull();
    http.expectNone({ method: 'PUT' });

    await click(button('Guardar cambios'));
    const confirm = Array.from(el.querySelectorAll('[role="dialog"] button')).find(
      (b) => text(b) === 'Guardar cambios',
    ) as HTMLButtonElement;
    await click(confirm);

    const request = http.expectOne({ method: 'PUT', url: '/api/club-settings' });
    expect((request.request.body as ClubSettingsRequest).gracePeriodDays).toBe(15);
    request.flush(clubSettings({ gracePeriodDays: 15 }));
    await settle();
    expect(el.querySelector('[role="dialog"]')).toBeNull();
  });

  it('descartar vuelve a los valores guardados', async () => {
    await render();
    await type('cs-grace', '15');
    await type('cs-first-desk', '2000');

    await click(button('Descartar cambios'));

    expect(field('cs-grace').value).toBe('10');
    expect(field('cs-first-desk').value).toBe('1521');
    expect(button('Guardar cambios').disabled).toBe(true);
  });

  it('si el talonario se bloqueó mientras editaba, lo muestra bloqueado y lo explica', async () => {
    await render();
    await type('cs-first-desk', '2000');

    await click(button('Guardar cambios'));
    http
      .expectOne({ method: 'PUT', url: '/api/club-settings' })
      .flush(
        { status: 409, title: 'Bloqueado', code: 'RECEIPT_BOOK_LOCKED', details: { book: 'DESK' } },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();
    http.expectOne({ method: 'GET', url: '/api/club-settings' }).flush(
      clubSettings({
        receiptBooks: {
          desk: { nextNumber: 1522, locked: true },
          collector: { nextNumber: 1, locked: false },
          income: { nextNumber: 1, locked: false },
        },
      }),
    );
    await settle();

    expect(text(el.querySelector('[role="alert"]'))).toContain(
      'se emitió el primer recibo de «Secretaría»',
    );
    expect(field('cs-first-desk')).toBeNull();
    expect(text(el)).toContain('Próximo recibo N° 001522');
  });

  it('muestra el error de la categoría que se desactivó recién', async () => {
    await render();
    await click(selectTrigger('cs-category-label'));
    await click(options()[1]);

    await click(button('Guardar cambios'));
    http
      .expectOne({ method: 'PUT', url: '/api/club-settings' })
      .flush(
        { status: 409, title: 'Inactiva', code: 'CATEGORY_INACTIVE' },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();
    http.expectOne('/api/member-categories').flush(CATEGORIES);
    http.expectOne('/api/billable-concepts?type=OTHER').flush(CONCEPTS);
    await settle();

    expect(text(el)).toContain('Esa categoría se desactivó recién. Elegí otra.');
    expect(button('Guardar cambios').disabled).toBe(true);
  });

  it('sin rol de administrador avisa que no tiene acceso', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ClubSettingsPage);
    fixture.detectChanges();
    http
      .expectOne('/api/club-settings')
      .flush(
        { status: 403, title: 'Prohibido', code: 'FORBIDDEN' },
        { status: 403, statusText: 'Forbidden' },
      );
    http.expectOne('/api/member-categories').flush(CATEGORIES);
    http.expectOne('/api/billable-concepts?type=OTHER').flush(CONCEPTS);
    await settle();
    el = fixture.nativeElement as HTMLElement;

    expect(text(el)).toContain('No tenés acceso a la configuración del club');
    expect(el.querySelector('form')).toBeNull();
  });
});
