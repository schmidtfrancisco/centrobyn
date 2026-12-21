import { DestroyRef, Directive, ElementRef, afterNextRender, inject } from '@angular/core';

/** Separación entre la barra y los bordes de la caja. */
const INSET_PX = 4;
/** Alto mínimo de la barra, para que se pueda agarrar. */
const MIN_THUMB_PX = 24;

/**
 * Caja que scrollea por dentro con una barra propia dibujada encima del
 * contenido: la del navegador ocupa una columna propia y deja una franja al
 * costado de las filas. Va junto con la clase `table-scroll`, que oculta la
 * barra nativa. Si el primer hijo es un encabezado fijo (`sticky`), la barra
 * arranca debajo de él. La rueda y el teclado siguen scrolleando como siempre;
 * la barra se puede arrastrar.
 */
@Directive({ selector: '[appScrollArea]' })
export class ScrollArea {
  private readonly box = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly thumb = document.createElement('div');

  constructor() {
    const thumb = this.thumb;
    thumb.className = 'scroll-area-thumb';
    thumb.setAttribute('aria-hidden', 'true');

    const update = () => this.update();
    // Sin ResizeObserver (como en los tests) la barra se acomoda igual al scrollear.
    const resize = typeof ResizeObserver === 'function' ? new ResizeObserver(update) : null;
    const changes = new MutationObserver(update);
    let drag: { y: number; scrollTop: number } | null = null;

    const onPointerDown = (event: PointerEvent) => {
      event.preventDefault();
      thumb.setPointerCapture(event.pointerId);
      thumb.dataset['dragging'] = '';
      drag = { y: event.clientY, scrollTop: this.box.scrollTop };
    };
    const onPointerMove = (event: PointerEvent) => {
      if (drag) {
        this.box.scrollTop = drag.scrollTop + (event.clientY - drag.y) * this.ratio();
      }
    };
    const onPointerUp = () => {
      drag = null;
      delete thumb.dataset['dragging'];
    };

    afterNextRender(() => {
      if (getComputedStyle(this.box).position === 'static') {
        this.box.style.position = 'relative';
      }
      this.box.append(thumb);
      this.box.addEventListener('scroll', update, { passive: true });
      thumb.addEventListener('pointerdown', onPointerDown);
      thumb.addEventListener('pointermove', onPointerMove);
      thumb.addEventListener('pointerup', onPointerUp);
      thumb.addEventListener('pointercancel', onPointerUp);
      resize?.observe(this.box);
      changes.observe(this.box, { childList: true, subtree: true });
      update();
    });

    inject(DestroyRef).onDestroy(() => {
      this.box.removeEventListener('scroll', update);
      resize?.disconnect();
      changes.disconnect();
      thumb.remove();
    });
  }

  /** Cuánto scrollea el contenido por cada píxel que se mueve la barra. */
  private ratio(): number {
    const { track, thumb } = this.measure();
    const free = track - thumb;
    return free > 0 ? (this.box.scrollHeight - this.box.clientHeight) / free : 0;
  }

  private measure(): { top: number; track: number; thumb: number } {
    const { clientHeight, scrollHeight } = this.box;
    const first = this.box.firstElementChild;
    const header =
      first instanceof HTMLElement && getComputedStyle(first).position === 'sticky'
        ? first.offsetHeight
        : 0;
    const top = header + INSET_PX;
    const track = Math.max(0, clientHeight - top - INSET_PX);
    const thumb = Math.min(track, Math.max(MIN_THUMB_PX, (track * clientHeight) / scrollHeight));
    return { top, track, thumb };
  }

  private update(): void {
    const { scrollTop, scrollHeight, clientHeight } = this.box;
    const overflow = scrollHeight - clientHeight;
    if (overflow <= 1) {
      this.thumb.style.display = 'none';
      return;
    }
    const { top, track, thumb } = this.measure();
    const offset = ((track - thumb) * scrollTop) / overflow;
    this.thumb.style.display = '';
    this.thumb.style.height = `${thumb}px`;
    // Hijo de la caja que scrollea: se le suma el scroll para que quede quieto.
    this.thumb.style.top = `${scrollTop + top + offset}px`;
  }
}
