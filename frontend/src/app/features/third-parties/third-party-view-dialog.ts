import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideBuilding2,
  LucideCircleCheck,
  LucideCircleX,
  LucidePencil,
  LucidePower,
  LucideX,
} from '@lucide/angular';
import { formatPerson } from '../../shared/format/person';
import { formatTaxId } from '../../shared/format/tax-id';
import { Modal } from '../../shared/modal/modal';
import { ThirdPartiesService, ThirdParty, phoneHref } from './third-parties.service';

/**
 * Modal «Ver tercero»: sus datos, el contacto (el propio o el de la persona
 * vinculada) y las notas. Desde acá se puede pasar a editarlo.
 */
@Component({
  selector: 'app-third-party-view-dialog',
  imports: [Modal, LucideCircleCheck, LucideCircleX, LucidePencil, LucidePower, LucideX],
  template: `
    <app-modal title="Ver tercero" [icon]="icon" (closed)="closed.emit()">
      @switch (status()) {
        @case ('loading') {
          <div role="status" class="flex items-center justify-center gap-2 py-8 text-sm text-neutral-500">
            <span
              class="inline-block size-3.5 animate-spin rounded-full border-2 border-neutral-300 border-t-neutral-900"
              aria-hidden="true"
            ></span>
            Cargando el tercero…
          </div>
        }
        @case ('error') {
          <div
            role="alert"
            class="flex gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-danger"
          >
            <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
            <span>No pudimos cargar el tercero. Cerrá y volvé a intentar en unos minutos.</span>
          </div>
        }
        @default {
          @if (thirdParty(); as tp) {
            <dl class="grid grid-cols-[168px_minmax(0,1fr)] items-baseline gap-x-4 gap-y-3">
              <dt class="data-label whitespace-nowrap">Razón social</dt>
              <dd class="text-sm text-pretty">{{ tp.legalName }}</dd>
              <dt class="data-label whitespace-nowrap">CUIT</dt>
              @if (tp.taxId) {
                <dd class="text-sm">{{ formatTaxId(tp.taxId) }}</dd>
              } @else {
                <dd class="text-sm text-neutral-500">Sin CUIT</dd>
              }
              <dt class="data-label whitespace-nowrap">Estado</dt>
              <dd>
                @if (tp.isActive) {
                  <span
                    class="inline-flex items-center gap-1 rounded-md border border-success-border bg-success-bg px-2 py-0.5 text-xs font-semibold text-success"
                  >
                    <svg lucideCircleCheck [size]="14" aria-hidden="true"></svg>
                    Activo
                  </span>
                } @else {
                  <span
                    class="inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600"
                  >
                    <svg lucidePower [size]="14" aria-hidden="true"></svg>
                    Inactivo
                  </span>
                }
              </dd>
            </dl>

            <section class="flex flex-col gap-3 border-t pt-4" aria-labelledby="tpv-contact">
              <h4 id="tpv-contact" class="subsection-title">Contacto</h4>
              @if (tp.person || contact().length > 0) {
                <dl class="grid grid-cols-[168px_minmax(0,1fr)] items-baseline gap-x-4 gap-y-3">
                  @if (tp.person; as person) {
                    <dt class="data-label whitespace-nowrap">Persona</dt>
                    <dd class="flex flex-col gap-1">
                      <span class="text-sm font-semibold">{{ formatPerson(person) }}</span>
                      <span class="help-text text-pretty">
                        Los datos de contacto se toman de la ficha de la persona.
                      </span>
                    </dd>
                  }
                  @for (row of contact(); track row.label) {
                    <dt class="data-label whitespace-nowrap">{{ row.label }}</dt>
                    <dd class="text-sm text-pretty">
                      @if (row.href) {
                        <a
                          class="text-neutral-900 underline-offset-2 hover:underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
                          [href]="row.href"
                          >{{ row.value }}</a
                        >
                      } @else {
                        {{ row.value }}
                      }
                    </dd>
                  }
                </dl>
              } @else {
                <p class="text-sm text-neutral-500">Sin datos de contacto</p>
              }
            </section>

            @if (tp.notes) {
              <section class="flex flex-col gap-3 border-t pt-4" aria-labelledby="tpv-notes">
                <h4 id="tpv-notes" class="subsection-title">Notas</h4>
                <p class="text-sm text-pretty whitespace-pre-line">{{ tp.notes }}</p>
              </section>
            }
          }
        }
      }

      <ng-container modal-footer>
        <button
          type="button"
          class="inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border bg-white px-4 text-sm font-semibold whitespace-nowrap hover:bg-neutral-100"
          (click)="closed.emit()"
        >
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          Cerrar
        </button>
        @if (canEdit() && thirdParty(); as tp) {
          <button
            type="button"
            class="inline-flex h-10 cursor-pointer items-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white hover:bg-neutral-700"
            (click)="edit.emit(tp)"
          >
            <svg lucidePencil [size]="16" aria-hidden="true"></svg>
            Editar
          </button>
        }
      </ng-container>
    </app-modal>
  `,
})
export class ThirdPartyViewDialog implements OnInit {
  private readonly api = inject(ThirdPartiesService);

  readonly thirdPartyId = input.required<number>();
  readonly canEdit = input(false);

  readonly edit = output<ThirdParty>();
  readonly closed = output<void>();

  protected readonly icon = LucideBuilding2;
  protected readonly formatTaxId = formatTaxId;
  protected readonly formatPerson = formatPerson;

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly thirdParty = signal<ThirdParty | null>(null);

  /** El contacto que se muestra: el de la persona si está vinculado; si no, el propio. Solo lo que hay. */
  protected readonly contact = computed(() => {
    const tp = this.thirdParty();
    if (!tp) {
      return [];
    }
    const source = tp.person ?? tp;
    const rows: { label: string; value: string; href: string | null }[] = [];
    if (source.email) {
      rows.push({ label: 'Email', value: source.email, href: `mailto:${source.email}` });
    }
    if (source.phone) {
      rows.push({ label: 'Teléfono', value: source.phone, href: phoneHref(source.phone) });
    }
    if (source.address) {
      rows.push({ label: 'Dirección', value: source.address, href: null });
    }
    return rows;
  });

  ngOnInit(): void {
    void this.load();
  }

  private async load(): Promise<void> {
    try {
      this.thirdParty.set(await this.api.get(this.thirdPartyId()));
      this.status.set('ready');
    } catch {
      this.status.set('error');
    }
  }
}
