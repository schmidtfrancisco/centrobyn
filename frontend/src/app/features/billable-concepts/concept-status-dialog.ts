import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LucideBan, LucideCircleX, LucidePower, LucideRotateCcw, LucideX } from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { Modal } from '../../shared/modal/modal';
import {
  BillableConcept,
  BillableConceptsService,
  conceptOwner,
} from './billable-concepts.service';

/** Por qué no se puede: el texto, precedido por el nombre del concepto si hace falta. */
interface Blocked {
  concept?: string;
  text: string;
  /** Se resuelve en la configuración del club. */
  settingsLink?: boolean;
}

/**
 * Modal para desactivar un concepto activo o reactivar uno inactivo (US-79).
 * Pide confirmación; si no se puede, explica por qué y solo deja cerrar. Que es
 * el por defecto ya se sabe al abrir; lo demás lo informa el servidor.
 */
@Component({
  selector: 'app-concept-status-dialog',
  imports: [Modal, RouterLink, LucideCircleX, LucidePower, LucideRotateCcw, LucideX],
  template: `
    <app-modal size="confirm" [title]="title()" [icon]="icon()" [iconSize]="16" (closed)="close()">
      @if (blocked(); as blocked) {
        <div role="alert" class="flex flex-col items-start gap-3 text-sm">
          <p class="text-pretty wrap-anywhere">
            @if (blocked.concept) {
              <span class="font-semibold">{{ blocked.concept }}</span>
            }
            {{ blocked.text }}
          </p>
          @if (blocked.settingsLink) {
            <a routerLink="/configuracion" class="font-semibold underline underline-offset-2"
              >Ir a Configuración del club</a
            >
          }
        </div>
      } @else {
        <p class="text-sm text-pretty wrap-anywhere">
          <span class="font-semibold">{{ concept().fullName }}</span>
          {{
            deactivating()
              ? 'deja de estar disponible para emitir cargos. Los cargos ya emitidos no cambian.'
              : 'vuelve a estar disponible para emitir cargos.'
          }}
        </p>
        @if (failure(); as message) {
          <div
            role="alert"
            class="flex gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-danger"
          >
            <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
            <span>{{ message }}</span>
          </div>
        }
      }

      <ng-container modal-footer>
        <button
          type="button"
          class="inline-flex h-10 items-center gap-2 rounded-md border bg-white px-4 text-sm font-semibold whitespace-nowrap focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900 enabled:cursor-pointer enabled:hover:border-neutral-300 enabled:hover:bg-neutral-100 disabled:cursor-not-allowed disabled:opacity-50"
          [disabled]="saving()"
          (click)="close()"
        >
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          {{ blocked() ? 'Cerrar' : 'Cancelar' }}
        </button>
        @if (!blocked()) {
          @if (deactivating()) {
            <button
              type="button"
              class="inline-flex h-10 items-center gap-2 rounded-md border border-danger bg-white px-4 text-sm font-semibold whitespace-nowrap text-danger enabled:cursor-pointer enabled:hover:bg-danger-bg enabled:active:bg-danger-border disabled:cursor-not-allowed disabled:opacity-50"
              [disabled]="saving()"
              (click)="confirm()"
            >
              @if (saving()) {
                <span
                  class="inline-block size-3.5 animate-spin rounded-full border-2 border-danger/35 border-t-danger"
                  aria-hidden="true"
                ></span>
              } @else {
                <svg lucidePower [size]="16" aria-hidden="true"></svg>
              }
              Desactivar concepto
            </button>
          } @else {
            <button
              type="button"
              class="inline-flex h-10 items-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900 enabled:cursor-pointer enabled:hover:bg-neutral-700 disabled:cursor-not-allowed disabled:opacity-50"
              [disabled]="saving()"
              (click)="confirm()"
            >
              @if (saving()) {
                <span
                  class="inline-block size-3.5 animate-spin rounded-full border-2 border-white/35 border-t-white"
                  aria-hidden="true"
                ></span>
              } @else {
                <svg lucideRotateCcw [size]="16" aria-hidden="true"></svg>
              }
              Reactivar concepto
            </button>
          }
        }
      </ng-container>
    </app-modal>
  `,
})
export class ConceptStatusDialog implements OnInit {
  private readonly api = inject(BillableConceptsService);

