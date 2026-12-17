import { Component, OnDestroy, inject, input, output, signal } from '@angular/core';
import {
  LucideEye,
  LucideLoaderCircle,
  LucidePower,
  LucideSearch,
  LucideSearchX,
  LucideUserRound,
} from '@lucide/angular';
import { formatDocument, formatMemberNumber, formatPerson } from '../../shared/format/person';
import { MemberChargesService } from '../members/member-charges.service';
import { MEMBER_PAGE_SIZES, MemberListItem, MembersService } from '../members/members.service';

/** Espera después de la última tecla antes de buscar. */
export const PAYMENT_SEARCH_DELAY_MS = 250;

/** Cuántos socios se muestran: de cada uno se consulta cuánto debe. */
const MAX_RESULTS = 10;

/** «2 cargos pendientes», «Sin cargos pendientes». */
export function pendingLabel(count: number): string {
  if (count === 0) {
    return 'Sin cargos pendientes';
  }
  return count === 1 ? '1 cargo pendiente' : `${count} cargos pendientes`;
}

/**
 * Buscador del socio al que se le cobra (US-51): por nombre, documento o número.
 * Incluye a los dados de baja, que pueden tener deuda, y dice cuántos cargos
 * pendientes tiene cada uno.
 */
@Component({
  selector: 'app-payment-member-search',
  imports: [
    LucideEye,
    LucideLoaderCircle,
    LucidePower,
    LucideSearch,
    LucideSearchX,
    LucideUserRound,
  ],
  host: { class: 'flex flex-col gap-4' },
  template: `
    <div class="flex flex-col gap-1.5">
      <div class="relative">
        <svg
          lucideSearch
          [size]="16"
          aria-hidden="true"
          class="pointer-events-none absolute top-3 left-3 text-neutral-500"
        ></svg>
        <input
          #searchInput
          type="text"
          autocomplete="off"
          aria-label="Buscar socio"
          aria-describedby="payment-search-help"
          placeholder="Buscar por nombre, documento o N° de socio…"
          class="h-10 w-full rounded-md border border-neutral-200 bg-white pr-3 pl-9 text-sm outline-none hover:border-neutral-300 focus:border-neutral-900"
          [value]="query()"
          [disabled]="disabled()"
          (input)="onQuery(searchInput.value)"
        />
      </div>
      <div id="payment-search-help" class="help-text">Incluye socios inactivos.</div>
    </div>

    @switch (status()) {
      @case ('loading') {
        <div role="status" class="flex items-center gap-2 py-2 text-sm text-neutral-500">
          <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
          Buscando…
        </div>
      }
      @case ('error') {
        <p role="alert" class="text-sm text-danger">
          No pudimos buscar socios. Probá de nuevo en unos minutos.
        </p>
      }
      @case ('ready') {
        @if (results().length === 0) {
          <div
            class="flex flex-col items-center gap-2 rounded-lg border bg-white px-4 py-8 text-center"
          >
            <span
              class="flex size-9 items-center justify-center rounded-full bg-neutral-100 text-neutral-600"
            >
              <svg lucideSearchX [size]="16" aria-hidden="true"></svg>
            </span>
            <div class="text-base font-semibold">No encontramos socios</div>
            <div class="text-sm text-neutral-500">
              Probá con otro apellido, el documento completo o el número de socio.
            </div>
          </div>
        } @else {
          <ul aria-label="Socios encontrados" class="flex flex-col gap-4">
            @for (member of results(); track member.id) {
              <li class="flex items-center gap-3 rounded-lg border bg-white px-4 py-3">
                <span
                  class="flex size-7 flex-none items-center justify-center rounded-full bg-neutral-100 text-neutral-600"
                >
                  <svg lucideUserRound [size]="16" aria-hidden="true"></svg>
                </span>
                <div class="flex min-w-0 flex-1 flex-col gap-0.5">
                  <div class="flex flex-wrap items-center gap-2">
                    <span class="text-sm font-semibold wrap-anywhere">{{
                      formatPerson(member)
                    }}</span>
                    @if (member.status === 'INACTIVE') {
                      <span
                        class="inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold whitespace-nowrap text-neutral-600"
                      >
                        <svg lucidePower [size]="14" aria-hidden="true"></svg>
                        Inactivo
                      </span>
                    }
                  </div>
                  <div class="text-xs text-neutral-500">{{ detail(member) }}</div>
                </div>
                <button
                  type="button"
                  class="inline-flex h-10 flex-none cursor-pointer items-center justify-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold whitespace-nowrap hover:border-neutral-900 hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
                  [attr.aria-label]="'Ver cargos pendientes de ' + formatPerson(member)"
                  (click)="choose(member)"
                >
                  <svg lucideEye [size]="16" aria-hidden="true"></svg>
                  Ver cargos pendientes
                </button>
              </li>
            }
          </ul>
          @if (more()) {
            <p class="help-text">Hay más resultados. Escribí algo más para acotar la búsqueda.</p>
          }
        }
      }
    }
  `,
})
export class PaymentMemberSearch implements OnDestroy {
  private readonly membersApi = inject(MembersService);
  private readonly chargesApi = inject(MemberChargesService);

