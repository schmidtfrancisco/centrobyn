import { NgTemplateOutlet } from '@angular/common';
import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  LucideBadgeDollarSign,
  LucideCalendar,
  LucideCircleMinus,
  LucideClipboardList,
  LucideLoaderCircle,
  LucideRotateCcw,
  LucideTrophy,
  LucideUserMinus,
  LucideUsers,
} from '@lucide/angular';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { formatDate } from '../../shared/format/date';
import { EnrollmentEndDialog } from '../enrollments/enrollment-end-dialog';
import { EnrollmentActionDialog } from './enrollment-action-dialog';
import { MemberEnrollment, MemberEnrollmentsService } from './member-enrollments.service';
import { MemberProfile } from './members.service';

/** Lo que se puede hacer con una inscripción vigente desde su fila. */
type EnrollmentAction = 'end' | 'change-fee';

/**
 * Solapa Actividades de la ficha del socio (US-31): sus inscripciones
 * vigentes y, a pedido, también las cerradas, debajo y marcadas. Inscribir va
 * en el encabezado; ir al grupo, cambiar la tarifa y dar de baja, en el menú
 * de cada una. Con el socio dado de baja queda de solo lectura.
 */
@Component({
  selector: 'app-member-activities',
  imports: [
    NgTemplateOutlet,
    RouterLink,
    DisciplineIcon,
    EnrollmentActionDialog,
    EnrollmentEndDialog,
    LucideBadgeDollarSign,
    LucideCalendar,
    LucideCircleMinus,
    LucideClipboardList,
    LucideLoaderCircle,
    LucideRotateCcw,
    LucideTrophy,
    LucideUserMinus,
    LucideUsers,
  ],
  host: {
    class: 'flex flex-none flex-col gap-3',
    '(document:click)': 'onDocumentClick($event)',
    '(document:keydown.escape)': 'closeMenu()',
  },
  template: `
    @let focusRing =
      'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';
    <div class="flex min-h-10 items-center justify-between gap-4">
      <h2 class="subsection-title flex items-center gap-2">
        <svg lucideTrophy [size]="16" aria-hidden="true"></svg>
        Actividades
      </h2>
      <div class="flex items-center gap-6">
        <label class="flex cursor-pointer items-center gap-3 text-sm whitespace-nowrap">
          Ver inscripciones cerradas
          <button
            type="button"
            role="switch"
            [attr.aria-checked]="showClosed()"
            aria-label="Ver inscripciones cerradas"
            [class]="
              'relative h-5 w-9 flex-none cursor-pointer rounded-full ' +
              focusRing +
              (showClosed() ? ' bg-neutral-900' : ' bg-neutral-300')
            "
            (click)="toggleClosed()"
          >
            <span
              class="absolute top-0.5 size-4 rounded-full bg-white transition-[left] duration-100"
              [class]="showClosed() ? 'left-[18px]' : 'left-0.5'"
            ></span>
          </button>
        </label>
        @if (canManage()) {
          <button
            type="button"
            [class]="
              'inline-flex h-10 flex-none cursor-pointer items-center justify-center gap-2 rounded-md bg-neutral-900 px-4 text-sm font-semibold whitespace-nowrap text-white hover:bg-neutral-700 ' +
              focusRing
            "
            (click)="enroll.emit()"
          >
            <svg lucideClipboardList [size]="16" aria-hidden="true"></svg>
            Inscribir a una actividad
          </button>
        }
      </div>
    </div>

    @switch (status()) {
      @case ('loading') {
        <div
          role="status"
          class="flex items-center justify-center gap-2 py-16 text-sm text-neutral-500"
        >
          <svg lucideLoaderCircle [size]="16" aria-hidden="true" class="animate-spin"></svg>
          Cargando las actividades…
        </div>
      }
      @case ('error') {
        <div role="alert" class="flex flex-col items-center gap-3 py-16 text-center">
          <p class="text-sm text-neutral-500">No pudimos cargar las actividades del socio.</p>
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
        @if (active().length === 0) {
          <div
            data-testid="no-activities"
            class="flex flex-col items-center justify-center gap-2 rounded-lg border bg-white px-6 py-12 text-center"
          >
            <span
              class="mb-1 flex size-9 items-center justify-center rounded-full bg-neutral-100 text-neutral-600"
            >
              <svg lucideTrophy [size]="20" aria-hidden="true"></svg>
            </span>
            <div class="text-base font-semibold">Sin inscripciones activas</div>
            <p class="text-sm text-neutral-500">{{ emptyHint() }}</p>
          </div>
        } @else {
          <ul aria-label="Inscripciones vigentes" class="flex flex-col gap-3">
            @for (enrollment of active(); track enrollment.id) {
              <ng-container
                [ngTemplateOutlet]="row"
                [ngTemplateOutletContext]="{ $implicit: enrollment }"
              />
            }
          </ul>
        }
        @if (showClosed()) {
          @if (closed().length === 0) {
            <p data-testid="no-closed" class="py-2 text-sm text-neutral-500">
              No tiene inscripciones cerradas.
            </p>
          } @else {
            <ul aria-label="Inscripciones cerradas" class="flex flex-col gap-3">
              @for (enrollment of closed(); track enrollment.id) {
                <ng-container
                  [ngTemplateOutlet]="row"
                  [ngTemplateOutletContext]="{ $implicit: enrollment }"
                />
              }
            </ul>
          }
        }
      }
    }

    <ng-template #row let-enrollment>
      @let group = enrollment.group;
      @let menuOpen = openMenuId() === enrollment.id;
      <li
        class="flex items-center justify-between gap-4 rounded-lg border bg-white p-6"
        [attr.aria-label]="group.name"
      >
        <div class="flex min-w-0 flex-wrap items-center gap-4">
          <app-discipline-icon
            [icon]="group.discipline.icon"
            [color]="group.discipline.colorHex"
            [size]="24"
          />
          <div
            class="text-base font-semibold wrap-anywhere"
            [class.text-neutral-500]="!enrollment.isActive"
          >
            {{ group.name }}
          </div>
          @if (!enrollment.isActive) {
            <span
              class="inline-flex items-center gap-1 rounded-md border border-neutral-200 bg-neutral-100 px-2 py-0.5 text-xs font-semibold text-neutral-600"
            >
              <svg lucideCircleMinus [size]="14" aria-hidden="true"></svg>
              Cerrada
            </span>
          }
          <span
            class="text-sm"
            [class]="enrollment.isActive ? 'text-neutral-500' : 'text-neutral-400'"
            >{{ group.discipline.name }}</span
          >
          <span
            class="inline-flex items-center gap-1.5 text-sm tabular-nums"
            [class]="enrollment.isActive ? 'text-neutral-500' : 'text-neutral-400'"
          >
            <svg lucideCalendar [size]="16" aria-hidden="true" class="flex-none"></svg>
            {{ period(enrollment) }}
          </span>
        </div>

        <div class="relative flex flex-none items-center" data-row-menu>
          <button
            type="button"
            aria-haspopup="menu"
            [attr.aria-expanded]="menuOpen"
            [attr.aria-label]="'Acciones de ' + group.name"
            [class]="
              'flex size-7 cursor-pointer items-center justify-center rounded-md border text-sm font-semibold hover:border-neutral-200 hover:bg-neutral-100 hover:text-neutral-900 ' +
              focusRing +
              (menuOpen
                ? ' border-neutral-200 bg-neutral-100 text-neutral-900'
                : ' border-transparent text-neutral-500')
            "
            (click)="toggleMenu(enrollment.id, $event)"
          >
            ···
          </button>
          @if (menuOpen) {
            <div
              role="menu"
              [attr.aria-label]="'Acciones de ' + group.name"
              class="absolute top-[calc(100%+4px)] right-0 z-30 flex w-max min-w-[240px] flex-col rounded-lg border bg-white p-1 text-left"
            >
              <a
                role="menuitem"
                [routerLink]="['/grupos', group.id]"
                [class]="menuItem + ' text-neutral-900 hover:bg-neutral-100'"
              >
                <svg lucideUsers [size]="16" aria-hidden="true" class="flex-none"></svg>
                Ir a la ficha del grupo
              </a>
              @if (enrollment.isActive && canManage()) {
                <button
                  type="button"
                  role="menuitem"
                  [class]="menuItem + ' text-neutral-900 hover:bg-neutral-100'"
                  (click)="open('change-fee', enrollment)"
                >
                  <svg lucideBadgeDollarSign [size]="16" aria-hidden="true" class="flex-none"></svg>
                  Modificar tarifa asociada
                </button>
                <div role="separator" class="my-1 h-px bg-neutral-200"></div>
                <button
                  type="button"
                  role="menuitem"
                  [class]="menuItem + ' text-danger hover:bg-danger-bg'"
                  (click)="open('end', enrollment)"
                >
                  <svg lucideUserMinus [size]="16" aria-hidden="true" class="flex-none"></svg>
                  Dar de baja la inscripción
                </button>
              }
            </div>
          }
        </div>
      </li>
    </ng-template>

    @if (dialog(); as current) {
      @if (current.action === 'end') {
        <app-enrollment-end-dialog
          [member]="member()"
          [enrollment]="current.enrollment"
          (changed)="load()"
          (closed)="dialog.set(null)"
        />
      } @else {
        <app-enrollment-action-dialog
          [member]="member()"
          [enrollment]="current.enrollment"
          (closed)="dialog.set(null)"
        />
      }
    }
  `,
})
export class MemberActivities implements OnInit {
  private readonly api = inject(MemberEnrollmentsService);

