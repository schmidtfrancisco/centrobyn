import { Component, ElementRef, OnInit, inject, input, output, signal } from '@angular/core';
import { LucideCheck, LucideX } from '@lucide/angular';
import { Hsv, hexToHsv, hsvToHex, normalizeHex } from './color';

const HUE_MAX = 360;

const clamp = (value: number, max: number) => Math.min(Math.max(value, 0), max);

/**
 * Selector para elegir cualquier color: saturación y brillo, tono y código.
 * Nada cambia en el formulario hasta «Usar este color».
 */
@Component({
  selector: 'app-color-picker',
  imports: [LucideCheck, LucideX],
  host: {
    role: 'dialog',
    'aria-label': 'Selector de color',
    class: 'flex w-60 flex-col gap-3 rounded-lg border bg-white p-3',
  },
  template: `
    <div
      role="slider"
      tabindex="0"
      aria-label="Saturación y brillo"
      aria-valuemin="0"
      aria-valuemax="100"
      [attr.aria-valuenow]="percent(hsv().s)"
      [attr.aria-valuetext]="
        'Saturación ' + percent(hsv().s) + ' %, brillo ' + percent(hsv().v) + ' %'
      "
      class="relative h-40 cursor-crosshair touch-none rounded-md focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
      [style.background]="
        'linear-gradient(to top, #000, transparent), linear-gradient(to right, #fff, hsl(' +
        hsv().h +
        ', 100%, 50%))'
      "
      (pointerdown)="startDrag($event); dragShade($event)"
      (pointermove)="dragShade($event)"
      (keydown)="onShadeKey($event)"
    >
      <span
        class="pointer-events-none absolute size-3 -translate-1/2 rounded-full border border-neutral-900 bg-white"
        [style.left.%]="hsv().s * 100"
        [style.top.%]="(1 - hsv().v) * 100"
      ></span>
    </div>
    <div
      role="slider"
      tabindex="0"
      aria-label="Tono"
      aria-valuemin="0"
      aria-valuemax="360"
      [attr.aria-valuenow]="round(hsv().h)"
      class="relative h-3 cursor-pointer touch-none rounded-md focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
      style="background: linear-gradient(to right, #f00, #ff0, #0f0, #0ff, #00f, #f0f, #f00)"
      (pointerdown)="startDrag($event); dragHue($event)"
      (pointermove)="dragHue($event)"
      (keydown)="onHueKey($event)"
    >
      <span
        class="pointer-events-none absolute top-1/2 size-3.5 -translate-1/2 rounded-full border border-neutral-900 bg-white"
        [style.left.%]="(hsv().h / 360) * 100"
      ></span>
    </div>
    <div class="flex items-center gap-2">
      <span
        aria-hidden="true"
        class="size-6 flex-none rounded-md border"
        [style.background-color]="hex()"
      ></span>
      <input
        #hexInput
        type="text"
        aria-label="Código del color"
        autocomplete="off"
        spellcheck="false"
        maxlength="7"
        class="h-6 w-20 border-b bg-transparent text-xs outline-none"
        [class]="
          valid()
            ? 'border-transparent text-neutral-500 focus:border-neutral-900'
            : 'border-danger text-danger'
        "
        [value]="text()"
        [attr.aria-invalid]="valid() ? null : true"
        (input)="onText(hexInput.value)"
        (keydown.enter)="$event.preventDefault(); use()"
      />
    </div>
    <div class="flex justify-end gap-2">
      <button
        type="button"
        class="inline-flex h-8 cursor-pointer items-center gap-1 rounded-md border bg-white px-2 text-xs font-semibold whitespace-nowrap hover:border-neutral-300 hover:bg-neutral-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
        (click)="cancelled.emit()"
      >
        <svg lucideX [size]="14" aria-hidden="true"></svg>
        Cancelar
      </button>
      <button
        type="button"
        class="inline-flex h-8 items-center gap-1 rounded-md bg-neutral-900 px-2 text-xs font-semibold whitespace-nowrap text-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900 enabled:cursor-pointer enabled:hover:bg-neutral-700 disabled:cursor-not-allowed disabled:opacity-50"
        [disabled]="!valid()"
        (click)="use()"
      >
        <svg lucideCheck [size]="14" aria-hidden="true"></svg>
        Usar este color
      </button>
    </div>
  `,
})
export class ColorPicker implements OnInit {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  /** Color con el que se abre. */
  readonly initial = input.required<string>();

