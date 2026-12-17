import {
  AfterViewInit,
  Component,
  ElementRef,
  OnDestroy,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { LucideSearch, LucideUserRound, LucideUserRoundX } from '@lucide/angular';
import { formatDocument, formatPerson } from '../../shared/format/person';
import { MembersService, PersonResult } from '../members/members.service';
import { PersonReference } from './payments.service';

/** Espera después de la última tecla antes de buscar. */
export const PAYER_SEARCH_DELAY_MS = 250;

/** `DNI 14.551.209 · Socio, Responsable`. */
export function payerMeta(person: PersonResult): string {
  const document = person.documentNumber
    ? formatDocument(person.documentType, person.documentNumber)
    : 'Sin documento';
  const roles = [
    person.member ? 'Socio' : null,
    person.isGuardian ? 'Responsable' : null,
    person.isTeacher ? 'Profesor' : null,
    person.thirdParty ? 'Tercero' : null,
  ].filter((role) => role !== null);
  return roles.length ? `${document} · ${roles.join(', ')}` : document;
}

/**
 * Cambiar a nombre de quién sale el recibo: busca entre las personas ya
 * registradas y siempre ofrece «Sin pagador». Con Escape, o al salir sin
 * elegir, queda el que estaba.
 */
@Component({
  selector: 'app-payer-search',
  imports: [LucideSearch, LucideUserRound, LucideUserRoundX],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
  },
  template: `
    <svg
      lucideSearch
      [size]="16"
      aria-hidden="true"
      class="pointer-events-none absolute top-3 left-3 text-neutral-500"
    ></svg>
    <input
      #field
      type="text"
      role="combobox"
      autocomplete="off"
      aria-autocomplete="list"
      aria-expanded="true"
      aria-controls="payer-options"
      placeholder="Buscar persona registrada…"
      class="h-10 w-full rounded-md border border-neutral-200 bg-white pr-3 pl-9 text-sm outline-none focus:border-neutral-900"
      [id]="inputId()"
      [attr.aria-activedescendant]="active() >= 0 ? 'payer-option-' + active() : null"
      (input)="onQuery(field.value)"
      (keydown)="onKey($event)"
    />
    <div
      id="payer-options"
      role="listbox"
      aria-label="Pagador"
      class="absolute top-11 right-0 left-0 z-50 flex max-h-80 flex-col overflow-y-auto rounded-lg border bg-white p-1"
    >
      @switch (status()) {
        @case ('loading') {
          <div role="status" class="px-3 py-2 text-sm text-neutral-500">Buscando…</div>
        }
        @case ('error') {
          <div role="alert" class="px-3 py-2 text-sm text-danger">
            No pudimos buscar personas. Probá de nuevo en unos minutos.
          </div>
        }
        @case ('ready') {
          @for (person of results(); track person.id; let i = $index) {
            <div
              role="option"
              aria-selected="false"
              class="flex cursor-pointer items-center gap-2 rounded-md px-3 py-2 text-sm"
              [class.bg-neutral-100]="active() === i"
              [id]="'payer-option-' + i"
              (mouseenter)="active.set(i)"
              (click)="choose(person)"
            >
              <svg lucideUserRound [size]="16" aria-hidden="true" class="flex-none"></svg>
              <span class="flex min-w-0 flex-1 flex-col gap-0.5">
                <span class="wrap-anywhere">{{ formatPerson(person) }}</span>
                <span class="text-xs text-neutral-500">{{ payerMeta(person) }}</span>
              </span>
            </div>
          } @empty {
            <div class="px-3 py-2 text-sm text-neutral-500">
              No encontramos personas. Probá con otro apellido o con el DNI.
            </div>
          }
        }
      }
      @if (status() !== 'idle') {
        <div class="my-1 h-px flex-none bg-neutral-200"></div>
      }
      <div
        role="option"
        aria-selected="false"
        class="flex cursor-pointer items-center gap-2 rounded-md px-3 py-2 text-sm"
        [class.bg-neutral-100]="active() === results().length"
        [id]="'payer-option-' + results().length"
        (mouseenter)="active.set(results().length)"
        (click)="choose(null)"
      >
        <svg lucideUserRoundX [size]="16" aria-hidden="true" class="flex-none"></svg>
        Sin pagador
      </div>
    </div>
  `,
})
export class PayerSearch implements AfterViewInit, OnDestroy {
  private readonly api = inject(MembersService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly field = viewChild.required<ElementRef<HTMLInputElement>>('field');

  readonly inputId = input.required<string>();
  /** `null`: sin pagador. */
  readonly selected = output<PersonReference | null>();
  readonly cancelled = output<void>();

  protected readonly formatPerson = formatPerson;
  protected readonly payerMeta = payerMeta;
  protected readonly status = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  protected readonly results = signal<PersonResult[]>([]);
  /** La opción marcada con el teclado; «Sin pagador» va después de los resultados. */
  protected readonly active = signal(-1);

  private timer: ReturnType<typeof setTimeout> | undefined;
  /** Solo vale la respuesta de la última búsqueda. */
  private lastSearch = 0;

  ngAfterViewInit(): void {
    this.field().nativeElement.focus();
  }

  protected choose(person: PersonResult | null): void {
    this.selected.emit(
      person && { id: person.id, firstName: person.firstName, lastName: person.lastName },
    );
  }

  protected onKey(event: KeyboardEvent): void {
    const count = this.results().length + 1;
    switch (event.key) {
      case 'Escape':
        event.preventDefault();
        this.cancelled.emit();
        break;
      case 'ArrowDown':
      case 'ArrowUp':
        event.preventDefault();
        this.active.set(
          event.key === 'ArrowDown'
            ? (this.active() + 1) % count
            : (Math.max(this.active(), 0) - 1 + count) % count,
        );
        break;
      case 'Enter':
        event.preventDefault();
        if (this.active() >= 0) {
          this.choose(this.results()[this.active()] ?? null);
        }
        break;
    }
  }

  protected onQuery(value: string): void {
    clearTimeout(this.timer);
    const search = ++this.lastSearch;
    const text = value.trim();
    this.active.set(-1);
    this.results.set([]);
    if (!text) {
      this.status.set('idle');
      return;
    }
    this.status.set('loading');
    this.timer = setTimeout(() => void this.search(text, search), PAYER_SEARCH_DELAY_MS);
  }

  private async search(text: string, search: number): Promise<void> {
    try {
      const results = await this.api.searchPeople(text);
      if (search === this.lastSearch) {
        this.active.set(-1);
        this.results.set(results);
        this.status.set('ready');
      }
    } catch {
      if (search === this.lastSearch) {
        this.status.set('error');
      }
    }
  }

  protected onDocumentMouseDown(event: MouseEvent): void {
    if (!this.host.nativeElement.contains(event.target as Node)) {
      this.cancelled.emit();
    }
  }

  ngOnDestroy(): void {
    clearTimeout(this.timer);
    this.lastSearch++;
  }
}
