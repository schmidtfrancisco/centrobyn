import { Component, ElementRef, computed, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideChevronDown } from '@lucide/angular';
import { MenuPlacement } from '../../shared/menu/menu-placement';

@Component({
  selector: 'app-payment-filter-select',
  imports: [LucideCheck, LucideChevronDown, MenuPlacement],
  host: {
    class: 'relative block',
    '(document:mousedown)': 'onOutside($event)',
    '(keydown.escape)': 'close()',
  },
  template: `
    <button
      type="button"
      [attr.aria-label]="label() + ': ' + selection()"
      [attr.aria-expanded]="open()"
      class="flex w-full cursor-pointer items-center justify-between gap-2 rounded-md border bg-white text-left text-sm focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
      [class.border-neutral-900]="open()"
      [class.border-neutral-300]="!open()"
      [class]="compact() ? 'h-8 px-3' : 'h-10 px-4 font-semibold hover:border-neutral-900'"
      (click)="open.set(!open())"
    >
      <span class="truncate">{{ selection() }}</span>
      <svg lucideChevronDown [size]="16" aria-hidden="true" class="shrink-0 text-neutral-500"></svg>
    </button>
    @if (open()) {
      <div
        appMenuPlacement
        role="group"
        [attr.aria-label]="label()"
        class="absolute top-[calc(100%+4px)] left-0 z-30 flex max-h-64 w-full flex-col overflow-auto rounded-lg border bg-white p-1"
      >
        @for (option of options(); track option.id) {
          @let checked = selected().includes(option.id);
          <button
            type="button"
            [attr.role]="multiple() ? 'checkbox' : null"
            [attr.aria-checked]="multiple() ? checked : null"
            [attr.aria-pressed]="multiple() ? null : checked"
            class="flex w-full cursor-pointer items-center gap-2 rounded-md px-2 py-1.5 text-left text-sm hover:bg-neutral-100 focus-visible:outline-2 focus-visible:-outline-offset-2"
            (click)="choose(option.id)"
          >
            @if (multiple()) {
              <span
                class="flex size-4 shrink-0 items-center justify-center rounded-xs border"
                [class]="
                  checked
                    ? 'border-neutral-900 bg-neutral-900 text-white'
                    : 'border-neutral-300 bg-white'
                "
              >
                @if (checked) {
                  <svg lucideCheck [size]="12" aria-hidden="true"></svg>
                }
              </span>
            }
            <span class="min-w-0 flex-1 wrap-break-word">{{ option.name }}</span>
            @if (!multiple() && checked && !compact()) {
              <svg lucideCheck [size]="14" aria-hidden="true"></svg>
            }
          </button>
        } @empty {
          <p class="px-2 py-1.5 text-sm text-neutral-500">Sin opciones</p>
        }
      </div>
    }
  `,
})
export class PaymentFilterSelect<T extends string | number> {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  readonly label = input.required<string>();
  readonly options = input.required<readonly { id: T; name: string }[]>();
  readonly selected = input.required<readonly T[]>();
  readonly multiple = input(false);
  readonly compact = input(false);
  readonly changed = output<T[]>();
  protected readonly open = signal(false);

  protected readonly selection = computed(() => {
    const selected = this.selected();
    if (this.multiple()) {
      return selected.length ? `${this.label()} (${selected.length})` : this.label();
    }
    return (
      this.options().find((option) => option.id === selected[0] && option.id !== '')?.name ??
      this.label()
    );
  });

  protected choose(id: T): void {
    const selected = this.selected();
    if (this.multiple()) {
      this.changed.emit(
        selected.includes(id) ? selected.filter((value) => value !== id) : [...selected, id],
      );
    } else {
      this.changed.emit([id]);
      this.close();
    }
  }

  protected close(): void {
    if (this.open()) {
      this.open.set(false);
      this.host.nativeElement.querySelector('button')?.focus();
    }
  }

  protected onOutside(event: MouseEvent): void {
    if (!this.host.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }
}
