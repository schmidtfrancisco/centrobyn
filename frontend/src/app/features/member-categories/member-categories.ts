import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  LucideCircleCheck,
  LucideCircleX,
  LucidePencil,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
  LucideTags,
} from '@lucide/angular';
import { AuthService } from '../../core/auth/auth.service';
import { formatMoney } from '../../shared/format/money';
import { formatAgeRange } from './age-range';
import { MemberCategoriesService, MemberCategory } from './member-categories.service';
import { MemberCategoryFormDialog } from './member-category-form-dialog';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { ScrollArea } from '../../shared/scroll/scroll-area';

/** El modal abierto sobre la pantalla, si hay uno. */
type Dialog = { kind: 'create' } | { kind: 'edit'; category: MemberCategory };

/**
 * Categorías de socio (US-12): todas las categorías, activas e inactivas, con
 * su rango de edad, su precio vigente y cuántos socios activos tiene cada una.
 * El administrador las crea y las edita. Desactivar y reactivar (US-13) y
 * cargar precios (módulo de cuotas) se acceden desde acá, pero son de otras
 * historias. No se borran.
 */
@Component({
  selector: 'app-member-categories',
  imports: [
    ScrollArea,
    MenuPlacement,
    MemberCategoryFormDialog,
    RouterLink,
    LucideCircleCheck,
    LucideCircleX,
    LucidePencil,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
    LucideTags,
  ],
  templateUrl: './member-categories.html',
  host: {
    class: 'flex min-h-[400px] flex-1 flex-col gap-6 short:gap-4',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
})
export class MemberCategories {
  private readonly api = inject(MemberCategoriesService);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);

  protected readonly formatMoney = formatMoney;
  protected readonly formatAgeRange = formatAgeRange;

  /** Crear y editar: solo el administrador. */
  protected readonly canManage = computed(() => (this.auth.user()?.roles ?? []).includes('ADMIN'));

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly categories = signal<MemberCategory[]>([]);
  protected readonly actionError = signal<string | null>(null);

  protected readonly openMenuId = signal<number | null>(null);
  protected readonly dialog = signal<Dialog | null>(null);

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    try {
      this.categories.set(await this.api.list());
      if (this.status() !== 'ready' && this.canManage()) {
        const id = Number(this.route.snapshot.queryParamMap.get('editar'));
        const category = this.categories().find((item) => item.id === id);
        if (category) this.open({ kind: 'edit', category });
      }
      this.status.set('ready');
    } catch {
      if (this.status() !== 'ready') {
        this.status.set('error');
      } else {
        this.actionError.set('No pudimos actualizar las categorías. Recargá la página.');
      }
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
  }

  // ---- Menú de cada categoría -------------------------------------------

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
