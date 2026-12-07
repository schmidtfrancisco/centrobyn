import { Component, input, output } from '@angular/core';

/** Filtro de sí o no: la etiqueta arriba y, en un recuadro, el texto con su toggle. */
@Component({
  selector: 'app-filter-toggle',
  host: { class: 'flex flex-col gap-1.5' },
  template: `
    <div class="text-xs font-semibold text-neutral-500">{{ label() }}</div>
    <div class="flex h-10 items-center gap-3 rounded-md border bg-white px-3 text-sm">
      <span
        class="whitespace-nowrap"
        [class.cursor-help]="hint() !== null"
        [attr.title]="hint()"
        >{{ text() }}</span
      >
      <button
        type="button"
        role="switch"
        [attr.aria-checked]="checked()"
        [attr.aria-label]="text()"
        [attr.aria-description]="hint()"
        class="relative h-5 w-9 flex-none cursor-pointer rounded-full focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
        [class]="checked() ? 'bg-neutral-900' : 'bg-neutral-300'"
        (click)="changed.emit(!checked())"
      >
        <span
          class="absolute top-0.5 size-4 rounded-full bg-white transition-[left] duration-100"
          [class]="checked() ? 'left-[18px]' : 'left-0.5'"
        ></span>
      </button>
    </div>
  `,
})
export class FilterToggle {
  readonly label = input.required<string>();
  readonly text = input.required<string>();
  readonly hint = input<string | null>(null);
  readonly checked = input.required<boolean>();
  readonly changed = output<boolean>();
}