  readonly disabled = input(false);
  readonly selected = output<MemberListItem>();

  protected readonly formatPerson = formatPerson;
  protected readonly query = signal('');
  readonly status = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  protected readonly results = signal<MemberListItem[]>([]);
  protected readonly more = signal(false);
  /** Cuántos cargos debe cada uno. Llega después que los resultados. */
  private readonly pendingCounts = signal<Record<number, number | undefined>>({});

  private timer: ReturnType<typeof setTimeout> | undefined;
  /** Solo vale la respuesta de la última búsqueda. */
  private lastSearch = 0;

  protected detail(member: MemberListItem): string {
    const count = this.pendingCounts()[member.id];
    return [
      formatMemberNumber(member.memberNumber),
      member.documentNumber ? formatDocument(member.documentType, member.documentNumber) : null,
      count === undefined ? null : pendingLabel(count),
    ]
      .filter((part) => part !== null)
      .join(' · ');
  }

  protected onQuery(value: string): void {
    this.query.set(value);
    clearTimeout(this.timer);
    const search = ++this.lastSearch;
    const text = value.trim();
    if (!text) {
      this.status.set('idle');
      return;
    }
    this.status.set('loading');
    this.timer = setTimeout(() => void this.search(text, search), PAYMENT_SEARCH_DELAY_MS);
  }

  protected choose(member: MemberListItem): void {
    this.onQuery('');
    this.selected.emit(member);
  }

  private async search(text: string, search: number): Promise<void> {
    try {
      const page = await this.membersApi.list({
        search: text,
        status: 'ALL',
        categoryId: null,
        sort: 'name',
        direction: 'asc',
        page: 0,
        size: MEMBER_PAGE_SIZES[0],
      });
      if (search !== this.lastSearch) {
        return;
      }
      const results = page.items.slice(0, MAX_RESULTS);
      this.pendingCounts.set({});
      this.results.set(results);
      this.more.set(page.total > results.length);
      this.status.set('ready');
      for (const member of results) {
        void this.loadCount(member.id, search);
      }
    } catch {
      if (search === this.lastSearch) {
        this.status.set('error');
      }
    }
  }

  /** Si falla, el socio se ve sin la cantidad. */
  private async loadCount(memberId: number, search: number): Promise<void> {
    try {
      const { items } = await this.chargesApi.pending(memberId);
      if (search === this.lastSearch) {
        this.pendingCounts.update((counts) => ({ ...counts, [memberId]: items.length }));
      }
    } catch {
      // Es solo orientativa.
    }
  }

  ngOnDestroy(): void {
    clearTimeout(this.timer);
    this.lastSearch++;
  }
}
