import {
  DestroyRef,
  Directive,
  ElementRef,
  afterNextRender,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';

/**
 * Ajusta el encabezado completo de una ficha al alto que le deja la solapa,
 * para que el contenido de la solapa entre sin scroll. Va en la ficha, que
 * tiene que marcar con `data-fit` el encabezado completo (`full`), su
 * contenido (`full-body`), el achicado (`compact`) y el panel de la solapa
 * (`panel`).
 *
 * Pone en la ficha `--fit`, de 0 a 1: con 1 el encabezado tiene su tamaño
 * original y con 0 el mínimo (las medidas, en la utilidad `profile-fit` de
 * styles.css). Si ni con el mínimo entra, `tooSmall` pide el achicado.
 */
@Directive({
  selector: '[appProfileFit]',
  exportAs: 'profileFit',
  host: { class: 'profile-fit', '[style.--fit]': 'fit()' },
})
export class ProfileFit {
  /** Si la solapa va con el encabezado completo. */
  readonly enabled = input(true, { alias: 'appProfileFit' });
  readonly tooSmall = signal(false);
  protected readonly fit = signal(1);

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private frame = 0;

  constructor() {
    const destroyRef = inject(DestroyRef);
    afterNextRender(() => {
      const schedule = () => this.schedule();
      // El tamaño de la ficha cambia con la ventana; el contenido, al cargar o al
      // cambiar de solapa.
      const resize = typeof ResizeObserver === 'function' ? new ResizeObserver(schedule) : null;
      const mutation = new MutationObserver(schedule);
      resize?.observe(this.host);
      mutation.observe(this.host, { childList: true, subtree: true, characterData: true });
      this.measure();
      destroyRef.onDestroy(() => {
        resize?.disconnect();
        mutation.disconnect();
        cancelAnimationFrame(this.frame);
      });
    });
    effect(() => {
      this.enabled();
      untracked(() => this.schedule());
    });
  }

  private schedule(): void {
    if (typeof requestAnimationFrame !== 'function') {
      return;
    }
    cancelAnimationFrame(this.frame);
    this.frame = requestAnimationFrame(() => this.measure());
  }

  private measure(): void {
    const part = (name: string) => this.host.querySelector<HTMLElement>(`[data-fit="${name}"]`);
    const full = part('full');
    const body = part('full-body');
    const compact = part('compact');
    const panel = part('panel');
    if (!this.enabled() || !full || !body || !compact || !panel) {
      this.tooSmall.set(false);
      return;
    }
    // Encabezados y panel se reparten un alto fijo (el resto, las solapas, no
    // cambia): lo que el contenido no usa queda para el encabezado.
    const shared = full.offsetHeight + compact.offsetHeight + panel.offsetHeight;
    const left = shared - contentHeight(panel);

    const style = this.host.style;
    const current = style.getPropertyValue('--fit');
    style.setProperty('--fit', '1');
    const largest = body.scrollHeight;
    style.setProperty('--fit', '0');
    const smallest = body.scrollHeight;
    style.setProperty('--fit', current);

    if (left >= largest) {
      this.set(1, false);
    } else if (left >= smallest) {
      // Un poco por debajo: el redondeo no tiene que dejar ni un píxel de scroll.
      this.set(Math.max(0, (left - 1 - smallest) / (largest - smallest)), false);
    } else {
      this.set(0, true);
    }
  }

  private set(fit: number, tooSmall: boolean): void {
    this.fit.set(Math.round(fit * 1000) / 1000);
    this.tooSmall.set(tooSmall);
  }
}

/** Alto que ocupa el contenido del panel, con sus márgenes, aunque tenga scroll. */
function contentHeight(panel: HTMLElement): number {
  const top = panel.getBoundingClientRect().top - panel.scrollTop;
  let bottom = 0;
  for (const child of Array.from(panel.children)) {
    bottom = Math.max(bottom, child.getBoundingClientRect().bottom - top);
  }
  return Math.ceil(bottom + parseFloat(getComputedStyle(panel).paddingBottom || '0'));
}
