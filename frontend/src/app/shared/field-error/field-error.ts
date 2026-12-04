import { Component, input } from '@angular/core';
import { LucideCircleX } from '@lucide/angular';

/** Mensaje de error debajo de un campo: 12px en rojo con `circle-x` de 14px. Sin mensaje, nada. */
@Component({
  selector: 'app-field-error',
  imports: [LucideCircleX],
  host: { class: 'contents' },
  template: `
    @if (message(); as message) {
      <div [id]="errorId()" class="flex items-center gap-1.5 text-xs text-danger">
        <svg lucideCircleX [size]="14" aria-hidden="true" class="flex-none"></svg>
        <span>{{ message }}</span>
      </div>
    }
  `,
})
export class FieldError {
  readonly message = input<string | null>(null);
  readonly errorId = input<string | null>(null);
}