  readonly member = input.required<MemberProfile>();
  /** Inscribir es de US-29: la ficha abre su modal con el socio cargado. */
  readonly enroll = output<void>();
  /** Cuántas inscripciones vigentes tiene, cada vez que llegan: la ficha lo muestra en su resumen. */
  readonly activeCount = output<number>();

  protected readonly menuItem =
    'flex w-full cursor-pointer items-center gap-2 rounded-md px-3 py-2 text-left text-sm whitespace-nowrap focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-neutral-900';

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly enrollments = signal<MemberEnrollment[]>([]);
  protected readonly showClosed = signal(false);
  protected readonly openMenuId = signal<number | null>(null);
  protected readonly dialog = signal<{
    action: EnrollmentAction;
    enrollment: MemberEnrollment;
  } | null>(null);

  /** Un socio dado de baja no se inscribe ni cambia sus inscripciones. */
  protected readonly canManage = computed(() => this.member().status === 'ACTIVE');
  /** El backend ya las manda en orden: vigentes y cerradas, la más reciente arriba. */
  protected readonly active = computed(() => this.enrollments().filter((e) => e.isActive));
  protected readonly closed = computed(() => this.enrollments().filter((e) => !e.isActive));
  protected readonly emptyHint = computed(() =>
    this.canManage()
      ? 'Inscribí al socio a una actividad para que aparezca acá.'
      : 'No participa de ninguna actividad.',
  );

