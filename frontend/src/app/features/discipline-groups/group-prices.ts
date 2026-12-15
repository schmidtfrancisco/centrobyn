import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideCircleDollarSign,
  LucideDynamicIcon,
  LucideListPlus,
  LucideLoaderCircle,
  LucideReceipt,
  LucideRotateCcw,
  type LucideIcon,
} from '@lucide/angular';
import { formatMoney } from '../../shared/format/money';
import {
  BillableConcept,
  BillableConceptsService,
} from '../billable-concepts/billable-concepts.service';

interface PriceTable {
  id: string;
  title: string;
  icon: LucideIcon;
  concepts: BillableConcept[];
}

/**
 * Precios vigentes de un grupo (US-22): el concepto por defecto y las tarifas
 * por categoría y, aparte, los conceptos adicionales. Los inactivos no se ven.
 */
@Component({
  selector: 'app-group-prices',
  imports: [LucideCircleDollarSign, LucideDynamicIcon, LucideLoaderCircle, LucideRotateCcw],
  host: { class: 'grid flex-none grid-cols-2 items-start gap-6' },
  template: `
    @let focusRing =
      'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';
    @for (table of tables(); track table.id) {
      <section [attr.aria-labelledby]="table.id" class="flex min-w-0 flex-col gap-3">
        <div class="flex items-center justify-between gap-4">
          <h2 [id]="table.id" class="subsection-title flex min-h-5 items-center gap-2">
            <svg [lucideIcon]="table.icon" [size]="16" aria-hidden="true"></svg>
            {{ table.title }}
          </h2>
          @if ($first) {
            <button
              type="button"
              [class]="
                'inline-flex cursor-pointer items-center gap-1.5 text-sm font-semibold hover:underline ' +
                focusRing
              "
              (click)="manage.emit()"
            >
              <svg lucideCircleDollarSign [size]="16" aria-hidden="true"></svg>
              Ver conceptos y precios
            </button>
          }
        </div>
        @switch (status()) {
          @case ('loading') {
            <div
              role="status"
              class="flex items-center justify-center gap-2 py-8 text-sm text-neutral-500"
            >
              <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
              Cargando los precios…
            </div>
          }
          @case ('error') {
            <div role="alert" class="flex flex-col items-center gap-3 py-8 text-center">
              <p class="text-sm text-neutral-500">No pudimos cargar los precios del grupo.</p>
              <button
                type="button"
                [class]="
                  'inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold hover:border-neutral-900 hover:bg-neutral-100 ' +
                  focusRing
                "
                (click)="load()"
              >
                <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
                Reintentar
              </button>
            </div>
          }
          @case ('ready') {
            <div class="overflow-hidden rounded-lg border bg-white">
              <table class="w-full table-fixed text-sm" [attr.aria-labelledby]="table.id">
                <thead class="border-b bg-neutral-100">
                  <tr class="h-10">
                    <th scope="col" class="table-header px-3 text-left">Concepto</th>
                    <th scope="col" class="table-header w-44 px-3 text-right">Importe</th>
                  </tr>
                </thead>
                <tbody>
                  @for (concept of table.concepts; track concept.id) {
                    <tr
                      class="h-11 border-b border-neutral-100 last:border-b-0 hover:bg-neutral-100"
                    >
                      <td class="px-3 py-2 wrap-anywhere">
                        <span class="font-semibold">{{ concept.name ?? 'General' }}</span>
                        @if (concept.category && concept.category.name !== concept.name) {
                          <span class="text-neutral-500"> · {{ concept.category.name }}</span>
                        }
                      </td>
                      <td class="px-3 text-right whitespace-nowrap">
                        @if (concept.currentPrice === null) {
                          <span class="font-semibold text-danger">Sin precio cargado</span>
                        } @else {
                          {{ formatMoney(concept.currentPrice) }}
                        }
                      </td>
                    </tr>
                  } @empty {
                    <tr class="h-11">
                      <td colspan="2" class="px-3 text-neutral-500">Sin conceptos activos</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        }
      </section>
    }
  `,
})
export class GroupPrices implements OnInit {
  private readonly api = inject(BillableConceptsService);

  readonly groupId = input.required<number>();
  /** Los conceptos y precios se administran en su modal, que abre la ficha. */
  readonly manage = output<void>();

  protected readonly formatMoney = formatMoney;
  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  private readonly concepts = signal<BillableConcept[]>([]);

  /** La de adicionales aparece solo si hay alguno. El servidor manda primero el por defecto. */
  protected readonly tables = computed(() => {
    const isRate = (concept: BillableConcept) => concept.isDefault || concept.category !== null;
    const rates = this.concepts().filter(isRate);
    const additional = this.concepts().filter((concept) => !isRate(concept));
    const tables: PriceTable[] = [
      { id: 'ficha-precios', title: 'Precios vigentes', icon: LucideReceipt, concepts: rates },
    ];
    if (additional.length > 0) {
      tables.push({
        id: 'ficha-adicionales',
        title: 'Conceptos adicionales',
        icon: LucideListPlus,
        concepts: additional,
      });
    }
    return tables;
  });

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.status.set('loading');
    try {
      const concepts = await this.api.ofGroup(this.groupId());
      this.concepts.set(concepts.filter((concept) => concept.isActive));
      this.status.set('ready');
    } catch {
      this.status.set('error');
    }
  }
}
