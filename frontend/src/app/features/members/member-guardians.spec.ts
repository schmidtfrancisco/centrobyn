import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { father, minorMember, mother } from './guardian-testing';
import { Guardian } from './guardians.service';
import { MemberGuardians } from './member-guardians';

const URL = '/api/members/5/guardians';

describe('MemberGuardians', () => {
  let fixture: ComponentFixture<MemberGuardians>;
  let http: HttpTestingController;
  let el: HTMLElement;

  async function render(guardians: Guardian[]): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MemberGuardians);
    fixture.componentRef.setInput('member', minorMember());
    el = fixture.nativeElement as HTMLElement;
    await settle();
    http.expectOne(URL).flush(guardians);
    await settle();
  }

  afterEach(() => http.verify());

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  const clean = (node: Element | null) => node?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  /** El texto visible, con un espacio entre elementos. */
  const words = (node: Element | null): string => {
    const parts: string[] = [];
    const walker = document.createTreeWalker(
      node ?? document.createElement('div'),
      NodeFilter.SHOW_TEXT,
    );
    while (walker.nextNode()) {
      const text = walker.currentNode.textContent?.trim();
      if (text) {
        parts.push(text);
      }
    }
    return parts.join(' ').replace(/\s+/g, ' ');
  };
  const button = (label: string, root: ParentNode = el) =>
    Array.from(root.querySelectorAll<HTMLButtonElement>('button')).find((b) => clean(b) === label);
  const rows = () => Array.from(el.querySelectorAll<HTMLElement>('ul[aria-label] > li'));

  async function openMenu(name: string): Promise<HTMLElement> {
    el.querySelector<HTMLButtonElement>(`[aria-label="Acciones de ${name}"]`)!.click();
    await settle();
    return el.querySelector<HTMLElement>('[role="menu"]')!;
  }

  it('lista a cada responsable con su nombre, rol, celular y email, y marca al primario', async () => {
    await render([mother(), father()]);
    expect(rows().map(words)).toEqual([
      'Bianchi, Gabriela Noemí Madre Primario Celular: 351 602-7734 Email: gabriela.bianchi@correo.com.ar ···',
      'Sosa, Marcelo Fabián Padre Celular: 351 415-2280 Email: marcelo.sosa@correo.com.ar ···',
    ]);
    expect(button('Vincular responsable')).toBeTruthy();
  });

  it('el primario ofrece editar y desvincular, pero no pasar a primario', async () => {
    await render([mother(), father()]);
    const menu = await openMenu('Bianchi, Gabriela Noemí');
    expect(Array.from(menu.querySelectorAll('[role="menuitem"]')).map(clean)).toEqual([
      'Editar',
      'Desvincular',
    ]);
  });

  it('los demás ofrecen editar, pasar a primario y desvincular', async () => {
    await render([mother(), father()]);
    const menu = await openMenu('Sosa, Marcelo Fabián');
    expect(Array.from(menu.querySelectorAll('[role="menuitem"]')).map(clean)).toEqual([
      'Editar',
      'Pasar a primario',
      'Desvincular',
    ]);
  });

  it('pasar a primario muestra la lista que devuelve el servidor', async () => {
    await render([mother(), father()]);
    const menu = await openMenu('Sosa, Marcelo Fabián');
    button('Pasar a primario', menu)!.click();
    await settle();
    button('Pasar a primario', el.querySelector('[role="dialog"]')!)!.click();
    await settle();
    http
      .expectOne({ method: 'POST', url: `${URL}/12/make-primary` })
      .flush([father({ isPrimary: true }), mother({ isPrimary: false })]);
    await settle();

    expect(el.querySelector('[role="dialog"]')).toBeNull();
    expect(words(rows()[0])).toContain('Sosa, Marcelo Fabián Padre Primario');
    expect(clean(rows()[1])).not.toContain('Primario');
  });

  it('después de vincular vuelve a pedir los responsables', async () => {
    await render([mother()]);
    button('Vincular responsable')!.click();
    await settle();
    expect(clean(el.querySelector('[role="dialog"] h3'))).toBe('Vincular responsable');

    fixture.debugElement
      .query((d) => d.name === 'app-guardian-form-dialog')
      .componentInstance.saved.emit(father());
    await settle();
    http.expectOne(URL).flush([mother(), father()]);
    await settle();
    expect(el.querySelector('[role="dialog"]')).toBeNull();
    expect(rows().length).toBe(2);
  });

  it('editar abre el modal con los datos del responsable', async () => {
    await render([mother(), father()]);
    const menu = await openMenu('Sosa, Marcelo Fabián');
    button('Editar', menu)!.click();
    await settle();
    expect(clean(el.querySelector('[role="dialog"] h3'))).toBe('Editar responsable');
    expect(el.querySelector<HTMLInputElement>('#rg-nombre')!.value).toBe('Marcelo Fabián');
  });

  it('si no puede cargarlos, permite reintentar', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MemberGuardians);
    fixture.componentRef.setInput('member', minorMember());
    el = fixture.nativeElement as HTMLElement;
    await settle();
    http.expectOne(URL).flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(clean(el)).toContain('No pudimos cargar los responsables del socio.');

    button('Reintentar')!.click();
    await settle();
    http.expectOne(URL).flush([mother()]);
    await settle();
    expect(rows().length).toBe(1);
  });
});
