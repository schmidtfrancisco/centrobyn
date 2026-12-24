import { NgTemplateOutlet } from '@angular/common';
import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideArrowLeft,
  LucideArrowRight,
  LucideCircleX,
  LucideClipboardX,
  LucideInfo,
  LucideLoaderCircle,
  LucideTriangleAlert,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { DateField } from '../../shared/date-field/date-field';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { FieldError } from '../../shared/field-error/field-error';
import { formatDate, parseDate, todayIso } from '../../shared/format/date';
import { formatPerson, memberNumberDigits } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import {
  DisciplineGroup,
  DisciplineGroupsService,
  EndGroupEnrollmentsResult,
  GroupEnrollment,
} from './discipline-groups.service';
import { ScheduledEnrollmentEndBadge } from './scheduled-enrollment-end-badge';

type RejectedEnrollment = Pick<GroupEnrollment, 'id' | 'member'> &
  Partial<Pick<GroupEnrollment, 'endedOn' | 'enrolledOn'>>;

@Component({
  selector: 'app-group-enrollment-end-dialog',
  imports: [
    DateField,
    DisciplineIcon,
    FieldError,
    Modal,
    NgTemplateOutlet,
    ScheduledEnrollmentEndBadge,
    LucideArrowLeft,
    LucideArrowRight,
    LucideCircleX,
    LucideClipboardX,
    LucideInfo,
    LucideLoaderCircle,
    LucideTriangleAlert,
    LucideX,
  ],
  templateUrl: './group-enrollment-end-dialog.html',
})
export class GroupEnrollmentEndDialog implements OnInit {
  private readonly api = inject(DisciplineGroupsService);

  readonly group = input.required<DisciplineGroup>();
  readonly ended = output<EndGroupEnrollmentsResult>();
  readonly activeCount = output<number>();
  readonly closed = output<void>();

  protected readonly icon = LucideClipboardX;
  protected readonly formatDate = formatDate;
  protected readonly formatPerson = formatPerson;
  protected readonly memberNumberDigits = memberNumberDigits;

  protected readonly status = signal<'loading' | 'ready' | 'error'>('loading');
  protected readonly rows = signal<GroupEnrollment[]>([]);
  protected readonly selectedIds = signal<ReadonlySet<number>>(new Set());
  protected readonly selected = computed(() =>
    this.rows().filter(({ id }) => this.selectedIds().has(id)),
  );
  protected readonly allSelected = computed(
    () => this.rows().length > 0 && this.selectedIds().size === this.rows().length,
  );
  protected readonly groupName = computed(
    () => `${this.group().discipline.name} · ${this.group().name}`,
  );
  protected readonly date = signal(formatDate(todayIso()));
  protected readonly dateError = signal<string | null>(null);
  protected readonly confirmationDate = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly failure = signal<{
    message: string;
    rows: RejectedEnrollment[];
    action?: 'edit' | 'reopen';
  } | null>(null);

  protected readonly scheduledNotice = computed(() => {
    const date = parseDate(this.date());
    if (!date || date === 'invalid' || date <= todayIso()) {
      return null;
    }
    const lastActive = new Date(date);
    lastActive.setUTCDate(lastActive.getUTCDate() - 1);
    return `Baja programada. Siguen inscriptos y cuentan en el cupo hasta el ${formatDate(lastActive.toISOString().slice(0, 10))}.`;
  });

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.status.set('loading');
    try {
      const rows = await this.api.listEnrollments(this.group().id, false);
      this.rows.set(rows);
      this.selectedIds.set(new Set(rows.map(({ id }) => id)));
      this.status.set('ready');
      this.activeCount.emit(rows.length);
    } catch {
      this.status.set('error');
    }
  }

  protected selectAll(checked: boolean): void {
    this.selectedIds.set(new Set(checked ? this.rows().map(({ id }) => id) : []));
  }

  protected select(id: number, checked: boolean): void {
    const selected = new Set(this.selectedIds());
    if (checked) {
      selected.add(id);
    } else {
      selected.delete(id);
    }
    this.selectedIds.set(selected);
  }

  protected editDate(date: string): void {
    this.date.set(date);
    this.dateError.set(null);
  }

  protected preview(): void {
    if (this.selectedIds().size === 0) {
      return;
    }
    const date = parseDate(this.date());
    if (!date || date === 'invalid') {
      this.dateError.set(
        date ? 'Ingresá una fecha válida (DD/MM/AAAA).' : 'Ingresá la fecha de cierre.',
      );
      return;
    }
    this.confirmationDate.set(date);
  }

  protected back(): void {
    this.failure.set(null);
    this.confirmationDate.set(null);
  }

  protected async confirm(): Promise<void> {
    const endedOn = this.confirmationDate();
    if (!endedOn || this.saving() || this.failure()?.action) {
      return;
    }
    this.failure.set(null);
    this.saving.set(true);
    try {
      const result = await this.api.endEnrollments(this.group().id, {
        endedOn,
        enrollmentIds: [...this.selectedIds()],
      });
      this.ended.emit(result);
    } catch (error) {
      const problem = asProblem(error);
      const details = problem?.details?.['enrollments'];
      const rows = Array.isArray(details) ? (details as RejectedEnrollment[]) : [];
      switch (problem?.code) {
        case 'END_BEFORE_ENROLLMENT':
          this.failure.set({
            message: 'La fecha de cierre es anterior a la inscripción de estos socios.',
            rows,
            action: 'edit',
          });
          break;
        case 'ENROLLMENT_ALREADY_ENDED':
          this.failure.set({
            message:
              'Estas inscripciones se cerraron mientras tanto. Volvé a abrir el cierre en bloque.',
            rows,
            action: 'reopen',
          });
          break;
        default:
          this.failure.set({
            message: problem?.title ?? 'No pudimos cerrar las inscripciones. Intentá de nuevo.',
            rows: [],
          });
      }
    } finally {
      this.saving.set(false);
    }
  }

  protected close(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }
}