  readonly chosen = output<string>();
  readonly cancelled = output<void>();

  protected readonly hsv = signal<Hsv>({ h: 0, s: 0, v: 0 });
  /** El último color válido. */
  protected readonly hex = signal('');
  /** Lo escrito en el código, que puede estar a medias. */
  protected readonly text = signal('');
  protected readonly valid = signal(true);

  protected readonly round = Math.round;
  protected readonly percent = (value: number) => Math.round(value * 100);

  ngOnInit(): void {
    this.onText(this.initial());
    setTimeout(() => {
      const element = this.host.nativeElement;
      element.scrollIntoView?.({ block: 'nearest' });
      element.querySelector<HTMLElement>('[role="slider"]')?.focus({ preventScroll: true });
    });
  }

  protected onText(value: string): void {
    this.text.set(value);
    const hex = normalizeHex(value);
    this.valid.set(hex !== null);
    if (hex) {
      this.hex.set(hex);
      this.hsv.set(hexToHsv(hex));
    }
  }

  private change(changes: Partial<Hsv>): void {
    const hsv = { ...this.hsv(), ...changes };
    const hex = hsvToHex(hsv);
    this.hsv.set(hsv);
    this.hex.set(hex);
    this.text.set(hex);
    this.valid.set(true);
  }

  // ---- Mouse -------------------------------------------------------------

  /** Mientras se arrastra, el control sigue recibiendo el movimiento aunque el mouse salga de él. */
  protected startDrag(event: PointerEvent): void {
    (event.currentTarget as HTMLElement).setPointerCapture(event.pointerId);
  }

  protected dragShade(event: PointerEvent): void {
    const position = this.position(event);
    if (position) {
      this.change({ s: position.x, v: 1 - position.y });
    }
  }

  protected dragHue(event: PointerEvent): void {
    const position = this.position(event);
    if (position) {
      this.change({ h: position.x * HUE_MAX });
    }
  }

  /** Dónde está el mouse dentro del control, de 0 a 1; `null` si no se está arrastrando. */
  private position(event: PointerEvent): { x: number; y: number } | null {
    const element = event.currentTarget as HTMLElement;
    if (!element.hasPointerCapture(event.pointerId)) {
      return null;
    }
    const rect = element.getBoundingClientRect();
    return {
      x: clamp((event.clientX - rect.left) / rect.width, 1),
      y: clamp((event.clientY - rect.top) / rect.height, 1),
    };
  }

  // ---- Teclado -----------------------------------------------------------

  protected onShadeKey(event: KeyboardEvent): void {
    const { s, v } = this.hsv();
    const step = 0.02;
    const changes: Record<string, Partial<Hsv>> = {
      ArrowLeft: { s: clamp(s - step, 1) },
      ArrowRight: { s: clamp(s + step, 1) },
      ArrowDown: { v: clamp(v - step, 1) },
      ArrowUp: { v: clamp(v + step, 1) },
    };
    this.applyKey(event, changes[event.key]);
  }

  protected onHueKey(event: KeyboardEvent): void {
    const step = event.key === 'ArrowLeft' || event.key === 'ArrowDown' ? -4 : 4;
    if (event.key.startsWith('Arrow')) {
      this.applyKey(event, { h: clamp(this.hsv().h + step, HUE_MAX) });
    }
  }

  private applyKey(event: KeyboardEvent, changes: Partial<Hsv> | undefined): void {
    if (changes) {
      event.preventDefault();
      this.change(changes);
    }
  }

  protected use(): void {
    if (this.valid()) {
      this.chosen.emit(this.hex());
    }
  }
}
