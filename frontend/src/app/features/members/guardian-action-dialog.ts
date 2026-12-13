import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { LucideBan, LucideCircleX, LucideStar, LucideUnlink, LucideX } from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import { Guardian, GuardiansService } from './guardians.service';

/** Qué se confirma: pasar a primario o desvincular. */
export type GuardianAction = 'make-primary' | 'unlink';

/**
 * Confirmaciones de la solapa Responsables (US-9). Pasar a primario no cambia
 * los cargos ya emitidos. Desvincular borra el vínculo, no la persona: al
 * primario hay que reemplazarlo eligiendo a otro, y al único responsable no
 * se lo puede quitar.
 */
@Component({
  selector: 'app-guardian-action-dialog',
  imports: [NgTemplateOutlet, Modal, LucideCircleX, LucideStar, LucideUnlink, LucideX],
  template: `
    @if (blocked()) {
      <app-modal
        title="No se puede desvincular"
        size="confirm"
        [icon]="icons.blocked"
        [iconSize]="16"
        (closed)="closed.emit()"
      >
        <p class="text-sm text-pretty">
          <span class="font-semibold">{{ name() }}</span> es el único responsable de este socio, y
          un socio menor de edad tiene que tener al menos uno.
        </p>
        <p class="text-sm text-pretty">Para quitarlo, primero vinculá a otro responsable.</p>
        <button modal-footer type="button" [class]="secondaryButton" (click)="closed.emit()">
          <svg lucideX [size]="16" aria-hidden="true"></svg>
          Cerrar
        </button>
      </app-modal>
    } @else if (action() === 'make-primary') {
      <app-modal
        title="Pasar a primario"
        size="confirm"
        [icon]="icons.primary"
        [iconSize]="16"
        (closed)="closed.emit()"
      >
        <p class="text-sm text-pretty">
          <span class="font-semibold">{{ name() }}</span> pasa a ser el responsable primario de este
          socio{{ previousName() ? ', en lugar de ' : '.'
          }}<span class="font-semibold">{{ previousName() }}</span
          >{{ previousName() ? '.' : '' }}
        </p>
        @if (currentPrimary(); as previous) {
          <p class="text-sm text-pretty">
            Los cargos ya emitidos siguen a nombre de {{ formatPerson(previous.person) }}.
          </p>
        }
        <ng-container [ngTemplateOutlet]="failure" />
        <ng-container modal-footer>
          <button type="button" [class]="secondaryButton" (click)="closed.emit()">
            <svg lucideX [size]="16" aria-hidden="true"></svg>
            Cancelar
          </button>
          <button
            type="button"
            class="inline-flex h-10 items-center gap-2 rounded-md border border-neutral-900 bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white enabled:cursor-pointer enabled:hover:bg-neutral-700 disabled:cursor-not-allowed disabled:opacity-50"
            [disabled]="saving()"
            (click)="confirm()"
          >
            @if (saving()) {
              <span
                class="inline-block size-3.5 animate-spin rounded-full border-2 border-white/35 border-t-white"
                aria-hidden="true"
              ></span>
            } @else {
              <svg lucideStar [size]="16" aria-hidden="true"></svg>
            }
            Pasar a primario
          </button>
        </ng-container>
      </app-modal>
    } @else {
      <app-modal
        title="Desvincular responsable"
        size="confirm"
        [icon]="icons.unlink"
        [iconSize]="16"
        (closed)="closed.emit()"
      >
        <p class="text-sm text-pretty">
          <span class="font-semibold">{{ name() }}</span> deja de ser responsable de este socio. La
          persona sigue registrada en el club.
        </p>
        @if (guardian().isPrimary) {
          <p id="rg-nuevo-primario" class="text-sm text-pretty">
            Es el responsable primario. Elegí quién pasa a ser el primario:
          </p>
          <div
            role="radiogroup"
            aria-labelledby="rg-nuevo-primario"
            class="flex flex-none flex-col gap-2"
          >
            @for (other of others(); track other.id) {
              @let checked = newPrimaryId() === other.id;
              <button
                type="button"
                role="radio"
                [attr.aria-checked]="checked"
                class="flex cursor-pointer items-center gap-3 rounded-lg border bg-white px-4 py-3 text-left focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900"
                [class]="checked ? 'border-neutral-900' : 'hover:border-neutral-300'"
                (click)="newPrimaryId.set(other.id)"
              >
                <span
                  aria-hidden="true"
                  class="flex size-4 flex-none items-center justify-center rounded-full border"
                  [class]="checked ? 'border-neutral-900' : 'border-neutral-300'"
                >
                  @if (checked) {
                    <span class="size-2 rounded-full bg-neutral-900"></span>
                  }
                </span>
                <span class="flex min-w-0 flex-col gap-0.5">
                  <span class="text-sm font-semibold wrap-anywhere">{{
                    formatPerson(other.person)
                  }}</span>
                  @if (other.relationship) {
                    <span class="text-xs text-neutral-500">{{ other.relationship }}</span>
                  }
                </span>
              </button>
            }
          </div>
        }
        <ng-container [ngTemplateOutlet]="failure" />
        <ng-container modal-footer>
          <button type="button" [class]="secondaryButton" (click)="closed.emit()">
            <svg lucideX [size]="16" aria-hidden="true"></svg>
            Cancelar
          </button>
          <button
            type="button"
            class="inline-flex h-10 items-center gap-2 rounded-md border border-danger bg-white px-4 text-sm font-semibold whitespace-nowrap text-danger enabled:cursor-pointer enabled:hover:bg-danger-bg enabled:active:bg-danger-border disabled:cursor-not-allowed disabled:opacity-50"
            [disabled]="saving() || (guardian().isPrimary && newPrimaryId() === null)"
            (click)="confirm()"
          >
            @if (saving()) {
              <span
                class="inline-block size-3.5 animate-spin rounded-full border-2 border-danger/35 border-t-danger"
                aria-hidden="true"
              ></span>
            } @else {
              <svg lucideUnlink [size]="16" aria-hidden="true"></svg>
            }
            Desvincular
          </button>
        </ng-container>
      </app-modal>
    }

    <ng-template #failure>
      @if (failed(); as message) {
        <div
          role="alert"
          class="flex flex-none gap-2 rounded-lg border border-danger-border bg-danger-bg p-3 text-sm text-danger"
        >
          <svg lucideCircleX [size]="16" aria-hidden="true" class="mt-0.5 flex-none"></svg>
          <span class="text-pretty">{{ message }}</span>
        </div>
      }
    </ng-template>
  `,
})
export class GuardianActionDialog {
  private readonly api = inject(GuardiansService);

