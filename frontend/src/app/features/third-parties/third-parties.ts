import { Component, OnDestroy, computed, inject, signal } from '@angular/core';
import {
  LucideArrowUp,
  LucideBuilding2,
  LucideChevronDown,
  LucideChevronLeft,
  LucideChevronRight,
  LucideCircleCheck,
  LucideCircleX,
  LucidePencil,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
  LucideSearch,
  LucideSearchX,
  LucideUserRound,
} from '@lucide/angular';
import { AuthService } from '../../core/auth/auth.service';
import { formatPerson } from '../../shared/format/person';
import { formatTaxId } from '../../shared/format/tax-id';
import { ThirdPartyDeactivateDialog } from './third-party-deactivate-dialog';
import { ThirdPartyFormDialog } from './third-party-form-dialog';
import { ThirdPartyViewDialog } from './third-party-view-dialog';
import {
  PAGE_SIZES,
  PageSize,
  ThirdParty,
  ThirdPartiesService,
  ThirdPartyListItem,
} from './third-parties.service';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { ScrollArea } from '../../shared/scroll/scroll-area';

/** Espera después de la última tecla antes de buscar. */
export const SEARCH_DELAY_MS = 250;

/** El modal abierto sobre la pantalla, si hay uno. */
type Dialog =
  | { kind: 'create' }
  | { kind: 'view'; id: number }
  | { kind: 'edit'; id: number; thirdParty: ThirdParty | null }
  | { kind: 'deactivate'; thirdParty: ThirdPartyListItem };

/** Un botón de página o un salto (`…`) entre páginas lejanas. */
type PageLink = number | 'gap';

/**
 * Terceros (US-64): proveedores y quienes le pagan al club sin ser socios,
 * activos e inactivos, de a páginas y con buscador por razón social o CUIT.
 * Se crean, editan y desactivan/reactivan; no se borran. El contador solo los ve.
 */
