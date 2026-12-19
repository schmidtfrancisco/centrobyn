import { Component, OnInit, computed, input, output, signal } from '@angular/core';
import { LucideCheck, LucidePlus, LucideTriangleAlert, LucideX } from '@lucide/angular';
import { DateField } from '../../shared/date-field/date-field';
import { FieldError } from '../../shared/field-error/field-error';
import { daysBetween, formatDate, parseDate, todayIso } from '../../shared/format/date';
import { formatAmount, parseMoney } from '../../shared/format/money';
import { formatTaxId, isValidTaxId, taxIdDigits } from '../../shared/format/tax-id';
import { OptionSelect, SelectOption } from '../club-settings/option-select';
import { BANKS } from './banks';
import { CheckRequest } from './payments.service';

/** Pasados estos días de la fecha de pago, está vencido; si faltan más, es muy diferido. */
const LIMIT_DAYS = 30;
const DATE_LENGTH = 'DD/MM/AAAA'.length;

type CheckField = 'number' | 'bank' | 'amount' | 'issueDate' | 'dueDate' | 'issuerTaxId';

/**
 * Los datos de un cheque (US-59). Solo se puede agregar si están los
 * obligatorios y son válidos; uno muy diferido se advierte y se agrega igual. El
 * error de un campo se muestra recién al salir de él. Que el importe cierre con
 * el total y que no esté repetido lo verifica el servidor al confirmar.
 */
@Component({
  selector: 'app-check-form',
  imports: [
    DateField,
    FieldError,
    OptionSelect,
    LucideCheck,
    LucidePlus,
    LucideTriangleAlert,
    LucideX,
  ],
  templateUrl: './check-form.html',
  host: { class: 'flex flex-col gap-4' },
})
export class CheckForm implements OnInit {
  /** El que se está reemplazando: se parte de sus datos. */
  readonly initial = input<CheckRequest | null>(null);
  readonly added = output<CheckRequest>();
  readonly cancelled = output<void>();

  private readonly today = todayIso();
  protected readonly bankOptions: SelectOption[] = BANKS.map((label, id) => ({ id, label }));

  // ---- Campos ------------------------------------------------------------

  protected readonly number = signal('');
  protected readonly bankId = signal<number | null>(null);
  protected readonly amount = signal('');
  protected readonly issueDate = signal('');
  protected readonly dueDate = signal('');
  protected readonly issuerName = signal('');
  protected readonly issuerTaxId = signal('');
  protected readonly isElectronic = signal(false);
  private readonly touched = signal<ReadonlySet<CheckField>>(new Set());

  // ---- Qué está mal, se muestre o no ---------------------------------------

  private readonly parsedAmount = computed(() => parseMoney(this.amount()));
  private readonly parsedIssueDate = computed(() => parseDate(this.issueDate()));
  private readonly parsedDueDate = computed(() => parseDate(this.dueDate()));
  /** Días desde hoy hasta la fecha de pago; negativos si ya pasó. */
  private readonly daysToDue = computed(() => {
    const due = this.parsedDueDate();
    return due === null || due === 'invalid' ? null : daysBetween(this.today, due);
  });

  private readonly problems = computed<Record<CheckField, string | null>>(() => ({
    number: this.number().trim() ? null : 'Ingresá el número del cheque.',
    bank: this.bankId() === null ? 'Elegí el banco.' : null,
    amount: this.amountProblem(),
    issueDate: this.dateProblem(this.parsedIssueDate(), 'Ingresá la fecha de emisión.'),
    dueDate: this.dueDateProblem(),
    issuerTaxId: isValidTaxId(this.issuerTaxId()) ? null : 'El CUIT tiene que tener 11 dígitos.',
  }));

  protected readonly numberError = computed(() => this.shown('number'));
  protected readonly bankError = computed(() => this.shown('bank'));
  protected readonly amountError = computed(() => this.shown('amount'));
  protected readonly taxIdError = computed(() => this.shown('issuerTaxId'));
  // Una fecha completa no espera a que se salga del campo: puede venir del calendario.
  protected readonly issueDateError = computed(() =>
    this.shown('issueDate', this.issueDate().length === DATE_LENGTH),
  );
  protected readonly dueDateError = computed(() =>
    this.shown('dueDate', this.dueDate().length === DATE_LENGTH),
  );