  readonly action = input.required<GuardianAction>();
  readonly memberId = input.required<number>();
  readonly guardian = input.required<Guardian>();
  /** Todos los responsables del socio, este incluido. */
  readonly guardians = input.required<Guardian[]>();
  /** El cambio se hizo: hay que volver a mostrar los responsables. */
  readonly changed = output<Guardian[] | null>();
  readonly closed = output<void>();

  protected readonly icons = { primary: LucideStar, unlink: LucideUnlink, blocked: LucideBan };
  protected readonly formatPerson = formatPerson;
  protected readonly secondaryButton =
    'inline-flex h-10 cursor-pointer items-center gap-2 rounded-md border border-neutral-300 bg-white px-4 text-sm font-semibold whitespace-nowrap hover:border-neutral-900 hover:bg-neutral-100';

  protected readonly saving = signal(false);
  protected readonly failed = signal<string | null>(null);
  /** El servidor dijo que es el único responsable. */
  private readonly lastGuardian = signal(false);
  protected readonly newPrimaryId = signal<number | null>(null);

  protected readonly name = computed(() => formatPerson(this.guardian().person));
  protected readonly others = computed(() =>
    this.guardians().filter((other) => other.id !== this.guardian().id),
  );
  protected readonly currentPrimary = computed(
    () => this.others().find((other) => other.isPrimary) ?? null,
  );
  /** El primario de hoy, si es otro; vacío si no hay. */
  protected readonly previousName = computed(() => {
    const previous = this.currentPrimary();
    return previous ? formatPerson(previous.person) : '';
  });
  /** Desvincular al único responsable no se ofrece: se explica por qué. */
  protected readonly blocked = computed(
    () => this.action() === 'unlink' && (this.others().length === 0 || this.lastGuardian()),
  );

  protected async confirm(): Promise<void> {
    this.saving.set(true);
    this.failed.set(null);
    const memberId = this.memberId();
    const id = this.guardian().id;
    try {
      if (this.action() === 'make-primary') {
        this.changed.emit(await this.api.makePrimary(memberId, id));
      } else {
        await this.api.unlink(memberId, id, this.guardian().isPrimary ? this.newPrimaryId() : null);
        this.changed.emit(null);
      }
    } catch (error) {
      this.showError(error);
    } finally {
      this.saving.set(false);
    }
  }

  private showError(error: unknown): void {
    switch (asProblem(error)?.code) {
      case 'LAST_GUARDIAN':
        this.lastGuardian.set(true);
        break;
      case 'MEMBER_NOT_MINOR':
        this.failed.set('El socio ya es mayor de edad: sus responsables no se pueden modificar.');
        break;
      case 'MEMBER_NOT_FOUND':
      case 'GUARDIAN_NOT_FOUND':
        this.failed.set('El socio o el responsable ya no existe. Cerrá y volvé a abrir la ficha.');
        break;
      case 'FORBIDDEN':
        this.failed.set('Solo secretaría y administración pueden administrar responsables.');
        break;
      default:
        this.failed.set(
          this.action() === 'make-primary'
            ? 'No pudimos cambiar el responsable primario. Probá de nuevo en unos minutos.'
            : 'No pudimos desvincular al responsable. Probá de nuevo en unos minutos.',
        );
    }
  }
}
