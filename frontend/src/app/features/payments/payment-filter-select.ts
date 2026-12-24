import { Component, computed, input, output } from '@angular/core';
import { LucideChevronDown } from '@lucide/angular';
import { NamedPaymentReference } from './payment-query.service';

@Component({
  selector: 'app-payment-filter-select',
  imports: [LucideChevronDown],
  template: `
    <details class="relative">
      <summary
        class="flex h-10 cursor-pointer list-none items-center justify-between gap-3 rounded-md border bg-white px-3 text-sm hover:border-neutral-500"
      >
        {{ label() }}: {{ selection() }}
        <svg lucideChevronDown [size]="16" aria-hidden="true"></svg>
      </summary>
      <div
        class="absolute z-10 mt-1 max-h-64 min-w-full overflow-auto rounded-md border bg-white p-2 shadow-md"
      >
        @for (option of options(); track option.id) {
          <label
            class="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 text-sm hover:bg-neutral-100"
          >
            <input
              type="checkbox"
              [checked]="selected().includes(option.id)"
              (change)="toggle(option.id)"
            />
            {{ option.name }}
          </label>
        } @empty {
          <p class="px-2 py-1.5 text-sm text-neutral-500">Sin opciones</p>
        }
      </div>
    </details>
  `,
})
export class PaymentFilterSelect {
  readonly label = input.required<string>();
  readonly options = input.required<NamedPaymentReference[]>();
  readonly selected = input.required<number[]>();
  readonly changed = output<number[]>();

  protected readonly selection = computed(() =>
    this.selected().length ? this.selected().length : 'Todos',
  );

  protected toggle(id: number): void {
    const selected = this.selected();
    this.changed.emit(
      selected.includes(id) ? selected.filter((value) => value !== id) : [...selected, id],
    );
  }
}
