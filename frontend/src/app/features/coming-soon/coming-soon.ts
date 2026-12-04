import { Component, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { LucidePlus } from '@lucide/angular';
import { UnderConstruction } from '../../shared/under-construction/under-construction';

/** Acción principal que ya existe aunque la pantalla no (por ejemplo, «Nuevo socio» en el padrón). */
export interface ComingSoonAction {
  label: string;
  path: string;
}

/**
 * Lugar provisorio de cada opción del menú hasta que se haga su pantalla.
 * El título sale del `data.label` de la ruta y la acción, si hay, de `data.action`.
 */
@Component({
  selector: 'app-coming-soon',
  imports: [RouterLink, UnderConstruction, LucidePlus],
  host: { class: 'flex flex-1 flex-col gap-6' },
  template: `
    <div class="flex items-center justify-between gap-6 border-b pb-6">
      <h1 class="text-3xl font-semibold tracking-[-0.01em]">{{ label }}</h1>
      @if (action; as action) {
        <a
          [routerLink]="action.path"
          class="inline-flex h-10 items-center justify-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white hover:bg-neutral-700"
        >
          <svg lucidePlus [size]="16" aria-hidden="true"></svg>
          {{ action.label }}
        </a>
      }
    </div>

    <app-under-construction message="Esta sección todavía no está disponible." />
  `,
})
export class ComingSoon {
  private readonly data = inject(ActivatedRoute).snapshot.data;
  protected readonly label: string = this.data['label'];
  protected readonly action: ComingSoonAction | null = this.data['action'] ?? null;
}
