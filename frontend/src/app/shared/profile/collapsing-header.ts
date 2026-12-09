import { signal } from '@angular/core';

/** Cuánto hay que bajar para que el encabezado se achique. */
const COMPACT_FROM_PX = 8;
/** Mientras el encabezado cambia de tamaño, el scroll que eso provoca no cuenta. */
const HEADER_LOCK_MS = 500;

/** Encabezado de una ficha, que se achica para dejarle lugar al contenido al bajar. */
export class CollapsingHeader {
  private readonly compactState = signal(false);
  private lockedUntil = 0;

  readonly compact = this.compactState.asReadonly();

  /** Vuelve al tamaño completo. */
  reset(): void {
    this.compactState.set(false);
    this.lockedUntil = 0;
  }

  onScroll(panel: HTMLElement): void {
    this.resize(panel.scrollTop > (this.compact() ? 0 : COMPACT_FROM_PX));
  }

  /** Con el encabezado chico el contenido puede entrar entero: sin scroll, se vuelve con la rueda. */
  onWheel(event: WheelEvent, panel: HTMLElement): void {
    if (event.deltaY < 0 && panel.scrollTop <= 0) {
      this.resize(false);
    }
  }

  private resize(compact: boolean): void {
    if (compact !== this.compact() && Date.now() >= this.lockedUntil) {
      this.lockedUntil = Date.now() + HEADER_LOCK_MS;
      this.compactState.set(compact);
    }
  }
}
