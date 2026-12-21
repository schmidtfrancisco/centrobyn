import { Component, computed, inject, signal } from '@angular/core';
import {
  LucideCircleCheck,
  LucideCircleX,
  LucidePencil,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
  LucideTrophy,
} from '@lucide/angular';
import { AuthService } from '../../core/auth/auth.service';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { formatMoney } from '../../shared/format/money';
import { DisciplineFormDialog } from './discipline-form-dialog';
import { Discipline, DisciplinesService } from './disciplines.service';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { ScrollArea } from '../../shared/scroll/scroll-area';

/** El modal abierto sobre la pantalla, si hay uno. */
type Dialog = { kind: 'create' } | { kind: 'edit'; discipline: Discipline };

/**
 * Disciplinas (US-17): el catálogo con lo que cada una sugiere para sus grupos.
 * Se ven solo las activas, salvo que se pida ver también las inactivas. El
 * administrador las crea y las edita; desactivar y reactivar es de la US-18.
 * No se borran.
 */
@Component({
  selector: 'app-disciplines',
  imports: [
    ScrollArea,
    MenuPlacement,
    DisciplineFormDialog,
    DisciplineIcon,
    LucideCircleCheck,
    LucideCircleX,
    LucidePencil,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
    LucideTrophy,
  ],
  templateUrl: './disciplines.html',
  host: {
    class: 'flex min-h-[400px] flex-1 flex-col gap-6 short:gap-4',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
})
export class Disciplines {
  private readonly api = inject(DisciplinesService);
  private readonly auth = inject(AuthService);

  protected readonly formatMoney = formatMoney;

  /** Crear y editar: solo el administrador. */
  protected readonly canManage = computed(() => (this.auth.user()?.roles ?? []).includes('ADMIN'));

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly disciplines = signal<Discipline[]>([]);
  protected readonly showInactive = signal(false);
  /** Las que se ven: el servidor manda todas y se filtran acá. */
  protected readonly visible = computed(() =>
    this.showInactive() ? this.disciplines() : this.disciplines().filter((d) => d.isActive),
  );
  protected readonly actionError = signal<string | null>(null);

  protected readonly openMenuId = signal<number | null>(null);
  protected readonly dialog = signal<Dialog | null>(null);

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    try {
      this.disciplines.set(await this.api.list());
      this.status.set('ready');
    } catch {
      if (this.status() !== 'ready') {
        this.status.set('error');
      } else {
        this.actionError.set('No pudimos actualizar las disciplinas. Recargá la página.');
      }
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
  }

  // ---- Menú de cada disciplina -------------------------------------------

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

  /** Después de guardar se vuelve a pedir el listado. */
  protected async onSaved(): Promise<void> {
    this.closeDialog();
    await this.load();
  }
}
