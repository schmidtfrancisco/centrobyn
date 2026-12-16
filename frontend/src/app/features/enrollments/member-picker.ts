import { Component, OnDestroy, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideCheck,
  LucideClipboardList,
  LucideEye,
  LucideLoaderCircle,
  LucideSearch,
  LucideSearchX,
  LucideUserX,
} from '@lucide/angular';
import { formatDocument, formatMemberNumber, formatPerson } from '../../shared/format/person';
import { DisciplineGroupsService } from '../discipline-groups/discipline-groups.service';
import { MEMBER_PAGE_SIZES, MemberListItem, MembersService } from '../members/members.service';

/** Espera después de la última tecla antes de buscar. */
export const MEMBER_SEARCH_DELAY_MS = 250;

/** Por qué no se puede elegir; `null` si se puede. */
type Blocked = 'inactive' | 'enrolled' | null;

/**
 * Selector de un socio al inscribirlo desde la ficha del grupo (US-29) o al
 * emitirle cargos (US-48). Busca por nombre, documento o número. Los dados de
 * baja y, con `groupId`, los que ya están en ese grupo aparecen señalados y no
 * se pueden elegir.
 */
@Component({
  selector: 'app-member-picker',
  imports: [
    RouterLink,
    LucideCheck,
    LucideClipboardList,
    LucideEye,
    LucideLoaderCircle,
    LucideSearch,
    LucideSearchX,
    LucideUserX,
  ],
  host: { class: 'flex flex-col gap-1.5' },
  template: `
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
        placeholder="Buscar por nombre, documento o número de socio…"
        class="h-10 w-full rounded-md border border-neutral-200 bg-white pr-3 pl-9 text-sm outline-none hover:border-neutral-300 focus:border-neutral-900"
        [id]="inputId()"
        [value]="query()"
        (input)="onQuery(searchInput.value)"
        (keydown.enter)="$event.preventDefault()"
      />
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
            class="flex items-center justify-center gap-2 rounded-lg border bg-white px-4 py-6 text-sm text-neutral-500"
          >
            <svg lucideSearchX [size]="16" aria-hidden="true"></svg>
            No se encontraron socios
          </div>
        } @else {
          <ul
            aria-label="Socios encontrados"
            class="flex max-h-60 flex-col overflow-y-auto rounded-lg border bg-white"
          >
            @for (item of results(); track item.member.id) {
              @let name = formatPerson(item.member);
              <li class="border-b last:border-b-0">
                @if (item.blocked) {
                  <div
                    aria-disabled="true"
                    class="flex items-center justify-between gap-4 bg-neutral-50 px-4 py-3"
                  >
                    <div class="flex min-w-0 flex-col gap-0.5 text-neutral-400">
                      <div class="flex flex-wrap items-center gap-2">
                        <span class="text-sm font-semibold wrap-anywhere">{{ name }}</span>
                        <span
                          class="inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold whitespace-nowrap text-neutral-600"
                        >
                          @if (item.blocked === 'inactive') {
                            <svg lucideUserX [size]="14" aria-hidden="true"></svg>
                            Ya está dado de baja
                          } @else {
                            <svg lucideClipboardList [size]="14" aria-hidden="true"></svg>
                            Ya inscripto
                          }
                        </span>
                      </div>
                      <div class="text-xs">{{ detail(item.member) }}</div>
                    </div>
                    <a
                      [routerLink]="['/socios', item.member.id]"
                      [attr.aria-label]="'Ver ficha de ' + name"
                      class="inline-flex flex-none items-center gap-1.5 text-13 font-semibold whitespace-nowrap hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
                    >
                      <svg lucideEye [size]="16" aria-hidden="true"></svg>
                      Ver ficha
                    </a>
                  </div>
                } @else {
                  <button
                    type="button"
                    class="flex w-full cursor-pointer items-center justify-between gap-4 px-4 py-3 text-left hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
                    [attr.aria-label]="'Seleccionar a ' + name"
                    (click)="selected.emit(item.member)"
                  >
                    <span class="flex min-w-0 flex-col gap-0.5">
                      <span class="text-sm font-semibold wrap-anywhere">{{ name }}</span>
                      <span class="text-xs text-neutral-500">{{ detail(item.member) }}</span>
                    </span>
                    <span
                      class="inline-flex flex-none items-center gap-1.5 text-13 font-semibold whitespace-nowrap"
                    >
                      <svg lucideCheck [size]="16" aria-hidden="true"></svg>
                      Seleccionar
                    </span>
                  </button>
                }
              </li>
            }
          </ul>
          @if (more()) {
            <p class="text-xs text-neutral-500">
              Hay más resultados. Escribí algo más para acotar la búsqueda.
            </p>
          }
        }
      }
    }
  `,
})
export class MemberPicker implements OnDestroy {
  private readonly membersApi = inject(MembersService);
  private readonly groupsApi = inject(DisciplineGroupsService);

  readonly inputId = input.required<string>();
  /** El grupo en el que se lo va a inscribir; sin él, solo se descartan los dados de baja. */
  readonly groupId = input<number | null>(null);
  readonly selected = output<MemberListItem>();

  protected readonly formatPerson = formatPerson;
  protected readonly query = signal('');
  protected readonly status = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  protected readonly results = signal<{ member: MemberListItem; blocked: Blocked }[]>([]);
  /** Si hay más coincidencias que las que se muestran. */
  protected readonly more = signal(false);

  private timer: ReturnType<typeof setTimeout> | undefined;
  /** Solo vale la respuesta de la última búsqueda. */
  private lastSearch = 0;

  protected detail(member: MemberListItem): string {
    const number = formatMemberNumber(member.memberNumber);
    return member.documentNumber
      ? `${formatDocument(member.documentType, member.documentNumber)} · ${number}`
      : number;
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
    this.timer = setTimeout(() => void this.search(text, search), MEMBER_SEARCH_DELAY_MS);
  }

  private async search(text: string, search: number): Promise<void> {
    const groupId = this.groupId();
    try {
      const [page, enrollments] = await Promise.all([
        this.membersApi.list({
          search: text,
          status: 'ALL',
          categoryId: null,
          sort: 'name',
          direction: 'asc',
          page: 0,
          size: MEMBER_PAGE_SIZES[0],
        }),
        groupId === null ? [] : this.groupsApi.listEnrollments(groupId, false),
      ]);
      if (search !== this.lastSearch) {
        return;
      }
      const enrolled = new Set(enrollments.map((enrollment) => enrollment.member.id));
      this.results.set(
        page.items.map((member) => ({
          member,
          blocked:
            member.status !== 'ACTIVE' ? 'inactive' : enrolled.has(member.id) ? 'enrolled' : null,
        })),
      );
      this.more.set(page.total > page.items.length);
      this.status.set('ready');
    } catch {
      if (search === this.lastSearch) {
        this.status.set('error');
      }
    }
  }

  ngOnDestroy(): void {
    clearTimeout(this.timer);
  }
}