  /** A cuántos días está la fecha de pago si es muy diferido; si no, `null`. */
  protected readonly deferredDays = computed(() => {
    const days = this.daysToDue();
    return days !== null && days > LIMIT_DAYS && this.problems().dueDate === null ? days : null;
  });

  /** El cheque cargado, o `null` mientras no se pueda agregar. */
  protected readonly check = computed<CheckRequest | null>(() => {
    const bankId = this.bankId();
    const amount = this.parsedAmount();
    const issueDate = this.parsedIssueDate();
    const dueDate = this.parsedDueDate();
    if (
      Object.values(this.problems()).some((problem) => problem !== null) ||
      bankId === null ||
      amount === null ||
      amount === 'invalid' ||
      issueDate === null ||
      dueDate === null
    ) {
      return null;
    }
    return {
      number: this.number().trim(),
      bank: BANKS[bankId],
      amount,
      issueDate,
      dueDate,
      isElectronic: this.isElectronic(),
      issuerName: this.issuerName().trim() || null,
      issuerTaxId: taxIdDigits(this.issuerTaxId()) || null,
    };
  });

  ngOnInit(): void {
    const check = this.initial();
    if (check) {
      this.number.set(check.number);
      this.bankId.set(BANKS.indexOf(check.bank));
      this.amount.set(formatAmount(check.amount));
      this.issueDate.set(formatDate(check.issueDate));
      this.dueDate.set(formatDate(check.dueDate));
      this.issuerName.set(check.issuerName ?? '');
      this.issuerTaxId.set(check.issuerTaxId ? formatTaxId(check.issuerTaxId) : '');
      this.isElectronic.set(check.isElectronic);
    }
  }

  protected touch(field: CheckField): void {
    this.touched.update((touched) => new Set(touched).add(field));
  }

  protected leaveAmount(): void {
    this.touch('amount');
    const amount = this.parsedAmount();
    if (amount !== null && amount !== 'invalid') {
      this.amount.set(formatAmount(amount));
    }
  }

  /** Pasar del texto a su calendario no es salir del campo. */
  protected leaveDate(field: 'issueDate' | 'dueDate', event: FocusEvent): void {
    if (!(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node | null)) {
      this.touch(field);
    }
  }

  protected leaveTaxId(): void {
    this.touch('issuerTaxId');
    this.issuerTaxId.set(formatTaxId(this.issuerTaxId()));
  }

  protected add(): void {
    const check = this.check();
    if (check) {
      this.added.emit(check);
    }
  }

  private shown(field: CheckField, complete = false): string | null {
    return complete || this.touched().has(field) ? this.problems()[field] : null;
  }

  private amountProblem(): string | null {
    const amount = this.parsedAmount();
    if (amount === null) {
      return 'Ingresá el importe.';
    }
    if (amount === 'invalid') {
      return 'Ingresá un importe válido. Ej.: 19.900 o 19.900,50.';
    }
    return amount > 0 ? null : 'El importe tiene que ser mayor a cero.';
  }

  private dateProblem(date: string | null, missing: string): string | null {
    if (date === null) {
      return missing;
    }
    return date === 'invalid' ? 'Ingresá una fecha válida (DD/MM/AAAA).' : null;
  }

  private dueDateProblem(): string | null {
    const due = this.parsedDueDate();
    const issue = this.parsedIssueDate();
    const problem = this.dateProblem(due, 'Ingresá la fecha de pago.');
    if (problem || due === null) {
      return problem;
    }
    if (issue !== null && issue !== 'invalid' && due < issue) {
      return `La fecha de pago no puede ser anterior a la de emisión (${formatDate(issue)}).`;
    }
    return (this.daysToDue() ?? 0) < -LIMIT_DAYS
      ? 'El cheque está vencido: la fecha de pago es de hace más de 30 días.'
      : null;
  }
}
