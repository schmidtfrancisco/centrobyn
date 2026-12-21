import { Directive, ElementRef, afterNextRender, inject } from '@angular/core';

/** Separación entre el botón y el menú, igual a la de `top-[calc(100%+4px)]`. */
const GAP_PX = 4;

/**
 * Menú desplegable de una fila de tabla. Se abre hacia abajo; si ahí no entra
 * dentro de la caja que scrollea (la tabla o la pantalla) y arriba sí, se abre
 * hacia arriba. Va en el elemento del menú, posicionado con `absolute` respecto
 * de su botón, y se mide al aparecer.
 */
@Directive({ selector: '[appMenuPlacement]' })
export class MenuPlacement {
  private readonly menu = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  constructor() {
    afterNextRender({ read: () => this.place() });
  }

  private place(): void {
    const box = scrollParent(this.menu);
    const anchor = this.menu.offsetParent;
    if (!box || !anchor) {
      return;
    }
    const limits = box.getBoundingClientRect();
    const menu = this.menu.getBoundingClientRect();
    const fitsAbove = anchor.getBoundingClientRect().top - menu.height - GAP_PX >= limits.top;
    if (menu.bottom > limits.bottom && fitsAbove) {
      this.menu.style.top = 'auto';
      this.menu.style.bottom = `calc(100% + ${GAP_PX}px)`;
    }
  }
}

function scrollParent(element: HTMLElement): HTMLElement | null {
  for (let parent = element.parentElement; parent; parent = parent.parentElement) {
    const overflow = getComputedStyle(parent).overflowY;
    if (overflow === 'auto' || overflow === 'scroll') {
      return parent;
    }
  }
  return null;
}
