import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PERSON_SEARCH_DELAY_MS, ThirdPartyFormDialog } from './third-party-form-dialog';
import { ThirdParty } from './third-parties.service';
import { linkedPerson, personResult, thirdParty } from './testing';

describe('ThirdPartyFormDialog', () => {
  let fixture: ComponentFixture<ThirdPartyFormDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let saved: ThirdParty[];

  async function render(existing: ThirdParty | null = null): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ThirdPartyFormDialog);
    if (existing) {
      fixture.componentRef.setInput('thirdPartyId', existing.id);
      fixture.componentRef.setInput('thirdParty', existing);
    }
    saved = [];
    fixture.componentInstance.saved.subscribe((tp) => saved.push(tp));
    fixture.detectChanges();
    await settle();
    el = fixture.nativeElement as HTMLElement;
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  afterEach(() => http.verify());

  const text = (node: Element) => node.textContent!.replace(/\s+/g, ' ').trim();
  const submitButton = () => el.querySelector('button[type="submit"]') as HTMLButtonElement;
  const toggle = () => el.querySelector('button[role="switch"]') as HTMLButtonElement;
  const field = (id: string) => el.querySelector(`#${id}`) as HTMLInputElement | null;

  async function type(id: string, value: string): Promise<void> {
    const input = field(id)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
  }

  async function submit(): Promise<void> {
    submitButton().click();
    await fixture.whenStable();
  }

  async function searchPeople(query: string, results = [personResult()]): Promise<void> {
    await type('tp-person', query);
    await new Promise((resolve) => setTimeout(resolve, PERSON_SEARCH_DELAY_MS + 20));
    http.expectOne((r) => r.url === '/api/people/search').flush(results);
    await settle();
  }

  it('sin razón social no deja confirmar y la marca', async () => {
    await render();
    expect(submitButton().disabled).toBe(true);

    await type('tp-legal-name', '   ');

    expect(text(el)).toContain('La razón social es obligatoria.');
    expect(submitButton().disabled).toBe(true);
  });

  it('crea con la razón social sola, sin CUIT', async () => {
    await render();
    await type('tp-legal-name', ' Kiosco La Esquina ');
    await submit();

    const request = http.expectOne('/api/third-parties');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      legalName: 'Kiosco La Esquina',
      taxId: null,
      personId: null,
      email: null,
      phone: null,
      address: null,
      notes: null,
    });
    request.flush(thirdParty({ legalName: 'Kiosco La Esquina', taxId: null }));
    await settle();
    expect(saved).toHaveLength(1);
  });

  it('manda el CUIT solo con los números y lo muestra con guiones', async () => {
    await render();
    await type('tp-legal-name', 'Ferretería Ríos');
    await type('tp-tax-id', '30714523986');
    expect(field('tp-tax-id')!.value).toBe('30-71452398-6');

    await submit();
    const request = http.expectOne('/api/third-parties');
    expect(request.request.body.taxId).toBe('30714523986');
    request.flush(thirdParty());
    await settle();
  });

  it('un CUIT sin 11 números se marca y no se manda', async () => {
    await render();
    await type('tp-legal-name', 'Ferretería Ríos');
    await type('tp-tax-id', '30-7145239-6');

    expect(text(el)).toContain('El CUIT tiene que tener 11 números');
    expect(field('tp-tax-id')!.getAttribute('aria-invalid')).toBe('true');
    expect(submitButton().disabled).toBe(true);
  });

  it('un CUIT repetido dice qué tercero lo tiene', async () => {
    await render();
    await type('tp-legal-name', 'Ferretería Ríos Hnos.');
    await type('tp-tax-id', '30-71452398-6');
    await submit();

    http.expectOne('/api/third-parties').flush(
      {
        status: 409,
        title: 'Ya existe',
        code: 'DUPLICATE_TAX_ID',
        details: { thirdParty: { id: 1, legalName: 'Ferretería Ríos' } },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();

    expect(text(el)).toContain('Ya existe un tercero con este CUIT: Ferretería Ríos.');
    expect(submitButton().disabled).toBe(true);

    await type('tp-tax-id', '30-11111111-8');
    expect(submitButton().disabled).toBe(false);
  });

  it('al vincular una persona, muestra su contacto y no deja cargar uno propio', async () => {
    await render();
    await type('tp-legal-name', 'Medina Instalaciones');
    await type('tp-email', 'propio@empresa.com');
    toggle().click();
    await fixture.whenStable();

    expect(toggle().getAttribute('aria-checked')).toBe('true');
    expect(field('tp-email')).toBeNull();
    expect(text(el)).toContain('se reemplazan por los de la persona');
    expect(submitButton().disabled).toBe(true);

    await searchPeople('medina', [
      personResult({ id: 3, firstName: 'Héctor', thirdParty: { id: 9, legalName: 'Transportes Ríos' } }),
      personResult(),
    ]);
    const options = Array.from(el.querySelectorAll('[role="option"]'));
    expect(options[0].getAttribute('aria-disabled')).toBe('true');
    expect(text(options[0])).toContain('Ya vinculada a Transportes Ríos');

    (options[1] as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(text(el)).toContain('Medina, Juan Carlos · DNI 23.456.789');
    expect(text(el)).toContain('jc.medina@correo.com.ar');
    expect(text(el)).toContain('Sin dirección');

    await submit();
    const request = http.expectOne('/api/third-parties');
    expect(request.request.body).toEqual(
      expect.objectContaining({ personId: 7, email: null, phone: null, address: null }),
    );
    request.flush(thirdParty({ person: linkedPerson(), email: null, phone: null, address: null }));
    await settle();
  });

  it('una persona ya vinculada a otro tercero dice a cuál', async () => {
    await render();
    await type('tp-legal-name', 'Corralón Ríos');
    toggle().click();
    await fixture.whenStable();
    await searchPeople('medina');
    (el.querySelector('[role="option"]') as HTMLButtonElement).click();
    await fixture.whenStable();
    await submit();

    http.expectOne('/api/third-parties').flush(
      {
        status: 409,
        title: 'Ya vinculada',
        code: 'PERSON_ALREADY_LINKED',
        details: { thirdParty: { id: 9, legalName: 'Transportes Ríos' } },
      },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();

    expect(text(el)).toContain('Esta persona ya está vinculada a Transportes Ríos');
    expect(submitButton().disabled).toBe(true);
  });

  it('al editar un tercero vinculado, quitar el vínculo deja el contacto vacío para cargarlo', async () => {
    await render(thirdParty({ person: linkedPerson(), email: null, phone: null, address: null }));
    expect(toggle().getAttribute('aria-checked')).toBe('true');
    expect(submitButton().disabled).toBe(true);

    const unlink = Array.from(el.querySelectorAll('button')).find((b) => text(b) === 'Quitar vínculo')!;
    unlink.click();
    await fixture.whenStable();

    expect(toggle().getAttribute('aria-checked')).toBe('false');
    expect(field('tp-email')!.value).toBe('');
    expect(field('tp-phone')!.value).toBe('');
    expect(field('tp-address')!.value).toBe('');

    await type('tp-phone', '351 111-2222');
    await submit();
    const request = http.expectOne('/api/third-parties/1');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual(
      expect.objectContaining({ personId: null, phone: '351 111-2222', email: null }),
    );
    request.flush(thirdParty({ phone: '351 111-2222', email: null, address: null }));
    await settle();
    expect(saved).toHaveLength(1);
  });

  it('al editar, sin cambios no deja guardar; con cambios manda los datos nuevos', async () => {
    await render(thirdParty());
    expect(field('tp-tax-id')!.value).toBe('30-71452398-6');
    expect(submitButton().disabled).toBe(true);

    await type('tp-notes', 'Pedir factura A.');
    expect(submitButton().disabled).toBe(false);
    await submit();

    const request = http.expectOne('/api/third-parties/1');
    expect(request.request.body).toEqual({
      legalName: 'Ferretería Ríos',
      taxId: '30714523986',
      personId: null,
      email: 'contacto@ferreteriarios.com.ar',
      phone: '351 472-3310',
      address: 'Av. Colón 2240, Córdoba',
      notes: 'Pedir factura A.',
    });
    request.flush(thirdParty({ notes: 'Pedir factura A.' }));
    await settle();
  });
});