@Component({
  selector: 'app-third-parties',
  imports: [
    ScrollArea,
    MenuPlacement,
    ThirdPartyDeactivateDialog,
    ThirdPartyFormDialog,
    ThirdPartyViewDialog,
    LucideArrowUp,
    LucideBuilding2,
    LucideChevronDown,
    LucideChevronLeft,
    LucideChevronRight,
    LucideCircleCheck,
    LucideCircleX,
    LucidePencil,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
    LucideSearch,
    LucideSearchX,
    LucideUserRound,
  ],
  templateUrl: './third-parties.html',
  host: {
    class: 'flex min-h-[400px] flex-1 flex-col gap-6 short:gap-4',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
})
export class ThirdParties implements OnDestroy {
  private readonly api = inject(ThirdPartiesService);
  private readonly auth = inject(AuthService);

  protected readonly pageSizes = PAGE_SIZES;
  protected readonly formatTaxId = formatTaxId;
  protected readonly formatPerson = formatPerson;

  /** Crear, editar, desactivar y reactivar: administración y secretaría. */
  protected readonly canManage = computed(() =>
    (this.auth.user()?.roles ?? []).some((role) => role === 'ADMIN' || role === 'STAFF'),
  );

  // ---- Listado -----------------------------------------------------------

  protected readonly query = signal('');
  /** La búsqueda que se pidió: cambia después de la espera, no con cada tecla. */
  private readonly search = signal('');
  protected readonly page = signal(0);
  protected readonly size = signal<PageSize>(PAGE_SIZES[0]);

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly items = signal<ThirdPartyListItem[]>([]);
  protected readonly total = signal(0);
  protected readonly actionError = signal<string | null>(null);

  protected readonly pageCount = computed(() => Math.max(1, Math.ceil(this.total() / this.size())));

  /** «Mostrando 26–50 de 132». */
  protected readonly range = computed(() => {
    const from = this.total() === 0 ? 0 : this.page() * this.size() + 1;
    const to = Math.min(this.total(), (this.page() + 1) * this.size());
    return { from, to };
  });

  /** La primera, la última y las vecinas de la actual; el resto se resume en `…`. */
  protected readonly pageLinks = computed<PageLink[]>(() => {
    const count = this.pageCount();
    const current = this.page();
    const links: PageLink[] = [];
    for (let i = 0; i < count; i++) {
      if (i === 0 || i === count - 1 || Math.abs(i - current) <= 1) {
        links.push(i);
      } else if (links[links.length - 1] !== 'gap') {
        links.push('gap');
      }
    }
    return links;
  });

  protected readonly openMenuId = signal<number | null>(null);
  protected readonly dialog = signal<Dialog | null>(null);
  /** Tercero que se está reactivando desde el menú. */
  protected readonly reactivatingId = signal<number | null>(null);

  private timer: ReturnType<typeof setTimeout> | null = null;
  /** Solo vale la respuesta del último pedido. */
  private lastRequest = 0;

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    const id = ++this.lastRequest;
    try {
      const result = await this.api.list(this.search(), this.page(), this.size());
      if (id !== this.lastRequest) {
        return;
      }
      // Si la página quedó vacía (por ejemplo, después de un cambio), se va a la última que tiene terceros.
      if (result.items.length === 0 && result.total > 0 && this.page() > 0) {
        this.page.set(Math.ceil(result.total / this.size()) - 1);
        await this.load();
        return;
      }
      this.items.set(result.items);
      this.total.set(result.total);
      this.status.set('ready');
    } catch {
      if (id !== this.lastRequest) {
        return;
      }
      if (this.status() !== 'ready') {
        this.status.set('error');
      } else {
        this.actionError.set('No pudimos actualizar los terceros. Recargá la página.');
      }
    }
  }

  protected retry(): void {
    this.status.set('loading');
    void this.load();
  }

  /** Cada búsqueda vuelve a la primera página. */
  protected onQuery(value: string): void {
    this.query.set(value);
    if (this.timer) {
      clearTimeout(this.timer);
    }
    this.timer = setTimeout(() => {
      this.timer = null;
      if (value.trim() === this.search().trim()) {
        return;
      }
      this.search.set(value);
      this.page.set(0);
      void this.load();
    }, SEARCH_DELAY_MS);
  }

  protected goTo(page: number): void {
    if (page < 0 || page >= this.pageCount() || page === this.page()) {
      return;
    }
    this.page.set(page);
    this.closeMenu();
    void this.load();
  }

  /** Otro tamaño de página vuelve a la primera. */
  protected onSize(value: string): void {
    this.size.set(Number(value) as PageSize);
    this.page.set(0);
    void this.load();
  }

  // ---- Menú de cada tercero ----------------------------------------------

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

  /** La fila abre «Ver tercero»; con Enter o espacio también. */
  protected onRowKey(event: KeyboardEvent, item: ThirdPartyListItem): void {
    if (event.target !== event.currentTarget) {
      return;
    }
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      this.open({ kind: 'view', id: item.id });
    }
  }

  protected closeDialog(): void {
    this.dialog.set(null);
  }

  /** Reactivar es reversible y no tiene consecuencias: no pide confirmación. */
  protected async reactivate(item: ThirdPartyListItem): Promise<void> {
    this.closeMenu();
    this.actionError.set(null);
    this.reactivatingId.set(item.id);
    try {
      await this.api.reactivate(item.id);
      await this.load();
    } catch {
      this.actionError.set(`No pudimos reactivar ${item.legalName}. Probá de nuevo en unos minutos.`);
    } finally {
      this.reactivatingId.set(null);
    }
  }

  /** Después de guardar o desactivar se vuelve a pedir la página. */
  protected async onChanged(): Promise<void> {
    this.closeDialog();
    await this.load();
  }

  ngOnDestroy(): void {
    if (this.timer) {
      clearTimeout(this.timer);
    }
  }
}
