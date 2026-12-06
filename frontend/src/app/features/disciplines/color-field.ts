import { Component, ElementRef, computed, model, signal, viewChild } from '@angular/core';
import { LucidePlus, LucideTriangleAlert } from '@lucide/angular';
import { SUGGESTED_COLORS, isHardToSee } from './color';
import { ColorPicker } from './color-picker';

/**
 * Color de la disciplina: uno de los sugeridos o cualquier otro. Si se ve poco
 * sobre blanco lo avisa, pero lo deja elegir.
 */
@Component({
  selector: 'app-color-field',
  imports: [ColorPicker, LucidePlus, LucideTriangleAlert],
  host: {
    role: 'group',
    'aria-labelledby': 'discipline-color-label',
    class: 'flex flex-col gap-1.5',
    '(document:mousedown)': 'onDocumentMouseDown($event)',
  },
  template: `
    <div id="discipline-color-label" class="field-label">Color</div>
    <div class="flex items-center gap-3 py-1 pl-1">
      @for (color of suggested; track color) {
        <button
          type="button"
          class="size-7 flex-none cursor-pointer rounded-full focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
          [class]="color === value() ? selectedRing : ''"
          [style.background-color]="color"
          [attr.aria-label]="'Color ' + color"
          [attr.aria-pressed]="color === value()"
          (click)="choose(color)"
        ></button>
      }
      <div #custom class="relative flex-none" (keydown.escape)="onEscape($event)">
        <button
          #trigger
          type="button"
          aria-label="Elegir otro color"
          aria-haspopup="dialog"
          class="flex size-7 cursor-pointer items-center justify-center rounded-full focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
          [class]="
            isCustom()
              ? selectedRing
              : open()
                ? 'border border-neutral-900 bg-white hover:bg-neutral-100'
                : 'border border-neutral-200 bg-white hover:bg-neutral-100'
          "
          [style.background-color]="isCustom() ? value() : null"
          [attr.aria-pressed]="isCustom()"
          [attr.aria-expanded]="open()"
          (click)="open.set(!open())"
        >
          @if (!isCustom()) {
            <svg lucidePlus [size]="16" aria-hidden="true"></svg>
          }
        </button>
        @if (open()) {
          <app-color-picker
            class="absolute top-[calc(100%+8px)] right-0 z-50"
            [initial]="value() ?? suggested[0]"
            (chosen)="choose($event); close()"
            (cancelled)="close()"
          />
        }
      </div>
    </div>
    @if (hardToSee()) {
      <div
        role="status"
        class="flex gap-2 rounded-lg border border-warning-border bg-warning-bg p-3 text-sm text-warning"
      >
        <svg lucideTriangleAlert [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
        <span>Este color casi no se ve sobre fondo blanco. Probá con un tono más oscuro.</span>
      </div>
    }
  `,
})
export class ColorField {
  /** `#RRGGBB` en mayúsculas; `null` mientras no se eligió. */
  readonly value = model.required<string | null>();

  protected readonly suggested = SUGGESTED_COLORS;
  protected readonly selectedRing = 'ring-2 ring-neutral-900 ring-offset-2 ring-offset-white';

  private readonly custom = viewChild.required<ElementRef<HTMLElement>>('custom');
  private readonly trigger = viewChild.required<ElementRef<HTMLElement>>('trigger');

  protected readonly open = signal(false);

  protected readonly isCustom = computed(() => {
    const value = this.value();
    return value !== null && !SUGGESTED_COLORS.includes(value);
  });

  protected readonly hardToSee = computed(() => {
    const value = this.value();
    return value !== null && isHardToSee(value);
  });

  protected choose(color: string): void {
    this.value.set(color);
  }

  protected close(): void {
    this.open.set(false);
    this.trigger().nativeElement.focus();
  }

  /** Cierra solo el selector, no el modal. */
  protected onEscape(event: Event): void {
    if (this.open()) {
      event.stopPropagation();
      this.close();
    }
  }

  protected onDocumentMouseDown(event: MouseEvent): void {
    if (this.open() && !this.custom().nativeElement.contains(event.target as Node)) {
      this.open.set(false);
    }
  }
}
