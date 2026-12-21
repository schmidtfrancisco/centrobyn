import { Component, computed, inject, signal } from '@angular/core';
import {
  LucideCircleCheck,
  LucideCircleX,
  LucideDynamicIcon,
  LucideLandmark,
  LucidePencil,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
} from '@lucide/angular';
import { AuthService } from '../../core/auth/auth.service';
import { formatMoney } from '../../shared/format/money';
import { FinancialAccountDeactivateDialog } from './financial-account-deactivate-dialog';
import { FinancialAccountFormDialog } from './financial-account-form-dialog';
import { FinancialAccountReactivateDialog } from './financial-account-reactivate-dialog';
import {
  FINANCIAL_ACCOUNT_TYPES,
  FinancialAccount,
  FinancialAccountsService,
} from './financial-accounts.service';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { ScrollArea } from '../../shared/scroll/scroll-area';

/** El modal abierto sobre la pantalla, si hay uno. */
type Dialog =
  | { kind: 'create' }
  | { kind: 'edit'; account: FinancialAccount }
  | { kind: 'deactivate'; account: FinancialAccount }
  | { kind: 'reactivate'; account: FinancialAccount };

/**
 * Cuentas financieras (US-67): todas las cuentas, activas e inactivas, con su
 * saldo, y las acciones para crearlas, editarlas y desactivarlas/reactivarlas.
 * No se borran. La secretaría solo las ve.
 */
@Component({
  selector: 'app-financial-accounts',
  imports: [
    ScrollArea,
    MenuPlacement,
    FinancialAccountDeactivateDialog,
    FinancialAccountFormDialog,
    FinancialAccountReactivateDialog,
    LucideCircleCheck,
    LucideCircleX,
    LucideDynamicIcon,
    LucideLandmark,
    LucidePencil,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
  ],
  templateUrl: './financial-accounts.html',
  host: {
    class: 'flex min-h-[400px] flex-1 flex-col gap-6 short:gap-4',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
})
export class FinancialAccounts {
  private readonly api = inject(FinancialAccountsService);
  private readonly auth = inject(AuthService);

  protected readonly types = FINANCIAL_ACCOUNT_TYPES;
  protected readonly formatMoney = formatMoney;

  /** Crear, editar, desactivar y reactivar: administración y contaduría. */
  protected readonly canManage = computed(() =>
    (this.auth.user()?.roles ?? []).some((role) => role === 'ADMIN' || role === 'ACCOUNTANT'),
  );

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly accounts = signal<FinancialAccount[]>([]);
  protected readonly actionError = signal<string | null>(null);

  protected readonly openMenuId = signal<number | null>(null);
  protected readonly dialog = signal<Dialog | null>(null);

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    try {
      this.accounts.set(await this.api.list());
      this.status.set('ready');
    } catch {
      if (this.status() !== 'ready') {
        this.status.set('error');
      } else {
        this.actionError.set('No pudimos actualizar las cuentas financieras. Recargá la página.');
      }
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
  }

  // ---- Menú de cada cuenta ----------------------------------------------

  protected toggleMenu(id: number): void {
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

  /** Después de guardar, desactivar o reactivar se vuelve a pedir el listado. */
  protected async onChanged(): Promise<void> {
    this.closeDialog();
    await this.load();
  }
}
