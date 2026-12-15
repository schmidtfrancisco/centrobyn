import { NgTemplateOutlet } from '@angular/common';
import {
  Component,
  ElementRef,
  Injector,
  OnInit,
  afterNextRender,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import {
  LucideCircleCheck,
  LucideCircleX,
  LucideClipboardList,
  LucideLoaderCircle,
  LucideRefreshCw,
  LucideTriangleAlert,
  LucideUser,
  LucideX,
} from '@lucide/angular';
import { DateField } from '../../shared/date-field/date-field';
import { FieldError } from '../../shared/field-error/field-error';
import { ageOn, formatDate, parseDate, todayIso } from '../../shared/format/date';
import { formatMemberNumber, formatPerson } from '../../shared/format/person';
import { Modal } from '../../shared/modal/modal';
import {
  BillableConcept,
  BillableConceptsService,
} from '../billable-concepts/billable-concepts.service';
import { MemberListItem, MemberProfile, MembersService } from '../members/members.service';
import {
  FEE_UNAVAILABLE,
  FUTURE_DATE,
  ageMessage,
  groupLabel,
  priceMessage,
  rejectionOf,
  warningMessage,
} from './enrollment-messages';
import { CreatedEnrollment, EnrollmentsService } from './enrollments.service';
import { FeeSelect } from './fee-select';
import { GroupPicker } from './group-picker';
import { EnrollmentGroup, GroupSummary, isFull } from './group-summary';
import { MemberPicker } from './member-picker';

/**
 * Modal «Inscribir a un grupo» (US-29). Se abre desde la ficha del socio o
 * desde la del grupo: el dato de origen (`member` o `group`) queda fijo y se
 * elige el otro. El cupo, la edad y la falta de precio se avisan antes de
 * confirmar, sin impedirlo; si la inscripción se guarda con avisos, el modal
 * los muestra antes de cerrarse, porque algo pudo cambiar en el medio.
 */
@Component({
  selector: 'app-enrollment-form-dialog',
  imports: [
    NgTemplateOutlet,
    DateField,
    FeeSelect,
    FieldError,
    GroupPicker,
    GroupSummary,
    MemberPicker,
    Modal,
    LucideCircleCheck,
    LucideCircleX,
    LucideClipboardList,
    LucideLoaderCircle,
    LucideRefreshCw,
    LucideTriangleAlert,
    LucideUser,
    LucideX,
  ],
  templateUrl: './enrollment-form-dialog.html',
})
export class EnrollmentFormDialog implements OnInit {
  private readonly api = inject(EnrollmentsService);
  private readonly conceptsApi = inject(BillableConceptsService);
  private readonly membersApi = inject(MembersService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** El socio de la ficha desde la que se abre; sin él, hace falta `group`. */
  readonly member = input<MemberProfile | null>(null);
  /** El grupo de la ficha desde la que se abre. */
  readonly group = input<EnrollmentGroup | null>(null);

  /** La inscripción se guardó. Con avisos, el modal sigue abierto para mostrarlos. */
  readonly enrolled = output<void>();
  readonly closed = output<void>();

  protected readonly icon = LucideClipboardList;
  protected readonly today = todayIso();
  protected readonly formatDate = formatDate;
  protected readonly formatMemberNumber = formatMemberNumber;
  protected readonly formatPerson = formatPerson;
  protected readonly groupLabel = groupLabel;
  protected readonly warningMessage = warningMessage;

  protected readonly chosenGroup = signal<EnrollmentGroup | null>(null);
  protected readonly chosenMember = signal<MemberListItem | null>(null);
  /** La del socio elegido, que no viene en el buscador; `null` hasta que llega o si no tiene. */
  private readonly chosenBirthDate = signal<string | null>(null);

  protected readonly feeStatus = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  protected readonly fees = signal<BillableConcept[]>([]);
  protected readonly conceptId = signal<number | null>(null);
  protected readonly date = signal(formatDate(this.today));

  protected readonly failure = signal<string | null>(null);
  /** Hasta que se vuelva a elegir no se puede confirmar: si no, quedaría sin la tarifa pedida. */
  protected readonly feeError = signal<string | null>(null);
  protected readonly dateError = signal<string | null>(null);
  protected readonly saving = signal(false);
  protected readonly result = signal<CreatedEnrollment | null>(null);

  private readonly targetGroup = computed(() => this.group() ?? this.chosenGroup());
  private readonly targetMemberId = computed(
    () => this.member()?.id ?? this.chosenMember()?.id ?? null,
  );

  protected readonly canConfirm = computed(
    () =>
      this.targetGroup() !== null &&
      this.targetMemberId() !== null &&
      !this.feeError() &&
      !this.saving(),
  );

  /** `12/12` si ya no hay lugar. */
  protected readonly capacityNotice = computed(() => {
    const group = this.targetGroup();
    return group && isFull(group) ? `${group.activeEnrollments}/${group.capacity}` : null;
  });

  /** La edad a la fecha de inscripción. Sin fecha de nacimiento no se controla. */
  protected readonly ageNotice = computed(() => {
    const group = this.targetGroup();
    const member = this.member();
    const birthDate = member ? member.person.birthDate : this.chosenBirthDate();
    const date = parseDate(this.date());
    if (!group || !birthDate || date === null || date === 'invalid') {
      return null;
    }
    const age = ageOn(birthDate, date);
    const outside =
      (group.minAge !== null && age < group.minAge) ||
      (group.maxAge !== null && age > group.maxAge);
    return outside ? ageMessage(age, group) : null;
  });

  /** Si la tarifa elegida, o la que le corresponde sin elegir, no tiene precio. */
  protected readonly priceNotice = computed(() => {
    if (this.feeStatus() !== 'ready' || this.targetMemberId() === null || this.feeError()) {
      return null;
    }
    const id = this.conceptId();
    const charged = this.fees().find((fee) => (id === null ? fee.isApplicable : fee.id === id));
    return !charged || charged.currentPrice === null ? priceMessage(charged ?? null) : null;
  });

  /** Solo vale la última carga de tarifas. */
  private lastFeeLoad = 0;

  ngOnInit(): void {
    void this.loadFees();
  }

  // ---- Elecciones ----------------------------------------------------------

  protected selectGroup(group: EnrollmentGroup): void {
    this.chosenGroup.set(group);
    this.selectionChanged();
  }

  /** Las tarifas son de cada grupo: la elegida no sirve para otro. */
  protected changeGroup(): void {
    this.chosenGroup.set(null);
    this.selectFee(null);
    this.selectionChanged();
  }

  protected selectMember(member: MemberListItem): void {
    this.chosenMember.set(member);
    this.selectionChanged();
    void this.loadBirthDate(member.id);
  }

  protected changeMember(): void {
    this.chosenMember.set(null);
    this.chosenBirthDate.set(null);
    this.selectionChanged();
  }

  /** Lo que se rechazó era de la elección anterior. */
  private selectionChanged(): void {
    this.failure.set(null);
    this.dateError.set(null);
    void this.loadFees();
  }

  protected selectFee(conceptId: number | null): void {
    this.conceptId.set(conceptId);
    this.feeError.set(null);
  }

  protected editDate(date: string): void {
    this.date.set(date);
    this.dateError.set(null);
  }

  /** Las activas del grupo; con el socio ya elegido, se sabe cuál le corresponde. */
  protected async loadFees(): Promise<void> {
    const load = ++this.lastFeeLoad;
    const group = this.targetGroup();
    if (!group) {
      this.fees.set([]);
      this.feeStatus.set('idle');
      return;
    }
    this.feeStatus.set('loading');
    try {
      const concepts = await this.conceptsApi.ofGroup(group.id, this.targetMemberId());
      if (load === this.lastFeeLoad) {
        const active = concepts.filter((concept) => concept.isActive);
        this.fees.set(active);
        this.feeStatus.set('ready');
        if (this.conceptId() !== null && !active.some((fee) => fee.id === this.conceptId())) {
          this.rejectFee(FEE_UNAVAILABLE);
        }
      }
    } catch {
      if (load === this.lastFeeLoad) {
        this.feeStatus.set('error');
      }
    }
  }

  /** Solo es para avisar la edad antes de confirmar: si falla, el aviso llega después. */
  private async loadBirthDate(memberId: number): Promise<void> {
    try {
      const profile = await this.membersApi.profile(String(memberId));
      if (this.chosenMember()?.id === memberId) {
        this.chosenBirthDate.set(profile.person.birthDate);
      }
    } catch {
      // El servidor calcula la edad igual.
    }
  }

  private rejectFee(message: string): void {
    this.conceptId.set(null);
    this.feeError.set(message);
  }

  // ---- Confirmar -------------------------------------------------------------

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    const group = this.targetGroup();
    const memberId = this.targetMemberId();
    if (!this.canConfirm() || !group || memberId === null) {
      return;
    }
    this.failure.set(null);
    const enrolledOn = this.readDate();
    if (!enrolledOn) {
      this.revealError();
      return;
    }
    this.saving.set(true);
    try {
      const created = await this.api.create({
        memberId,
        disciplineGroupId: group.id,
        enrolledOn,
        conceptId: this.conceptId(),
      });
      this.saving.set(false);
      this.enrolled.emit();
      if (created.warnings.length > 0) {
        this.result.set(created);
      } else {
        this.closed.emit();
      }
    } catch (error) {
      this.saving.set(false);
      this.reject(error);
    }
  }

  private readDate(): string | null {
    const date = parseDate(this.date());
    if (date === null) {
      this.dateError.set('Ingresá la fecha de inscripción.');
    } else if (date === 'invalid') {
      this.dateError.set('Ingresá una fecha válida (DD/MM/AAAA).');
    } else if (date > todayIso()) {
      this.dateError.set(FUTURE_DATE);
    } else {
      this.dateError.set(null);
      return date;
    }
    return null;
  }

  private reject(error: unknown): void {
    const { field, message } = rejectionOf(error);
    switch (field) {
      case 'date':
        this.dateError.set(message);
        break;
      case 'fee':
        // Las tarifas cambiaron desde que se abrió el formulario: se vuelven a pedir.
        this.rejectFee(message);
        void this.loadFees();
        break;
      case 'form':
        this.failure.set(message);
    }
    this.revealError();
  }

  /** El cuerpo del modal tiene scroll propio: el error tiene que quedar a la vista. */
  private revealError(): void {
    afterNextRender(
      () =>
        this.host.nativeElement
          .querySelector('[role="alert"], [aria-invalid="true"]')
          ?.scrollIntoView?.({ block: 'center' }),
      { injector: this.injector },
    );
  }

  protected close(): void {
    if (!this.saving()) {
      this.closed.emit();
    }
  }
}