  readonly concept = input.required<BillableConcept>();
  readonly saved = output<void>();
  readonly closed = output<void>();

  protected readonly blocked = signal<Blocked | null>(null);
  protected readonly saving = signal(false);
  protected readonly failure = signal<string | null>(null);

  protected readonly deactivating = computed(() => this.concept().isActive);

  protected readonly title = computed(() => {
    if (this.blocked()) {
      return this.deactivating() ? 'No se puede desactivar' : 'No se puede reactivar';
    }
    return this.deactivating() ? 'Desactivar concepto' : 'Reactivar concepto';
  });

  protected readonly icon = computed(() => {
    if (this.blocked()) {
      return LucideBan;
    }
    return this.deactivating() ? LucidePower : LucideRotateCcw;
  });

  ngOnInit(): void {
    if (this.concept().isActive && this.concept().isDefault) {
      this.blocked.set(this.blockedByDefault());
    }
  }

  /** Mientras se guarda no se puede cerrar: no se sabría si quedó hecho. */
  protected close(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }

  protected async confirm(): Promise<void> {
    this.saving.set(true);
    this.failure.set(null);
    try {
      const { id } = this.concept();
      await (this.deactivating() ? this.api.deactivate(id) : this.api.reactivate(id));
      this.saved.emit();
    } catch (error) {
      this.showError(error);
    } finally {
      this.saving.set(false);
    }
  }

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const reason = problem?.details?.['reason'];
    const concept = this.concept();
    const owner = conceptOwner(concept);
    switch (problem?.code) {
      case 'CANNOT_DEACTIVATE':
        this.blocked.set(
          reason === 'DEFAULT'
            ? this.blockedByDefault()
            : {
                text: 'Es el concepto de inscripción del club. Cambialo en Configuración del club.',
                settingsLink: true,
              },
        );
        break;
      case 'DUPLICATE_CATEGORY_RATE':
        this.blocked.set({
          text: `Ya hay otra tarifa activa para ${concept.category?.name} en ${owner}.`,
        });
        break;
      case 'DUPLICATE_VALUE':
        this.blocked.set({
          text: `Ya hay otro concepto activo con el agregado «${concept.name}» en ${owner}.`,
        });
        break;
      case 'GROUP_INACTIVE':
        this.blocked.set({
          text:
            reason === 'DISCIPLINE'
              ? `La disciplina ${concept.group?.discipline.name} está desactivada. Reactivala antes de reactivar los conceptos de sus grupos.`
              : `El grupo ${owner} está desactivado. Reactivalo antes de reactivar sus conceptos.`,
        });
        break;
      case 'CATEGORY_INACTIVE':
        this.blocked.set({
          text: `La categoría ${concept.category?.name} está desactivada. Reactivala antes de reactivar sus conceptos.`,
        });
        break;
      case 'CONCEPT_NOT_FOUND':
        this.failure.set('Este concepto ya no existe. Recargá la página.');
        break;
      case 'FORBIDDEN':
        this.failure.set('Solo la secretaría o un administrador pueden cambiar los conceptos.');
        break;
      default:
        this.failure.set(
          `No pudimos ${this.deactivating() ? 'desactivar' : 'reactivar'} el concepto. Probá de nuevo en unos minutos.`,
        );
    }
  }

  private blockedByDefault(): Blocked {
    const owner = this.concept().group ? 'del grupo' : 'de la categoría';
    return {
      concept: this.concept().fullName,
      text: `es el concepto por defecto ${owner}. Marcá otro como por defecto y volvé a intentar.`,
    };
  }
}
