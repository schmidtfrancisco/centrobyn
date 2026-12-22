import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideCircleDollarSign,
  LucideHistory,
  LucidePencil,
  LucidePlus,
  LucideTrash2,
  LucideTriangleAlert,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { formatDate, todayIso } from '../../shared/format/date';
import { formatAmount, formatMoney, parseMoney } from '../../shared/format/money';
import { Modal } from '../../shared/modal/modal';
import {
  BillableConcept,
  BillableConceptsService,
  ConceptPrice,
  ConceptPriceHistory,
} from './billable-concepts.service';

type View = 'history' | 'price' | 'edit' | 'delete';

@Component({
  selector: 'app-concept-prices-dialog',
  imports: [Modal, LucidePencil, LucidePlus, LucideTrash2, LucideTriangleAlert],
  templateUrl: './concept-prices-dialog.html',
})
export class ConceptPricesDialog implements OnInit {
  private readonly api = inject(BillableConceptsService);

  readonly concept = input.required<BillableConcept>();
  readonly initialView = input.required<'price' | 'history'>();
  readonly canManage = input.required<boolean>();
  readonly closed = output<void>();
  readonly changed = output<void>();

  protected readonly view = signal<View>('history');
  protected readonly history = signal<ConceptPriceHistory | null>(null);
  protected readonly selection = signal<ConceptPrice | null>(null);
  protected readonly loading = signal(true);
  protected readonly saving = signal(false);
  protected readonly failure = signal<string | null>(null);
  protected readonly amountError = signal<string | null>(null);
  protected readonly dateError = signal<string | null>(null);
  protected readonly amount = signal('');
  protected readonly validFrom = signal('');
  protected readonly today = signal(todayIso());

  protected readonly formatMoney = formatMoney;
  protected readonly formatDate = formatDate;
  protected readonly zeroAmount = computed(() => parseMoney(this.amount()) === 0);
  protected readonly name = computed(() => this.history()?.concept.name ?? this.concept().fullName);
  protected readonly suggestedPrice = computed(
    () => this.history()?.concept.suggestedPrice ?? null,
  );
  protected readonly canChange = computed(
    () => this.canManage() && this.history()?.concept.isActive === true,
  );
  protected readonly replacement = computed(() =>
    this.history()?.items.find(
      (item) => item.id !== this.selection()?.id && item.validFrom <= this.today(),
    ),
  );

  protected readonly titles: Record<View, string> = {
    history: 'Historial',
    price: 'Cargar precio',
    edit: 'Editar precio',
    delete: 'Eliminar precio',
  };
  protected readonly icons = {
    history: LucideHistory,
    price: LucideCircleDollarSign,
    edit: LucidePencil,
    delete: LucideTrash2,
  };

  ngOnInit(): void {
    this.view.set(this.initialView());
    this.validFrom.set(this.today());
    void this.load();
  }

  protected async load(): Promise<void> {
    this.loading.set(true);
    this.failure.set(null);
    try {
      this.history.set(await this.api.prices(this.concept().id));
      if (this.view() === 'price' && !this.history()?.concept.isActive) {
        this.failure.set('El concepto está desactivado.');
      }
    } catch (error) {
      this.history.set(null);
      this.showError(error, 'No pudimos cargar los precios.');
    } finally {
      this.loading.set(false);
    }
  }

  protected open(view: 'price' | 'edit' | 'delete', price: ConceptPrice | null = null): void {
    this.today.set(todayIso());
    this.selection.set(price);
    this.setAmount(price ? formatAmount(price.amount) : '');
    this.setDate(price?.validFrom ?? this.today());
    this.failure.set(null);
    this.view.set(view);
  }

  protected cancel(): void {
    if (this.saving()) return;
    if (this.initialView() === 'history' && this.view() !== 'history') {
      this.failure.set(null);
      this.view.set('history');
    } else {
      this.closed.emit();
    }
  }

  protected setAmount(value: string): void {
    this.amount.set(value);
    this.amountError.set(null);
  }

  protected useSuggested(price: number): void {
    this.setAmount(formatAmount(price));
  }

  protected setDate(value: string): void {
    this.validFrom.set(value);
    this.dateError.set(null);
  }

  protected async save(): Promise<void> {
    if (this.saving() || !this.canChange()) return;
    const amount = parseMoney(this.amount());
    const validFrom = this.validFrom();
    this.today.set(todayIso());
    this.amountError.set(
      typeof amount !== 'number' || amount < 0 ? 'Ingresá un importe válido de cero o más.' : null,
    );
    this.dateError.set(
      !validFrom
        ? 'Ingresá la fecha de vigencia.'
        : validFrom > this.today()
          ? 'La fecha de vigencia no puede ser posterior a hoy.'
          : null,
    );
    if (typeof amount !== 'number' || this.amountError() || this.dateError()) return;
    await this.mutate(() =>
      this.api.savePrice(this.concept().id, { amount, validFrom }, this.selection()?.id),
    );
  }

  protected async remove(): Promise<void> {
    const price = this.selection();
    if (this.saving() || !this.canChange() || !price) return;
    await this.mutate(() => this.api.deletePrice(this.concept().id, price.id));
  }

  private async mutate(operation: () => Promise<unknown>): Promise<void> {
    this.saving.set(true);
    this.failure.set(null);
    try {
      await operation();
      this.changed.emit();
      if (this.initialView() === 'history') {
        this.view.set('history');
        await this.load();
      } else {
        this.closed.emit();
      }
    } catch (error) {
      this.showError(error, 'No pudimos guardar el cambio.');
    } finally {
      this.saving.set(false);
    }
  }

  private showError(error: unknown, fallback: string): void {
    const problem = asProblem(error);
    if (problem?.code === 'DUPLICATE_PRICE_DATE') {
      const amount = problem.details?.['amount'];
      const existing = typeof amount === 'number' ? ` de ${formatMoney(amount)}` : '';
      this.dateError.set(`Ya hay un precio${existing} registrado para esa fecha.`);
      return;
    }
    if (problem?.code === 'VALIDATION_ERROR') {
      const fields = problem.details?.['fields'];
      if (Array.isArray(fields)) {
        if (fields.includes('amount'))
          this.amountError.set('Ingresá un importe válido de cero o más.');
        if (fields.includes('validFrom'))
          this.dateError.set('Ingresá una fecha válida hasta el día de hoy.');
        if (this.amountError() || this.dateError()) return;
      }
    }
    this.failure.set(problem?.title ?? `${fallback} Probá de nuevo.`);
  }
}
