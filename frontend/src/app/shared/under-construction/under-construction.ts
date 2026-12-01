import { Component, input } from '@angular/core';
import { LucideConstruction } from '@lucide/angular';

/** Estado vacío de una pantalla que todavía no está hecha. */
@Component({
  selector: 'app-under-construction',
  imports: [LucideConstruction],
  host: {
    class: 'flex flex-1 flex-col items-center justify-center gap-2 px-6 py-16 text-center',
  },
  template: `
    <span
      class="mb-2 flex size-9 items-center justify-center rounded-full bg-neutral-100 text-neutral-600"
    >
      <svg lucideConstruction [size]="20" [strokeWidth]="1.75"></svg>
    </span>
    <div class="text-base font-semibold">En construcción</div>
    <p class="max-w-[420px] text-sm text-pretty text-neutral-500">{{ message() }}</p>
  `,
})
export class UnderConstruction {
  readonly message = input.required<string>();
}
