import { Component, OnInit, inject, input, signal } from '@angular/core';
import {
  LucideLink,
  LucideLoaderCircle,
  LucideMail,
  LucidePencil,
  LucidePhone,
  LucideRotateCcw,
  LucideStar,
  LucideUnlink,
  LucideUsersRound,
} from '@lucide/angular';
import { formatPerson } from '../../shared/format/person';
import { GuardianAction, GuardianActionDialog } from './guardian-action-dialog';
import { GuardianFormDialog } from './guardian-form-dialog';
import { Guardian, GuardiansService } from './guardians.service';
import { MemberProfile } from './members.service';

type Dialog =
  | { kind: 'link' }
  | { kind: 'edit'; guardian: Guardian }
  | { kind: 'action'; action: GuardianAction; guardian: Guardian };

/**
 * Solapa Responsables de la ficha de un socio menor (US-9): los responsables
 * con su contacto y cuál es el primario. Vincular va en el encabezado;
 * editar, pasar a primario y desvincular, en el menú de cada uno.
 */
@Component({
  selector: 'app-member-guardians',
  imports: [
    GuardianActionDialog,
    GuardianFormDialog,
    LucideLink,
    LucideLoaderCircle,
    LucideMail,
    LucidePencil,
    LucidePhone,
    LucideRotateCcw,
    LucideStar,
    LucideUnlink,
    LucideUsersRound,
  ],
  host: {
    class: 'flex flex-none flex-col gap-3',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
  template: `
    <div class="flex items-center justify-between gap-4">
      <h2 class="subsection-title flex items-center gap-2">
        <svg lucideUsersRound [size]="16" aria-hidden="true"></svg>
        Responsables
      </h2>
      <button
        type="button"
        class="inline-flex h-10 flex-none cursor-pointer items-center justify-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white hover:bg-neutral-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
        (click)="open({ kind: 'link' })"
      >
        <svg lucideLink [size]="16" aria-hidden="true"></svg>
        Vincular responsable
      </button>
    </div>

    @switch (status()) {
      @case ('loading') {
        <div
          role="status"
          class="flex items-center justify-center gap-2 py-16 text-sm text-neutral-500"
        >
          <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
          Cargando los responsables…
        </div>
      }
      @case ('error') {
        <div role="alert" class="flex flex-col items-center gap-3 py-16 text-center">
          <p class="text-sm text-neutral-500">No pudimos cargar los responsables del socio.</p>
          <button
            type="button"
            class="inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold hover:border-neutral-900 hover:bg-neutral-100"
            (click)="load()"
          >
            <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
            Reintentar
          </button>
        </div>
      }
      @case ('ready') {
        @if (guardians().length === 0) {
          <div
            class="flex flex-col items-center justify-center gap-2 rounded-lg border bg-white px-6 py-16 text-center"
          >
            <span
              class="flex size-9 items-center justify-center rounded-full bg-neutral-100 text-neutral-600"
            >
              <svg lucideUsersRound [size]="16" aria-hidden="true"></svg>
            </span>
            <div class="text-base font-semibold">Sin responsables</div>
            <p class="text-sm text-neutral-500">
              Un socio menor de edad tiene que tener al menos uno. Vinculalo desde acá.
            </p>
          </div>
        } @else {
          <ul aria-label="Responsables del socio" class="flex flex-col gap-3">
            @for (guardian of guardians(); track guardian.id) {
              @let name = formatPerson(guardian.person);
              <li
                class="flex items-start justify-between gap-4 rounded-lg border bg-white p-6"
                [attr.aria-label]="name"
              >
                <div class="flex min-w-0 flex-col gap-3">
                  <div class="flex flex-wrap items-center gap-3">
                    <div class="text-base font-semibold wrap-anywhere">{{ name }}</div>
                    @if (guardian.relationship) {
                      <span class="text-sm text-neutral-500">{{ guardian.relationship }}</span>
                    }
                    @if (guardian.isPrimary) {
                      <span
                        class="inline-flex items-center gap-1 rounded-md border border-info-border bg-info-bg px-2 py-0.5 text-xs font-semibold text-info"
                      >
                        <svg lucideStar [size]="14" aria-hidden="true"></svg>
                        Primario
                      </span>
                    }
                  </div>
                  <div class="flex flex-wrap items-center gap-6 text-sm">
                    <span class="inline-flex items-center gap-1.5 tabular-nums">
                      <svg lucidePhone [size]="16" aria-hidden="true" class="flex-none"></svg>
                      <span class="sr-only">Celular:</span>
                      @if (guardian.person.phone) {
                        {{ guardian.person.phone }}
                      } @else {
                        <span class="text-neutral-500">Sin cargar</span>
                      }
                    </span>
                    <span class="inline-flex min-w-0 items-center gap-1.5">
                      <svg lucideMail [size]="16" aria-hidden="true" class="flex-none"></svg>
                      <span class="sr-only">Email:</span>
                      @if (guardian.person.email) {
                        <span class="wrap-anywhere">{{ guardian.person.email }}</span>
                      } @else {
                        <span class="text-neutral-500">Sin cargar</span>
                      }
                    </span>
                  </div>
                </div>

                <div class="relative flex flex-none items-center" data-row-menu>
                  <button
                    type="button"
                    aria-haspopup="menu"
                    [attr.aria-expanded]="openMenuId() === guardian.id"
                    [attr.aria-label]="'Acciones de ' + name"
                    class="flex size-7 cursor-pointer items-center justify-center rounded-md border text-sm font-semibold hover:border-neutral-200 hover:bg-neutral-100 hover:text-neutral-900 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
                    [class]="
                      openMenuId() === guardian.id
                        ? 'border-neutral-200 bg-neutral-100 text-neutral-900'
                        : 'border-transparent text-neutral-500'
                    "
                    (click)="toggleMenu(guardian.id, $event)"
                  >
                    ···
                  </button>
                  @if (openMenuId() === guardian.id) {
                    <div
                      role="menu"
                      [attr.aria-label]="'Acciones de ' + name"
                      class="absolute top-[calc(100%+4px)] right-0 z-30 flex w-max min-w-[220px] flex-col rounded-lg border bg-white p-1 text-left"
                    >
                      <button
                        type="button"
                        role="menuitem"
                        [class]="menuItem + ' text-neutral-900 hover:bg-neutral-100'"
                        (click)="open({ kind: 'edit', guardian })"
                      >
                        <svg lucidePencil [size]="16" aria-hidden="true" class="flex-none"></svg>
                        Editar
                      </button>
                      @if (!guardian.isPrimary) {
                        <button
                          type="button"
                          role="menuitem"
                          [class]="menuItem + ' text-neutral-900 hover:bg-neutral-100'"
                          (click)="open({ kind: 'action', action: 'make-primary', guardian })"
                        >
                          <svg lucideStar [size]="16" aria-hidden="true" class="flex-none"></svg>
                          Pasar a primario
                        </button>
                      }
                      <div role="separator" class="my-1 h-px bg-neutral-200"></div>
                      <button
                        type="button"
                        role="menuitem"
                        [class]="menuItem + ' text-danger hover:bg-danger-bg'"
                        (click)="open({ kind: 'action', action: 'unlink', guardian })"
                      >
                        <svg lucideUnlink [size]="16" aria-hidden="true" class="flex-none"></svg>
                        Desvincular
                      </button>
                    </div>
                  }
                </div>
              </li>
            }
          </ul>
        }
      }
    }

    @if (dialog(); as dialog) {
      @if (dialog.kind === 'link') {
        <app-guardian-form-dialog
          [member]="member()"
          [guardians]="guardians()"
          (saved)="afterChange()"
          (closed)="closeDialog()"
        />
      } @else if (dialog.kind === 'edit') {
        <app-guardian-form-dialog
          [member]="member()"
          [guardians]="guardians()"
          [guardian]="dialog.guardian"
          (saved)="afterChange()"
          (closed)="closeDialog()"
        />
      } @else {
        <app-guardian-action-dialog
          [action]="dialog.action"
          [memberId]="member().id"
          [guardian]="dialog.guardian"
          [guardians]="guardians()"
          (changed)="afterChange($event)"
          (closed)="closeDialog()"
        />
      }
    }
  `,
})
export class MemberGuardians implements OnInit {
  private readonly api = inject(GuardiansService);

  readonly member = input.required<MemberProfile>();

  protected readonly formatPerson = formatPerson;
  protected readonly menuItem =
    'flex w-full cursor-pointer items-center gap-2 rounded-md px-3 py-2 text-left text-sm whitespace-nowrap focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900';

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly guardians = signal<Guardian[]>([]);
  protected readonly openMenuId = signal<number | null>(null);
  protected readonly dialog = signal<Dialog | null>(null);

  /** Solo vale la última carga. */
  private lastLoad = 0;

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    const load = ++this.lastLoad;
    // Al recargar después de un cambio, la lista queda a la vista hasta que llega la nueva.
    if (this.status() !== 'ready') {
      this.status.set('loading');
    }
    try {
      const guardians = await this.api.list(this.member().id);
      if (load === this.lastLoad) {
        this.guardians.set(guardians);
        this.status.set('ready');
      }
    } catch {
      if (load === this.lastLoad) {
        this.status.set('error');
        this.guardians.set([]);
      }
    }
  }

  // ---- Menú de cada responsable ------------------------------------------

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

  // ---- Modales -----------------------------------------------------------

  protected open(dialog: Dialog): void {
    this.closeMenu();
    this.dialog.set(dialog);
  }

  protected closeDialog(): void {
    this.dialog.set(null);
  }

  /** Pasar a primario ya devuelve la lista; lo demás se vuelve a pedir. */
  protected afterChange(guardians: Guardian[] | null = null): void {
    this.dialog.set(null);
    if (guardians) {
      this.guardians.set(guardians);
    } else {
      void this.load();
    }
  }
}