  /** Solo vale la última carga. */
  private lastLoad = 0;

  ngOnInit(): void {
    void this.load();
  }

  /** También después de una baja y, desde la ficha, después de inscribirlo. */
  async load(): Promise<void> {
    const load = ++this.lastLoad;
    // Al mostrar u ocultar las cerradas, lo que ya se ve queda hasta que llega lo nuevo.
    if (this.status() !== 'ready') {
      this.status.set('loading');
    }
    try {
      const enrollments = await this.api.list(this.member().id, this.showClosed());
      if (load === this.lastLoad) {
        this.enrollments.set(enrollments);
        this.status.set('ready');
        this.activeCount.emit(enrollments.filter((e) => e.isActive).length);
      }
    } catch {
      if (load === this.lastLoad) {
        this.enrollments.set([]);
        this.status.set('error');
      }
    }
  }

  protected toggleClosed(): void {
    this.showClosed.update((show) => !show);
    this.closeMenu();
    void this.load();
  }

  /** Vigente: desde cuándo. Cerrada: desde y hasta. */
  protected period(enrollment: MemberEnrollment): string {
    const from = formatDate(enrollment.enrolledOn);
    return enrollment.isActive || !enrollment.endedOn
      ? `Desde ${from}`
      : `${from} – ${formatDate(enrollment.endedOn)}`;
  }

  // ---- Menú de cada inscripción ------------------------------------------

  protected toggleMenu(id: number, event: Event): void {
    event.stopPropagation();
    this.openMenuId.update((open) => (open === id ? null : id));
  }

  protected closeMenu(): void {
    this.openMenuId.set(null);
  }

  /** Un clic fuera de los menús cierra el abierto. */
  protected onDocumentClick(event: MouseEvent): void {
    if (this.openMenuId() === null) {
      return;
    }
    const target = event.target as Element | null;
    if (!target?.closest('[data-row-menu]')) {
      this.closeMenu();
    }
  }

  protected open(action: EnrollmentAction, enrollment: MemberEnrollment): void {
    this.closeMenu();
    this.dialog.set({ action, enrollment });
  }
}
