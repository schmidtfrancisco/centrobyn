import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { UnderConstruction } from '../../shared/under-construction/under-construction';

/**
 * Lugar provisorio de cada opción del menú hasta que se haga su pantalla.
 * El título sale del `data.label` de la ruta.
 */
@Component({
  selector: 'app-coming-soon',
  imports: [UnderConstruction],
  host: { class: 'flex flex-1 flex-col gap-6 short:gap-4' },
  template: `
    <div class="flex items-center justify-between gap-6 border-b pb-6 short:pb-4">
      <h1 class="text-3xl font-semibold tracking-[-0.01em] short:text-2xl">{{ label }}</h1>
    </div>

    <app-under-construction message="Esta sección todavía no está disponible." />
  `,
})
export class ComingSoon {
  protected readonly label: string = inject(ActivatedRoute).snapshot.data['label'];
}
