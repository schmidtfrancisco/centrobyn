import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { UserActionDialog, UserActionKind } from './user-action-dialog';
import { User } from './users.service';
import { user } from './testing';

describe('UserActionDialog', () => {
  let fixture: ComponentFixture<UserActionDialog>;
  let http: HttpTestingController;
  let el: HTMLElement;
  let done: User[];

  async function render(kind: UserActionKind, target: User = user()): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(UserActionDialog);
    fixture.componentRef.setInput('user', target);
    fixture.componentRef.setInput('kind', kind);
    done = [];
    fixture.componentInstance.done.subscribe((u) => done.push(u));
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
  const button = (label: string) =>
    Array.from(el.querySelectorAll('button')).find((b) => text(b) === label) as HTMLButtonElement;

  it('reactivar a quien ya entró: vuelve con su contraseña de siempre', async () => {
    await render('reactivate', user({ status: 'INACTIVE' }));
    expect(text(el)).toContain('va a poder volver a entrar con su contraseña de siempre.');
  });

  it('reactivar a quien nunca entró: avisa que va a necesitar el enlace', async () => {
    await render('reactivate', user({ status: 'INACTIVE', lastLoginAt: null }));
    expect(text(el)).toContain('Todavía no definió su contraseña');
  });

  it('desbloquea y emite el usuario que devuelve la API', async () => {
    await render(
      'unlock',
      user({ id: 7, status: 'LOCKED', lockedUntil: new Date().toISOString() }),
    );
    expect(text(el)).toContain('por intentos fallidos');

    button('Desbloquear').click();
    const request = http.expectOne('/api/users/7/unlock');
    expect(request.request.method).toBe('POST');
    request.flush(user({ id: 7 }));
    await settle();
    expect(done.map((u) => u.id)).toEqual([7]);
  });

  it('el enlace para cambiar la contraseña usa send-link y aclara que sigue entrando con la actual', async () => {
    await render('reset');
    expect(text(el)).toContain('Puede seguir entrando con la actual hasta que lo use');

    button('Enviar enlace').click();
    http.expectOne('/api/users/2/send-link').flush(user());
    await settle();
    expect(done).toHaveLength(1);
  });

  it('si falla, lo dice y no cierra', async () => {
    await render('deactivate');
    button('Desactivar usuario').click();
    http
      .expectOne('/api/users/2/deactivate')
      .flush({ status: 500, title: 'x' }, { status: 500, statusText: 'Server Error' });
    await settle();

    expect(text(el)).toContain('No pudimos desactivar el usuario.');
    expect(done).toHaveLength(0);
  });
});
