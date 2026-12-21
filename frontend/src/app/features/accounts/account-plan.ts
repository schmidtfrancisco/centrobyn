import { Component, computed, inject, signal } from '@angular/core';
import {
  LucideChevronDown,
  LucideChevronRight,
  LucideCircleCheck,
  LucideCircleX,
  LucideFileText,
  LucideFolder,
  LucideFolderOpen,
  LucideListPlus,
  LucideListTree,
  LucidePencil,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
  LucideTrash2,
} from '@lucide/angular';
import { AccountDeactivateDialog } from './account-deactivate-dialog';
import { AccountDeleteDialog } from './account-delete-dialog';
import { AccountFormDialog } from './account-form-dialog';
import { AccountNode, buildTree, flatten } from './account-tree';
import { ACCOUNT_TYPE_LABELS, Account, AccountsService } from './accounts.service';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { ScrollArea } from '../../shared/scroll/scroll-area';

/** El modal abierto sobre la pantalla, si hay uno. */
type Dialog =
  | { kind: 'create'; parentId: number | null }
  | { kind: 'edit'; account: Account }
  | { kind: 'deactivate'; account: Account }
  | { kind: 'delete'; account: Account; childCount: number };

/**
 * Plan de cuentas (US-63): el árbol de cuentas con sus datos y las acciones
 * para crear, editar, agregar subcuentas, desactivar/reactivar y eliminar.
 */
@Component({
  selector: 'app-account-plan',
  imports: [
    ScrollArea,
    MenuPlacement,
    AccountDeactivateDialog,
    AccountDeleteDialog,
    AccountFormDialog,
    LucideChevronDown,
    LucideChevronRight,
    LucideCircleCheck,
    LucideCircleX,
    LucideFileText,
    LucideFolder,
    LucideFolderOpen,
    LucideListPlus,
    LucideListTree,
    LucidePencil,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
    LucideTrash2,
  ],
  templateUrl: './account-plan.html',
  host: {
    class: 'flex min-h-[400px] flex-1 flex-col gap-6 short:gap-4',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
})
export class AccountPlan {
  private readonly api = inject(AccountsService);

  protected readonly typeLabels = ACCOUNT_TYPE_LABELS;

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly accounts = signal<Account[]>([]);
  /** Error de una acción hecha sin modal (reactivar). */
  protected readonly actionError = signal<string | null>(null);

  /** Cuentas con sus hijas a la vista. Al cargar por primera vez se abre el primer nivel. */
  private readonly expanded = signal<ReadonlySet<number>>(new Set());
  private firstLoad = true;

  protected readonly openMenuId = signal<number | null>(null);
  protected readonly dialog = signal<Dialog | null>(null);

  private readonly tree = computed(() => buildTree(this.accounts()));

  protected readonly rows = computed(() => {
    const expanded = this.expanded();
    return flatten(this.tree(), (node) => expanded.has(node.account.id));
  });

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    try {
      const accounts = await this.api.list();
      this.accounts.set(accounts);
      if (this.firstLoad) {
        this.firstLoad = false;
        this.expanded.set(new Set(this.tree().map((node) => node.account.id)));
      }
      this.status.set('ready');
    } catch {
      if (this.status() !== 'ready') {
        this.status.set('error');
      } else {
        this.actionError.set('No pudimos actualizar el plan de cuentas. Recargá la página.');
      }
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
  }

  // ---- Árbol -------------------------------------------------------------

  protected isExpanded(node: AccountNode): boolean {
    return this.expanded().has(node.account.id);
  }

  protected toggle(node: AccountNode): void {
    this.expanded.update((set) => {
      const next = new Set(set);
      if (!next.delete(node.account.id)) {
        next.add(node.account.id);
      }
      return next;
    });
  }

  private expand(id: number | null): void {
    // Abre la cuenta y todas sus madres, para que lo nuevo quede a la vista.
    const byId = new Map(this.accounts().map((a) => [a.id, a]));
    const next = new Set(this.expanded());
    for (let current = id; current !== null; current = byId.get(current)?.parentId ?? null) {
      next.add(current);
    }
    this.expanded.set(next);
  }

  // ---- Menú de cada cuenta ----------------------------------------------

  protected toggleMenu(id: number): void {
    this.openMenuId.update((open) => (open === id ? null : id));
  }

  protected closeMenu(): void {
    this.openMenuId.set(null);
  }

  /**
   * Un clic fuera de los menús cierra el abierto. Los clics dentro de una celda
   * de acciones los maneja el propio botón o la opción: este mismo clic llega acá
   * antes de que Angular dibuje el menú recién abierto, así que no se puede
   * buscar el menú en el DOM.
   */
  protected onDocumentClick(event: MouseEvent): void {
    if (this.openMenuId() === null) {
      return;
    }
    const target = event.target as Element | null;
    if (!target?.closest('[data-account-menu]')) {
      this.closeMenu();
    }
  }

  // ---- Acciones ----------------------------------------------------------

  protected openCreate(parentId: number | null = null): void {
    this.closeMenu();
    this.actionError.set(null);
    this.dialog.set({ kind: 'create', parentId });
  }

  protected openEdit(account: Account): void {
    this.closeMenu();
    this.actionError.set(null);
    this.dialog.set({ kind: 'edit', account });
  }

  protected openDeactivate(account: Account): void {
    this.closeMenu();
    this.actionError.set(null);
    this.dialog.set({ kind: 'deactivate', account });
  }

  protected openDelete(node: AccountNode): void {
    this.closeMenu();
    this.actionError.set(null);
    this.dialog.set({ kind: 'delete', account: node.account, childCount: node.children.length });
  }

  protected async reactivate(account: Account): Promise<void> {
    this.closeMenu();
    this.actionError.set(null);
    try {
      await this.api.reactivate(account.id);
      await this.load();
    } catch {
      this.actionError.set(`No pudimos reactivar la cuenta ${account.numberCode} ${account.name}.`);
    }
  }

  protected closeDialog(): void {
    this.dialog.set(null);
  }

  protected async onSaved(account: Account): Promise<void> {
    this.closeDialog();
    await this.load();
    this.expand(account.parentId);
  }

  protected async onChanged(): Promise<void> {
    this.closeDialog();
    await this.load();
  }
}
