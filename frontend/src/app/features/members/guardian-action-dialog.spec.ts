import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { GuardianAction, GuardianActionDialog } from './guardian-action-dialog';
import { father, mother } from './guardian-testing';
import { Guardian } from './guardians.service';

const URL = '/api/members/5/guardians';

describe('GuardianActionDialog', () => {
  let fixture: ComponentFixture<GuardianActionDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let changed: (Guardian[] | null)[];

  async function render(action: GuardianAction, guardian: Guardian, guardians: Guardian[]) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(GuardianActionDialog);
    fixture.componentRef.setInput('action', action);
    fixture.componentRef.setInput('memberId', 5);
    fixture.componentRef.setInput('guardian', guardian);
    fixture.componentRef.setInput('guardians', guardians);
    el = fixture.nativeElement as HTMLElement;
    changed = [];
    fixture.componentInstance.changed.subscribe((list) => changed.push(list));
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
  const button = (label: string) =>
    Array.from(el.querySelectorAll<HTMLButtonElement>('button')).find((b) => clean(b) === label);
  const body = () => clean(el.querySelector('[role="dialog"]'));

  it('pasar a primario: nombra al anterior y avisa que los cargos emitidos siguen a su nombre', async () => {
    await render('make-primary', father(), [mother(), father()]);
    expect(body()).toContain(
      'Sosa, Marcelo Fabián pasa a ser el responsable primario de este socio, en lugar de Bianchi, Gabriela Noemí.',
    );
    expect(body()).toContain('Los cargos ya emitidos siguen a nombre de Bianchi, Gabriela Noemí.');

    button('Pasar a primario')!.click();
    await settle();
    const updated = [father({ isPrimary: true }), mother({ isPrimary: false })];
    http.expectOne({ method: 'POST', url: `${URL}/12/make-primary` }).flush(updated);
    await settle();
    expect(changed).toEqual([updated]);
  });

  it('desvincular a un secundario: la persona sigue registrada', async () => {
    await render('unlink', father(), [mother(), father()]);
    expect(body()).toContain(
      'Sosa, Marcelo Fabián deja de ser responsable de este socio. La persona sigue registrada en el club.',
    );
    expect(el.querySelector('[role="radiogroup"]')).toBeNull();

    button('Desvincular')!.click();
    await settle();
    http.expectOne({ method: 'DELETE', url: `${URL}/12` }).flush(null, {
      status: 204,
      statusText: 'No Content',
    });
    await settle();
    expect(changed).toEqual([null]);
  });

  it('desvincular al primario exige elegir quién pasa a serlo', async () => {
    await render('unlink', mother(), [mother(), father()]);
    expect(body()).toContain('Es el responsable primario. Elegí quién pasa a ser el primario:');
    const options = Array.from(el.querySelectorAll<HTMLElement>('[role="radio"]'));
    expect(options.map(words)).toEqual(['Sosa, Marcelo Fabián Padre']);
    expect(button('Desvincular')!.disabled).toBe(true);

    options[0].click();
    await settle();
    expect(options[0].getAttribute('aria-checked')).toBe('true');
    expect(button('Desvincular')!.disabled).toBe(false);

    button('Desvincular')!.click();
    await settle();
    http
      .expectOne({ method: 'DELETE', url: `${URL}/11?newPrimaryId=12` })
      .flush(null, { status: 204, statusText: 'No Content' });
    await settle();
    expect(changed).toEqual([null]);
  });

  it('al único responsable no se lo puede desvincular: solo se puede cerrar', async () => {
    await render('unlink', mother(), [mother()]);
    expect(clean(el.querySelector('h3'))).toBe('No se puede desvincular');
    expect(body()).toContain(
      'Bianchi, Gabriela Noemí es el único responsable de este socio, y un socio menor de edad tiene que tener al menos uno.',
    );
    expect(button('Desvincular')).toBeUndefined();
    expect(button('Cerrar')).toBeTruthy();
  });

  it('si el servidor dice que es el último, muestra el bloqueo', async () => {
    await render('unlink', father(), [mother(), father()]);
    button('Desvincular')!.click();
    await settle();
    http
      .expectOne({ method: 'DELETE', url: `${URL}/12` })
      .flush(
        { status: 409, code: 'LAST_GUARDIAN', title: 'Último' },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();
    expect(clean(el.querySelector('h3'))).toBe('No se puede desvincular');
    expect(changed).toEqual([]);
  });
});
