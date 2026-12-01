import { Component } from '@angular/core';
import { UnderConstruction } from '../../shared/under-construction/under-construction';

/** Fecha larga en castellano: "Lunes 30 de noviembre de 2026". */
function longDate(date: Date): string {
  const text = new Intl.DateTimeFormat('es-AR', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  })
    .format(date)
    .replace(',', '');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/**
 * Página principal. Por ahora solo el encabezado; el contenido del panel se
 * define en otra historia.
 */
@Component({
  selector: 'app-panel',
  imports: [UnderConstruction],
  host: { class: 'flex flex-1 flex-col gap-6' },
  template: `
    <div class="flex flex-col gap-1 border-b pb-6">
      <h1 class="text-3xl font-semibold tracking-[-0.01em]">Panel</h1>
      <div class="text-xs text-neutral-500">{{ today }}</div>
    </div>

    <app-under-construction
      message="Estamos armando el panel de inicio. Mientras tanto, usá el menú de la izquierda para entrar a cada sección."
    />
  `,
})
export class Panel {
  protected readonly today = longDate(new Date());
}
