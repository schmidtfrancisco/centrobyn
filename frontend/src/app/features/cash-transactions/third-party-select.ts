import {
  Component,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
  ElementRef,
} from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { LucideSearch, LucideX } from '@lucide/angular';
import { catchError, from, map, of, startWith, switchMap, timer } from 'rxjs';
import { ThirdPartiesService } from '../third-parties/third-parties.service';

type Party = { id: number; legalName: string };
type SearchResult = { items: Party[]; status: 'loading' | 'ready' | 'error' };
const LOADING: SearchResult = { items: [], status: 'loading' };

@Component({
  selector: 'app-cash-third-party-select',
  imports: [LucideSearch, LucideX],
  template: `
    <div
      class="relative flex h-10 items-center rounded-md border border-neutral-200 bg-white focus-within:border-neutral-900"
      [class.border-danger]="invalid()"
    >
      <input
        #text
        id="cash-third-party"
        type="text"
        role="combobox"
        autocomplete="off"
        aria-label="Tercero registrado"
        aria-autocomplete="list"
        [attr.aria-expanded]="open()"
        [attr.aria-controls]="open() ? 'cash-third-party-options' : null"
        [attr.aria-activedescendant]="activeOption()"
        [attr.aria-invalid]="invalid() || null"
        class="h-full min-w-0 flex-1 rounded-md bg-transparent px-3 text-sm outline-none placeholder:text-neutral-400"
        placeholder="Buscar tercero registrado…"
        [value]="selected()?.legalName ?? query()"
        [readOnly]="selected() !== null"
        [disabled]="disabled()"
        (input)="changeQuery(text.value)"
        (focus)="showOptions()"
        (blur)="open.set(false)"
        (keydown)="onKey($event)"
      />
      @if (selected()) {
        <button
          type="button"
          class="mr-2 grid size-7 place-items-center rounded-md hover:bg-neutral-100"
          aria-label="Quitar tercero"
          [disabled]="disabled()"
          (click)="clear()"
        >
          <svg lucideX [size]="16" aria-hidden="true"></svg>
        </button>
      } @else {
        <svg lucideSearch [size]="16" aria-hidden="true" class="mr-3 text-neutral-500"></svg>
      }
      @if (open()) {
        <div
          id="cash-third-party-options"
          role="listbox"
          aria-label="Terceros registrados"
          class="absolute inset-x-0 top-11 z-20 max-h-60 overflow-y-auto rounded-md border bg-white p-1"
        >
          @for (party of result().items; track party.id; let i = $index) {
            <div
              role="option"
              [id]="'cash-third-party-' + party.id"
              [attr.aria-selected]="active() === i"
              class="cursor-pointer rounded-md px-3 py-2 text-sm"
              [class.bg-neutral-100]="active() === i"
              (mouseenter)="active.set(i)"
              (mousedown)="$event.preventDefault()"
              (click)="pick(party)"
            >
              {{ party.legalName }}
            </div>
          } @empty {
            <p role="status" class="px-3 py-2 text-sm text-neutral-500">
              @switch (result().status) {
                @case ('loading') {
                  Buscando…
                }
                @case ('error') {
                  No pudimos buscar terceros.
                }
                @default {
                  No se encontraron terceros activos.
                }
              }
            </p>
          }
        </div>
      }
    </div>
  `,
})
export class CashThirdPartySelect {
  readonly selected = input<Party | null>(null);
  readonly selectedChange = output<Party | null>();
  readonly invalid = input(false);
  readonly disabled = input(false);

  private readonly service = inject(ThirdPartiesService);
  private readonly field = viewChild.required<ElementRef<HTMLInputElement>>('text');
  protected readonly query = signal('');
  protected readonly open = signal(false);
  protected readonly active = signal(-1);
  private readonly search = computed(() => (this.open() ? this.query().trim() : null));
  protected readonly result = toSignal(
    toObservable(this.search).pipe(
      switchMap((search) =>
        search === null
          ? of(LOADING)
          : timer(search ? 200 : 0).pipe(
              switchMap(() => from(this.service.list(search, 0, 25, true))),
              map((page): SearchResult => ({ items: page.items, status: 'ready' })),
              catchError(() => of<SearchResult>({ items: [], status: 'error' })),
              startWith(LOADING),
            ),
      ),
    ),
    { initialValue: LOADING },
  );
  protected readonly activeOption = computed(() => {
    const party = this.result().items[this.active()];
    return this.open() && party ? `cash-third-party-${party.id}` : null;
  });

  protected showOptions(): void {
    if (!this.selected()) {
      this.open.set(true);
    }
  }

  protected changeQuery(value: string): void {
    this.query.set(value);
    this.active.set(-1);
    this.showOptions();
  }

  protected clear(): void {
    this.selectedChange.emit(null);
    this.field().nativeElement.focus();
    this.open.set(true);
  }

  protected pick(party: Party): void {
    this.selectedChange.emit(party);
    this.query.set('');
    this.active.set(-1);
    this.open.set(false);
  }

  protected onKey(event: KeyboardEvent): void {
    if (event.key === 'Escape' && this.open()) {
      event.preventDefault();
      this.open.set(false);
    } else if (event.key === 'Enter' && this.open()) {
      event.preventDefault();
      const party = this.result().items[this.active()];
      if (party) this.pick(party);
    } else if (['ArrowDown', 'ArrowUp'].includes(event.key) && !this.selected()) {
      event.preventDefault();
      this.showOptions();
      const step = event.key === 'ArrowDown' ? 1 : -1;
      this.active.set(Math.min(this.result().items.length - 1, Math.max(0, this.active() + step)));
      this.field()
        .nativeElement.ownerDocument.getElementById(this.activeOption() ?? '')
        ?.scrollIntoView?.({ block: 'nearest' });
    }
  }
}
