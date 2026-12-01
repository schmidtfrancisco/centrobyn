import {
  Component,
  ElementRef,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import {
  LucideCheck,
  LucideChevronDown,
  LucideCircleX,
  LucideListTree,
  LucideLock,
  LucidePencil,
  LucidePlus,
  LucideSave,
  LucideSearch,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { Modal } from '../../shared/modal/modal';
import { buildTree, flatten, suggestNumberCode } from './account-tree';
import { ACCOUNT_TYPE_LABELS, Account, AccountType, AccountsService } from './accounts.service';

/** Cuenta que ya tiene el número o el código, según el 409 de la API. */
interface Duplicate {
  numberCode: string;
  name: string;
}

/**
 * Modal «Nueva cuenta» y «Editar cuenta». En la edición, número, código y
 * cuenta madre se muestran pero no se pueden cambiar.
 */
@Component({
  selector: 'app-account-form-dialog',
  imports: [
    Modal,
    LucideCheck,
    LucideChevronDown,
    LucideCircleX,
    LucideLock,
    LucidePlus,
    LucideSave,
    LucideSearch,
    LucideX,
  ],
  templateUrl: './account-form-dialog.html',
  host: { '(document:mousedown)': 'onDocumentMouseDown($event)' },
})
export class AccountFormDialog implements OnInit {
  private readonly api = inject(AccountsService);

  /** Todo el plan: para elegir la madre, sugerir el número y describir la cuenta. */
  readonly accounts = input.required<Account[]>();
  /** Cuenta a editar; sin ella, es un alta. */
  readonly account = input<Account | null>(null);
  /** Madre ya elegida al abrir el alta (acción «Agregar subcuenta»). */
  readonly initialParentId = input<number | null>(null);

  readonly saved = output<Account>();
  readonly closed = output<void>();

  protected readonly typeOptions = Object.entries(ACCOUNT_TYPE_LABELS) as [AccountType, string][];
  protected readonly typeLabels = ACCOUNT_TYPE_LABELS;
  protected readonly icons = { create: LucideListTree, edit: LucidePencil };

  private readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');
  private readonly picker = viewChild<ElementRef<HTMLElement>>('picker');

  // ---- Campos ------------------------------------------------------------

  /** `undefined`: todavía no se eligió madre (queda en el primer nivel). `null`: se eligió «Ninguna». */
  protected readonly parentId = signal<number | null | undefined>(undefined);
  protected readonly numberCode = signal('');
  /** El número lo escribió la persona: ya no se pisa con la sugerencia. */
  private numberTouched = false;
  protected readonly code = signal('');
  protected readonly name = signal('');
  protected readonly accountType = signal<AccountType | null>(null);
  protected readonly isPostable = signal(true);

  // ---- Estado ------------------------------------------------------------

  protected readonly saving = signal(false);
  protected readonly numberDuplicate = signal<Duplicate | null>(null);
  protected readonly codeDuplicate = signal<Duplicate | null>(null);
  protected readonly missing = signal<string[]>([]);
  protected readonly failed = signal(false);

  protected readonly isEdit = computed(() => this.account() !== null);

  protected readonly parent = computed(() => {
    const id = this.isEdit() ? this.account()!.parentId : this.parentId();
    return id == null ? null : (this.accounts().find((a) => a.id === id) ?? null);
  });

  protected readonly canSubmit = computed(() => {
    if (this.saving() || !this.name().trim()) {
      return false;
    }
    if (!this.isEdit()) {
      return this.numberCode().trim() !== '';
    }
    const account = this.account()!;
    return (
      this.name().trim() !== account.name ||
      this.accountType() !== account.accountType ||
      this.isPostable() !== account.isPostable
    );
  });

  // ---- Selector de cuenta madre -----------------------------------------

  protected readonly pickerOpen = signal(false);
  protected readonly search = signal('');
  protected readonly activeIndex = signal(0);

  /** Opciones del selector: «Ninguna» y el árbol entero, filtrado por número o nombre. */
  protected readonly parentOptions = computed(() => {
    const term = this.search().trim().toLowerCase();
    const rows = flatten(buildTree(this.accounts())).filter(
      (node) =>
        !term ||
        node.account.numberCode.toLowerCase().includes(term) ||
        node.account.name.toLowerCase().includes(term),
    );
    return [
      ...(term ? [] : [{ id: null, depth: 0, account: null }]),
      ...rows.map((node) => ({ id: node.account.id, depth: node.depth, account: node.account })),
    ] as { id: number | null; depth: number; account: Account | null }[];
  });

  ngOnInit(): void {
    const account = this.account();
    if (account) {
      this.numberCode.set(account.numberCode);
      this.code.set(account.code ?? '');
      this.name.set(account.name);
      this.accountType.set(account.accountType);
      this.isPostable.set(account.isPostable);
    } else if (this.initialParentId() !== null) {
      this.chooseParent(this.initialParentId());
    }
  }

  // ---- Acciones ----------------------------------------------------------

  protected togglePicker(): void {
    if (this.pickerOpen()) {
      this.closePicker();
      return;
    }
    this.search.set('');
    const selected = this.parentOptions().findIndex((o) => o.id === (this.parentId() ?? null));
    this.activeIndex.set(Math.max(selected, 0));
    this.pickerOpen.set(true);
    setTimeout(() => this.searchInput()?.nativeElement.focus());
  }

  protected closePicker(): void {
    this.pickerOpen.set(false);
  }

  /** Un clic fuera del selector lo cierra. */
  protected onDocumentMouseDown(event: MouseEvent): void {
    const picker = this.picker()?.nativeElement;
    if (this.pickerOpen() && picker && !picker.contains(event.target as Node)) {
      this.closePicker();
    }
  }

  protected onSearch(value: string): void {
    this.search.set(value);
    this.activeIndex.set(0);
  }

  protected onPickerKey(event: KeyboardEvent): void {
    const options = this.parentOptions();
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.activeIndex.update((i) => Math.min(i + 1, options.length - 1));
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.activeIndex.update((i) => Math.max(i - 1, 0));
    } else if (event.key === 'Enter') {
      event.preventDefault();
      const option = options[this.activeIndex()];
      if (option) {
        this.chooseParent(option.id);
      }
    } else if (event.key === 'Escape') {
      // Cierra solo el selector, no el modal.
      event.stopPropagation();
      this.closePicker();
    }
  }

  protected chooseParent(id: number | null): void {
    this.parentId.set(id);
    this.closePicker();
    if (!this.numberTouched) {
      const parent = id === null ? null : (this.accounts().find((a) => a.id === id) ?? null);
      const siblings = this.accounts().filter((a) => a.parentId === id);
      const used = new Set(this.accounts().map((a) => a.numberCode));
      this.numberCode.set(suggestNumberCode(parent, siblings, used));
      this.numberDuplicate.set(null);
    }
  }

  protected onNumber(value: string): void {
    this.numberTouched = value.trim() !== '';
    this.numberCode.set(value);
    this.numberDuplicate.set(null);
    this.clearMissing('numberCode');
  }

  protected onCode(value: string): void {
    this.code.set(value);
    this.codeDuplicate.set(null);
  }

  protected onName(value: string): void {
    this.name.set(value);
    this.clearMissing('name');
  }

  protected onType(value: string): void {
    this.accountType.set(value ? (value as AccountType) : null);
  }

  protected togglePostable(): void {
    this.isPostable.update((v) => !v);
  }

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    if (!this.canSubmit()) {
      return;
    }
    this.saving.set(true);
    this.failed.set(false);
    try {
      const account = this.account();
      const saved = account
        ? await this.api.update(account.id, {
            name: this.name().trim(),
            accountType: this.accountType(),
            isPostable: this.isPostable(),
          })
        : await this.api.create({
            parentId: this.parentId() ?? null,
            numberCode: this.numberCode().trim(),
            code: this.code().trim() || null,
            name: this.name().trim(),
            accountType: this.accountType(),
            isPostable: this.isPostable(),
          });
      this.saved.emit(saved);
    } catch (error) {
      this.showError(error);
    } finally {
      this.saving.set(false);
    }
  }

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const duplicate = problem?.details?.['account'] as Duplicate | undefined;
    if (problem?.code === 'DUPLICATE_NUMBER_CODE' && duplicate) {
      this.numberDuplicate.set(duplicate);
    } else if (problem?.code === 'DUPLICATE_CODE' && duplicate) {
      this.codeDuplicate.set(duplicate);
    } else if (problem?.code === 'VALIDATION_ERROR') {
      const fields = (problem.details?.['fields'] as string[] | undefined) ?? [];
      this.missing.set(fields);
      if (!fields.some((f) => f === 'numberCode' || f === 'name')) {
        this.failed.set(true);
      }
    } else {
      this.failed.set(true);
    }
  }

  private clearMissing(field: string): void {
    this.missing.update((fields) => fields.filter((f) => f !== field));
  }
}
