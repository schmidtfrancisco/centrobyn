import { NgTemplateOutlet } from '@angular/common';
import { Component, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import {
  LucideBanknote,
  LucideCalendar,
  LucideCalendarClock,
  LucideCalendarDays,
  LucideChevronRight,
  LucideCircleCheck,
  LucideClipboardList,
  LucideDynamicIcon,
  LucideGraduationCap,
  LucideInfo,
  LucideLandmark,
  LucideLink,
  LucideLoaderCircle,
  LucidePencil,
  LucidePlus,
  LucidePower,
  LucideRotateCcw,
  LucideSearchX,
  LucideSettings2,
  LucideShieldX,
  LucideTriangleAlert,
  LucideTrophy,
  LucideUsers,
  LucideVenusAndMars,
  type LucideIcon,
} from '@lucide/angular';
import { problemCode } from '../../core/api/api-problem';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { ACTION_CLASSES } from '../../shared/profile/action-tone';
import { UnderConstruction } from '../../shared/under-construction/under-construction';
import { GroupCollectionsTab } from '../collections/group-collections';
import { EnrollmentFormDialog } from '../enrollments/enrollment-form-dialog';
import { formatAgeRange } from '../member-categories/age-range';
import { DisciplineGroupFormDialog } from './discipline-group-form-dialog';
import {
  DisciplineGroup,
  DisciplineGroupsService,
  EndGroupEnrollmentsResult,
} from './discipline-groups.service';
import { GroupActionDialog } from './group-action-dialog';
import { GroupDialogId, groupActions, isCurrent } from './group-actions';
import { GroupEnrollmentEndDialog } from './group-enrollment-end-dialog';
import { GroupEnrollments } from './group-enrollments';
import { GENDERS, MONTHS } from './group-options';
import { GroupPrices } from './group-prices';
import { GroupStatusDialog } from './group-status-dialog';

type Tab = 'data' | 'schedules' | 'teachers' | 'enrollments' | 'collections' | 'actions';

/** Cuántos inscriptos vigentes tiene el grupo y, si tiene cupo, cómo está contra él. */
interface Occupancy {
  text: string;
  /** `null`: sin cupo declarado, no hay contra qué comparar. */
  limit: { percent: number; legend: string; state: 'free' | 'full' | 'exceeded' } | null;
}

const count = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;

function occupancyOf({ activeEnrollments: enrolled, capacity }: DisciplineGroup): Occupancy {
  if (capacity === null) {
    return { text: count(enrolled, 'inscripto', 'inscriptos'), limit: null };
  }
  const text = `${enrolled} / ${capacity}`;
  const percent = Math.min(100, (enrolled / capacity) * 100);
  const free = capacity - enrolled;
  if (free < 0) {
    return { text, limit: { percent, legend: `Excedido por ${-free}`, state: 'exceeded' } };
  }
  if (free === 0) {
    return { text, limit: { percent, legend: 'Cupo completo', state: 'full' } };
  }
  const legend = count(free, 'lugar libre', 'lugares libres');
  return { text, limit: { percent, legend, state: 'free' } };
}

/**
 * Ficha del grupo (US-22): sus datos, sus precios, su ocupación, sus cobros
 * (US-103) y el acceso a todo lo que se puede hacer con él. Es de solo lectura;
 * «Editar» abre el modal de la US-19 e «Inscribir», el de la US-29. El contenido
 * de las otras solapas, el resto del resumen y las demás acciones son de otras
 * historias: acá tienen su lugar.
 */
@Component({
  selector: 'app-group-profile',
  imports: [
    NgTemplateOutlet,
    DisciplineGroupFormDialog,
    DisciplineIcon,
    EnrollmentFormDialog,
    GroupActionDialog,
    GroupCollectionsTab,
    GroupEnrollmentEndDialog,
    GroupEnrollments,
    GroupPrices,
    GroupStatusDialog,
    UnderConstruction,
    LucideCalendar,
    LucideCalendarClock,
    LucideChevronRight,
    LucideCircleCheck,
    LucideClipboardList,
    LucideDynamicIcon,
    LucideGraduationCap,
    LucideLandmark,
    LucideLink,
    LucideLoaderCircle,
    LucidePencil,
    LucidePlus,
    LucidePower,
    LucideRotateCcw,
    LucideSearchX,
    LucideShieldX,
    LucideTriangleAlert,
    LucideUsers,
  ],
  templateUrl: './group-profile.html',
  // El alto mínimo deja lugar al contenido en ventanas bajas: ahí scrollea la página.
  // En pantallas bajas el encabezado está siempre achicado y alcanza con menos.
  host: { class: 'flex min-h-[560px] flex-1 flex-col gap-4 short:min-h-[400px]' },
})
export class GroupProfilePage {
  private readonly api = inject(DisciplineGroupsService);
  private readonly panel = viewChild<ElementRef<HTMLElement>>('panel');
  private readonly enrollments = viewChild(GroupEnrollments);

  protected readonly status = signal<'loading' | 'ready' | 'error' | 'not-found' | 'forbidden'>(
    'loading',
  );
  protected readonly group = signal<DisciplineGroup | null>(null);
  protected readonly tab = signal<Tab>('data');
  protected readonly dialog = signal<GroupDialogId | null>(null);
  protected readonly enrollmentNotice = signal<string | null>(null);
  protected readonly statusNotice = signal<string | null>(null);

  private groupId = '';
  private lastLoad = 0;

  protected readonly actionClasses = ACTION_CLASSES;

  /** Los horarios (US-24) y el profesor titular (US-27) son de otras historias. */
  protected readonly pendingSummary: { label: string; icon: LucideIcon }[] = [
    { label: 'Horarios', icon: LucideCalendarClock },
    { label: 'Profesor titular', icon: LucideGraduationCap },
  ];

  protected readonly tabs: { id: Tab; label: string; icon: LucideIcon }[] = [
    { id: 'data', label: 'Datos', icon: LucideInfo },
    { id: 'schedules', label: 'Horarios', icon: LucideCalendarClock },
    { id: 'teachers', label: 'Profesores', icon: LucideGraduationCap },
    { id: 'enrollments', label: 'Inscripciones', icon: LucideClipboardList },
    { id: 'collections', label: 'Cobros', icon: LucideBanknote },
    { id: 'actions', label: 'Acciones', icon: LucideSettings2 },
  ];

  /** En Datos el encabezado va siempre achicado, para que entren los precios. */

  protected readonly current = computed(() => {
    const group = this.group();
    return group !== null && isCurrent(group);
  });

  /** Los datos del encabezado; sin `value`, se muestra `empty`. */
  protected readonly facts = computed(() => {
    const group = this.group();
    if (!group) {
      return [];
    }
    return [
      { label: 'Disciplina', icon: LucideTrophy, value: group.discipline.name, empty: '' },
      {
        label: 'Edades',
        icon: LucideCalendarDays,
        value: formatAgeRange(group),
        empty: 'Sin límite',
      },
      {
        label: 'Género',
        icon: LucideVenusAndMars,
        value: GENDERS.find((gender) => gender.value === group.gender)?.label ?? null,
        empty: 'Sin definir',
      },
    ];
  });

  /** Sin meses cargados, el grupo se cobra los doce. */
  protected readonly months = computed(() => {
    const billed = this.group()?.billingMonths ?? [];
    return MONTHS.map((month) => ({
      ...month,
      billed: billed.length === 0 || billed.includes(month.value),
    }));
  });

  protected readonly occupancy = computed(() => {
    const group = this.group();
    return group && occupancyOf(group);
  });

  protected readonly actions = computed(() => {
    const group = this.group();
    return group ? groupActions(group) : [];
  });

  constructor() {
    effect((onCleanup) => {
      if (this.statusNotice()) {
        const timeout = setTimeout(() => this.statusNotice.set(null), 5000);
        onCleanup(() => clearTimeout(timeout));
      }
    });

    inject(ActivatedRoute)
      .paramMap.pipe(takeUntilDestroyed())
      .subscribe((params) => {
        this.groupId = params.get('id') ?? '';
        this.tab.set('data');
        this.dialog.set(null);
        this.enrollmentNotice.set(null);
        this.statusNotice.set(null);
        void this.load();
      });
  }

  protected async load(): Promise<void> {
    const load = ++this.lastLoad;
    this.status.set('loading');
    this.group.set(null);
    try {
      const group = await this.api.get(this.groupId);
      if (load === this.lastLoad) {
        this.group.set(group);
        this.status.set('ready');
      }
    } catch (error) {
      if (load === this.lastLoad) {
        this.status.set(this.failure(error));
      }
    }
  }

  private failure(error: unknown): 'error' | 'not-found' | 'forbidden' {
    switch (problemCode(error)) {
      case 'GROUP_NOT_FOUND':
      // La dirección no tiene un número de ficha válido (`/grupos/abc`).
      case 'VALIDATION_ERROR':
        return 'not-found';
      case 'FORBIDDEN':
        return 'forbidden';
      default:
        return 'error';
    }
  }

  /** El total de la solapa Inscripciones y la ocupación son el mismo número: el último que llegó. */
  protected updateOccupancy(activeEnrollments: number): void {
    this.group.update((group) => group && { ...group, activeEnrollments });
  }

  protected enrollmentsEnded({ count: total, enrollments }: EndGroupEnrollmentsResult): void {
    const notice = enrollments.some((enrollment) => enrollment.isActive)
      ? count(
          total,
          'inscripción quedó con baja programada.',
          'inscripciones quedaron con baja programada.',
        )
      : total === 1
        ? 'Se cerró 1 inscripción.'
        : `Se cerraron ${total} inscripciones.`;
    this.enrollmentNotice.set(notice);
    this.dialog.set(null);
    this.selectTab('enrollments');
  }

  /** Se inscribió a alguien (US-29): cambian la ocupación y, si está a la vista, el listado. */
  protected async enrolled(): Promise<void> {
    void this.enrollments()?.load();
    const load = this.lastLoad;
    try {
      const { activeEnrollments } = await this.api.get(this.groupId);
      if (load === this.lastLoad) {
        this.updateOccupancy(activeEnrollments);
      }
    } catch {
      // La inscripción ya se guardó: la ocupación queda como estaba hasta la próxima carga.
    }
  }

  /** La edición devuelve la ficha actualizada. */
  protected updated(group: DisciplineGroup): void {
    this.group.set(group);
    this.dialog.set(null);
  }

  protected statusChanged(group: DisciplineGroup): void {
    this.updated(group);
    this.statusNotice.set(group.isActive ? 'Grupo reactivado.' : 'Grupo desactivado.');
  }

  protected selectTab(tab: Tab): void {
    this.tab.set(tab);
    const panel = this.panel()?.nativeElement;
    if (panel) {
      panel.scrollTop = 0;
    }
  }
}
