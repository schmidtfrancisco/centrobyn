import { Component, OnInit, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideBanknote,
  LucideCheck,
  LucideCircleCheck,
  LucideCornerDownLeft,
  LucideDynamicIcon,
  LucideHistory,
  LucideIdCard,
  LucideInfo,
  LucideLock,
  LucidePencil,
  LucideSave,
  LucideTag,
  LucideTrash2,
  LucideTriangleAlert,
  LucideTrophy,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { DateField } from '../../shared/date-field/date-field';
import { DisciplineIcon } from '../../shared/discipline-icon/discipline-icon';
import { formatDate, parseDate, todayIso } from '../../shared/format/date';
import { formatAmount, formatMoney, parseMoney } from '../../shared/format/money';
import { MenuPlacement } from '../../shared/menu/menu-placement';
import { Modal } from '../../shared/modal/modal';
import { Discipline } from '../disciplines/disciplines.service';
import {
  BillableConcept,
  BillableConceptsService,
  ConceptPrice,
  ConceptPriceHistory,
} from './billable-concepts.service';

type View = 'history' | 'price' | 'edit' | 'delete';

@Component({
  selector: 'app-concept-prices-dialog',
  imports: [
    DateField,
    DisciplineIcon,
    MenuPlacement,
    Modal,
    LucideCheck,
    LucideCircleCheck,
    LucideCornerDownLeft,
    LucideDynamicIcon,
    LucideHistory,
    LucideInfo,
    LucideLock,
    LucidePencil,
    LucideSave,
    LucideTrash2,
    LucideTriangleAlert,
    LucideX,
  ],
  templateUrl: './concept-prices-dialog.html',
  host: {
    '(document:click)': 'closeMenuOutside($event)',
  },
})
export class ConceptPricesDialog implements OnInit {
  private readonly api = inject(BillableConceptsService);

  readonly concept = input.required<BillableConcept>();
  readonly discipline = input<Discipline>();
  readonly initialView = input.required<'price' | 'history'>();
  readonly canManage = input.required<boolean>();
  readonly closed = output<void>();
  readonly changed = output<void>();

  protected readonly view = signal<View>('history');
  protected readonly history = signal<ConceptPriceHistory | null>(null);
  protected readonly selection = signal<ConceptPrice | null>(null);
  protected readonly menuPriceId = signal<number | null>(null);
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
  protected readonly unchanged = computed(() => {
    const price = this.selection();
    return (
      price !== null &&
      parseMoney(this.amount()) === price.amount &&
      parseDate(this.validFrom(), 1) === price.validFrom
    );
  });
  protected readonly name = computed(() => this.history()?.concept.name ?? this.concept().fullName);
  protected readonly conceptDescription = computed(() => {
    const concept = this.concept();
    if (concept.chargeType === 'ACTIVITY') {
      if (concept.isDefault) return 'Concepto general del grupo';
      return concept.category ? 'Tarifa por categoría' : 'Adicional del grupo';
    }
    if (concept.chargeType === 'MEMBERSHIP') {
      return concept.isDefault ? 'Concepto general de la categoría' : 'Adicional de la categoría';
    }
    return 'Concepto esporádico';
  });
  protected readonly conceptIcons = {
    ACTIVITY: LucideTrophy,
    MEMBERSHIP: LucideIdCard,
    OTHER: LucideTag,
  };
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
    price: LucideBanknote,
    edit: LucideBanknote,
    delete: LucideTrash2,
  };

  ngOnInit(): void {
    this.view.set(this.initialView());
    this.validFrom.set(formatDate(this.today()));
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

  protected open(view: 'edit' | 'delete', price: ConceptPrice): void {
    this.today.set(todayIso());
    this.menuPriceId.set(null);
    this.selection.set(price);
    this.setAmount(formatAmount(price.amount));
    this.setDate(formatDate(price.validFrom));
    this.failure.set(null);
    this.view.set(view);
  }

  protected toggleMenu(id: number): void {
    this.menuPriceId.set(this.menuPriceId() === id ? null : id);
  }

  protected closeMenuOutside(event: MouseEvent): void {
    if (!(event.target as Element | null)?.closest('[data-price-menu]')) {
      this.menuPriceId.set(null);
    }
  }

  protected closeMenu(event: Event, trigger: HTMLButtonElement): void {
    if (this.menuPriceId() === null) return;
    event.stopPropagation();
    this.menuPriceId.set(null);
    trigger.focus();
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
    if (this.saving() || !this.canChange() || this.unchanged()) return;
    const amount = parseMoney(this.amount());
    const validFrom = parseDate(this.validFrom(), 1);
    this.today.set(todayIso());
    this.amountError.set(
      typeof amount !== 'number' || amount < 0 ? 'Ingresá un importe válido de cero o más.' : null,
    );
    this.dateError.set(
      !validFrom
        ? 'Ingresá la fecha de vigencia.'
        : validFrom === 'invalid'
          ? 'Ingresá una fecha válida.'
          : validFrom > this.today()
            ? 'La fecha de vigencia no puede ser posterior a hoy.'
            : null,
    );
    if (
      !validFrom ||
      validFrom === 'invalid' ||
      typeof amount !== 'number' ||
      this.amountError() ||
      this.dateError()
    )
      return;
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
