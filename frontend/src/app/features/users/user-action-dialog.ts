import { Component, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideCircleX,
  LucideDynamicIcon,
  LucideLockOpen,
  LucidePower,
  LucideRotateCcw,
  LucideSend,
  LucideX,
  type LucideIcon,
} from '@lucide/angular';
import { formatTimeOrDay } from '../../shared/format/date';
import { formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { User, UserAction, UsersService } from './users.service';

/** Las confirmaciones del menú «···». `invite` y `reset` son el mismo envío de enlace. */
export type UserActionKind = 'deactivate' | 'reactivate' | 'unlock' | 'invite' | 'reset';

interface ActionCopy {
  title: string;
  button: string;
  icon: LucideIcon;
  api: UserAction;
  failure: string;
}

const ACTIONS: Record<UserActionKind, ActionCopy> = {
  deactivate: {
    title: 'Desactivar usuario',
    button: 'Desactivar usuario',
    icon: LucidePower,
    api: 'deactivate',
    failure: 'No pudimos desactivar el usuario.',
  },
  reactivate: {
    title: 'Reactivar usuario',
    button: 'Reactivar usuario',
    icon: LucideRotateCcw,
    api: 'reactivate',
    failure: 'No pudimos reactivar el usuario.',
  },
  unlock: {
    title: 'Desbloquear usuario',
    button: 'Desbloquear',
    icon: LucideLockOpen,
    api: 'unlock',
    failure: 'No pudimos desbloquear el usuario.',
  },
  invite: {
    title: 'Reenviar invitación',
    button: 'Reenviar invitación',
    icon: LucideSend,
    api: 'send-link',
    failure: 'No pudimos reenviar la invitación.',
  },
  reset: {
    title: 'Enviar enlace para cambiar la contraseña',
    button: 'Enviar enlace',
    icon: LucideSend,
    api: 'send-link',
    failure: 'No pudimos enviar el enlace.',
  },
};

/**
 * Confirmación de una acción sobre un usuario. Desactivar es la única
 * destructiva (botón rojo); las demás son reversibles y van en negro.
 */
@Component({
  selector: 'app-user-action-dialog',
  imports: [Modal, LucideCircleX, LucideDynamicIcon, LucideX],
  template: `
    @let copy = action();
    @let name = formatPerson(user().person);
    <app-modal [title]="copy.title" size="confirm" [icon]="copy.icon" (closed)="closed.emit()">
      <div class="flex items-center justify-between gap-3 rounded-lg border bg-neutral-50 p-4">
        <div class="flex min-w-0 flex-col gap-1">
          <div class="text-sm font-semibold">{{ name }}</div>
          <div class="truncate text-xs text-neutral-500">{{ user().email }}</div>
        </div>
      </div>

      <p class="text-sm text-pretty">
        @switch (kind()) {
          @case ('deactivate') {
            <span class="font-semibold">{{ name }}</span> no va a poder entrar al sistema. Si tiene
            sesiones abiertas, se cierran ahora. Los pagos y gastos que registró siguen figurando a
            su nombre.
          }
          @case ('reactivate') {
            @if (neverSetPassword()) {
              <span class="font-semibold">{{ name }}</span> va a poder volver a entrar al sistema.
              Todavía no definió su contraseña: para entrar va a necesitar el enlace. Podés
              reenviárselo desde el menú.
            } @else {
              <span class="font-semibold">{{ name }}</span> va a poder volver a entrar con su
              contraseña de siempre.
            }
          }
          @case ('unlock') {
            <span class="font-semibold">{{ name }}</span> está bloqueado hasta las
            {{ lockedUntil() }} por intentos fallidos. Si lo desbloqueás, puede entrar ahora y sus
            intentos vuelven a cero.
          }
          @case ('invite') {
            Le vamos a mandar a <span class="font-semibold">{{ user().email }}</span> un enlace
            nuevo para definir su contraseña. El enlace anterior deja de servir. El enlace vence en
            12 horas.
          }
          @case ('reset') {
            Le vamos a mandar a <span class="font-semibold">{{ user().email }}</span> un enlace para
            cambiar su contraseña. Puede seguir entrando con la actual hasta que lo use, y cualquier
            enlace anterior deja de servir. El enlace vence en 12 horas.
          }
        }
      </p>

      @if (failed()) {
        <div
          role="alert"
          class="flex gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-danger"
        >
          <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span>{{ copy.failure }} Probá de nuevo en unos minutos.</span>
        </div>
      }

      <ng-container modal-footer>
        <button
          type="button"
          class="inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border border-neutral-200 bg-white px-4 text-sm font-semibold whitespace-nowrap enabled:hover:border-neutral-300 enabled:hover:bg-neutral-100 disabled:cursor-not-allowed disabled:opacity-50"
          [disabled]="saving()"
          (click)="closed.emit()"
        >
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          Cancelar
        </button>
        <button
          type="button"
          [class]="
            kind() === 'deactivate'
              ? 'inline-flex h-10 items-center gap-2 rounded-md border border-danger bg-white px-4 text-sm font-semibold whitespace-nowrap text-danger enabled:cursor-pointer enabled:hover:bg-danger-bg enabled:active:bg-danger-border disabled:cursor-not-allowed disabled:opacity-50'
              : 'inline-flex h-10 items-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white enabled:cursor-pointer enabled:hover:bg-neutral-700 disabled:cursor-not-allowed disabled:opacity-50'
          "
          [disabled]="saving()"
          [attr.aria-busy]="saving() ? true : null"
          (click)="confirm()"
        >
          @if (saving()) {
            <span
              class="inline-block size-3.5 animate-spin rounded-full border-2"
              [class]="
                kind() === 'deactivate'
                  ? 'border-danger/35 border-t-danger'
                  : 'border-white/35 border-t-white'
              "
              aria-hidden="true"
            ></span>
          } @else {
            <svg [lucideIcon]="copy.icon" [size]="16" aria-hidden="true"></svg>
          }
          {{ copy.button }}
        </button>
      </ng-container>
    </app-modal>
  `,
})
export class UserActionDialog {
  private readonly api = inject(UsersService);

  readonly user = input.required<User>();
  readonly kind = input.required<UserActionKind>();
  readonly done = output<User>();
  readonly closed = output<void>();

  protected readonly formatPerson = formatPerson;
  protected readonly saving = signal(false);
  protected readonly failed = signal(false);

  protected readonly action = computed(() => ACTIONS[this.kind()]);

  /**
   * La API no dice si un usuario desactivado tiene contraseña. Quien nunca
   * entró al sistema es, en la práctica, quien nunca la definió.
   */
  protected readonly neverSetPassword = computed(() => this.user().lastLoginAt === null);

  protected readonly lockedUntil = computed(() => {
    const until = this.user().lockedUntil;
    return until ? formatTimeOrDay(until) : '';
  });

  protected async confirm(): Promise<void> {
    this.saving.set(true);
    this.failed.set(false);
    try {
      this.done.emit(await this.api.run(this.user().id, this.action().api));
    } catch {
      this.failed.set(true);
    } finally {
      this.saving.set(false);
    }
  }
}
