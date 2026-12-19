import { Component, computed, input, output, signal } from '@angular/core';
import { LucideCheck } from '@lucide/angular';

export interface CheckOption<T> {
  value: T;
  label: string;
}

function normalize(text: string): string {
  return text
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .toLowerCase();
}

/**
 * Las opciones de un filtro de selección múltiple, con un buscador si son
 * muchas. Qué queda elegido lo decide quien la usa: acá solo se avisa el toque.
 */
@Component({
  selector: 'app-check-list',
  imports: [LucideCheck],
  host: { class: 'flex flex-col gap-2' },
  template: `
    @if (searchLabel(); as searchLabel) {
      <input
        #searchInput
        type="text"
        autocomplete="off"
        [attr.aria-label]="searchLabel"
        [placeholder]="searchLabel + '…'"
        class="h-8 w-full flex-none rounded-md border border-neutral-300 bg-white px-2 text-sm outline-none placeholder:text-neutral-400 focus:border-neutral-900"
        [value]="search()"
        (input)="search.set(searchInput.value)"
      />
    }
    <div role="group" [attr.aria-label]="label()" class="flex max-h-60 flex-col overflow-y-auto">
      @for (option of visible(); track option.value) {
        @let checked = selected().includes(option.value);
        <button
          type="button"
          role="checkbox"
          [attr.aria-checked]="checked"
          class="flex w-full flex-none cursor-pointer items-start gap-2 rounded-md px-2 py-1.5 text-left text-sm text-neutral-700 hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900"
          (click)="toggled.emit(option.value)"
        >
          <span
            class="mt-0.5 flex size-4 flex-none items-center justify-center rounded-xs border"
            [class]="
              checked
                ? 'border-neutral-900 bg-neutral-900 text-white'
                : 'border-neutral-300 bg-white'
            "
          >
            @if (checked) {
              <svg lucideCheck [size]="14" aria-hidden="true"></svg>
            }
          </span>
          <span class="min-w-0 wrap-anywhere">{{ option.label }}</span>
        </button>
      } @empty {
        <p class="px-2 py-1.5 text-sm text-neutral-500">
          {{ search() ? 'No hay resultados.' : emptyMessage() }}
        </p>
      }
    </div>
  `,
})
export class CheckList<T extends string | number> {
  readonly label = input.required<string>();
  readonly options = input.required<readonly CheckOption<T>[]>();
  readonly selected = input.required<readonly T[]>();
  /** Con un texto, muestra el buscador. */
  readonly searchLabel = input<string | null>(null);
  readonly emptyMessage = input('No hay opciones.');
  readonly toggled = output<T>();

  protected readonly search = signal('');
  protected readonly visible = computed(() => {
    const text = normalize(this.search().trim());
    return this.options().filter((option) => normalize(option.label).includes(text));
  });
}
