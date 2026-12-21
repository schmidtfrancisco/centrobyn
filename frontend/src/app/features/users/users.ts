import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import {
  LucideCircleCheck,
  LucideCircleX,
  LucideLock,
  LucideLockOpen,
  LucideMail,
  LucidePencil,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
  LucideSend,
  LucideShieldX,
  LucideUserCog,
  LucideUserRound,
} from '@lucide/angular';
import { AuthService } from '../../core/auth/auth.service';
import { formatDateTime, formatTimeOrDay } from '../../shared/format/date';
import { formatPerson } from '../../shared/format/person';
import { UserActionDialog, UserActionKind } from './user-action-dialog';
import { UserFormDialog } from './user-form-dialog';
import { formatRoles } from './user-format';
import { User, UsersService } from './users.service';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { ScrollArea } from '../../shared/scroll/scroll-area';

/** El modal abierto sobre la pantalla, si hay uno. */
type Dialog =
  | { kind: 'create' }
  | { kind: 'edit'; user: User }
  | { kind: 'action'; action: UserActionKind; user: User };

/**
 * Usuarios (US-96): quién entra al sistema y con qué roles, activos y
 * desactivados. Las filas no se abren: las acciones están en el menú «···» y
 * dependen del estado. No se borra a nadie. Solo el administrador.
 */
@Component({
  selector: 'app-users',
  imports: [
    ScrollArea,
    MenuPlacement,
    UserActionDialog,
    UserFormDialog,
    LucideCircleCheck,
    LucideCircleX,
    LucideLock,
    LucideLockOpen,
    LucideMail,
    LucidePencil,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
    LucideSend,
    LucideShieldX,
    LucideUserCog,
    LucideUserRound,
  ],
  templateUrl: './users.html',
  host: {
    class: 'flex min-h-[400px] flex-1 flex-col gap-6 short:gap-4',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
})
export class Users {
  private readonly api = inject(UsersService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly formatPerson = formatPerson;
  protected readonly formatRoles = formatRoles;
  protected readonly formatDateTime = formatDateTime;
  protected readonly formatTimeOrDay = formatTimeOrDay;

  protected readonly currentUserId = computed(() => this.auth.user()?.id ?? -1);

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'forbidden'>('loading');
  protected readonly users = signal<User[]>([]);
  protected readonly actionError = signal<string | null>(null);
  protected readonly openMenuId = signal<number | null>(null);
  protected readonly dialog = signal<Dialog | null>(null);

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    try {
      this.users.set(await this.api.list());
      this.status.set('ready');
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 403) {
        this.status.set('forbidden');
      } else if (this.status() === 'ready') {
        this.actionError.set('No pudimos actualizar los usuarios. Recargá la página.');
      } else {
        this.status.set('error');
      }
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
  }

  protected isSelf(user: User): boolean {
    return user.id === this.currentUserId();
  }

  // ---- Menú de cada usuario ----------------------------------------------

  protected toggleMenu(id: number, event: Event): void {
    event.stopPropagation();
    this.openMenuId.update((open) => (open === id ? null : id));
  }

  protected closeMenu(): void {
    this.openMenuId.set(null);
  }

  /** Un clic fuera de los menús cierra el abierto. */
  protected onDocumentClick(event: MouseEvent): void {
    if (this.openMenuId() === null) {
      return;
    }
    const target = event.target as Element | null;
    if (!target?.closest('[data-row-menu]')) {
      this.closeMenu();
    }
  }

  // ---- Acciones ----------------------------------------------------------

  protected open(dialog: Dialog): void {
    this.closeMenu();
    this.actionError.set(null);
    this.dialog.set(dialog);
  }

  protected closeDialog(): void {
    this.dialog.set(null);
  }

  /**
   * Después de cada cambio se vuelve a pedir el listado. Si el administrador se
   * cambió sus propios roles, la API le cerró la sesión: vuelve a entrar.
   */
  protected async onChanged(saved: User): Promise<void> {
    const dialog = this.dialog();
    this.closeDialog();
    const ownRolesChanged =
      dialog?.kind === 'edit' &&
      this.isSelf(saved) &&
      saved.roles.join() !== dialog.user.roles.join();
    if (ownRolesChanged) {
      await this.auth.loadSession();
      await this.router.navigate(['/login']);
      return;
    }
    await this.load();
  }
}
