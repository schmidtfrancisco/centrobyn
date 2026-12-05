import { Component, OnDestroy, OnInit, computed, inject, input, output, signal } from '@angular/core';
import {
  LucideBuilding2,
  LucideCircleX,
  LucideLock,
  LucidePencil,
  LucidePlus,
  LucideSave,
  LucideSearch,
  LucideSearchX,
  LucideTriangleAlert,
  LucideUnlink,
  LucideX,
} from '@lucide/angular';
import { asProblem } from '../../core/api/api-problem';
import { formatDocument, formatPerson } from '../../shared/format/person';
import { formatTaxId, isValidTaxId, taxIdDigits } from '../../shared/format/tax-id';
import { Modal } from '../../shared/modal/modal';
import { MembersService, PersonResult } from '../members/members.service';
import { personMeta } from '../members/person-meta';
import {
  LinkedPerson,
  ThirdPartiesService,
  ThirdParty,
  ThirdPartyRequest,
} from './third-parties.service';

/** Espera después de la última tecla antes de buscar personas. */
export const PERSON_SEARCH_DELAY_MS = 250;

/** El otro tercero que ya tiene el CUIT o la persona, según el 409 de la API. */
interface OtherThirdParty {
  id: number;
  legalName: string;
}

type TaxIdError = { kind: 'invalid' } | { kind: 'duplicate'; thirdParty: OtherThirdParty };

/**
 * Modal «Nuevo tercero» y «Editar tercero». El tercero se puede vincular a una
 * persona registrada: entonces su contacto es el de la persona, no se carga
 * acá, y el contacto propio que tuviera se borra al confirmar.
 */
@Component({
  selector: 'app-third-party-form-dialog',
  imports: [
    Modal,
    LucideCircleX,
    LucideLock,
    LucidePlus,
    LucideSave,
    LucideSearch,
    LucideSearchX,
    LucideTriangleAlert,
    LucideUnlink,
    LucideX,
  ],
  templateUrl: './third-party-form-dialog.html',
})
export class ThirdPartyFormDialog implements OnInit, OnDestroy {
  private readonly api = inject(ThirdPartiesService);
  private readonly peopleApi = inject(MembersService);

  /** Tercero a editar; sin él, es un alta. Si no llega `thirdParty`, se pide con este id. */
  readonly thirdPartyId = input<number | null>(null);
  /** El tercero ya cargado (por ejemplo, desde «Ver tercero»). */
  readonly thirdParty = input<ThirdParty | null>(null);

  readonly saved = output<ThirdParty>();
  readonly closed = output<void>();

  protected readonly icons = { create: LucideBuilding2, edit: LucidePencil };
  protected readonly formatPerson = formatPerson;

  // ---- Campos ------------------------------------------------------------

  protected readonly legalName = signal('');
  protected readonly taxId = signal('');
  protected readonly email = signal('');
  protected readonly phone = signal('');
  protected readonly address = signal('');
  protected readonly notes = signal('');
  /** El toggle «Vincular a una persona registrada». */
  protected readonly linking = signal(false);
  protected readonly person = signal<LinkedPerson | null>(null);

  protected readonly legalNameTouched = signal(false);

  // ---- Estado ------------------------------------------------------------

  /** El tercero a editar, tal como está guardado. */
  private readonly original = signal<ThirdParty | null>(null);
  protected readonly loadStatus = signal<'loading' | 'ready' | 'error'>('ready');
  protected readonly saving = signal(false);
  protected readonly failed = signal(false);
  protected readonly taxIdError = signal<TaxIdError | null>(null);
  protected readonly personConflict = signal<OtherThirdParty | null>(null);

  protected readonly isEdit = computed(() => this.thirdPartyId() !== null || this.thirdParty() !== null);

  protected readonly legalNameMissing = computed(
    () => this.legalNameTouched() && !this.legalName().trim(),
  );

  /** Hay contacto propio cargado: al vincular, se reemplaza por el de la persona. */
  protected readonly hasOwnContact = computed(
    () => !!(this.email().trim() || this.phone().trim() || this.address().trim()),
  );

  private readonly request = computed<ThirdPartyRequest>(() => {
    const linked = this.linking() ? this.person() : null;
    return {
      legalName: this.legalName().trim(),
      taxId: taxIdDigits(this.taxId()) || null,
      personId: linked?.id ?? null,
      email: linked ? null : this.email().trim() || null,
      phone: linked ? null : this.phone().trim() || null,
      address: linked ? null : this.address().trim() || null,
      notes: this.notes().trim() || null,
    };
  });

  private readonly changed = computed(() => {
    const original = this.original();
    if (!original) {
      return true;
    }
    const r = this.request();
    return (
      r.legalName !== original.legalName ||
      r.taxId !== original.taxId ||
      r.personId !== (original.person?.id ?? null) ||
      r.email !== original.email ||
      r.phone !== original.phone ||
      r.address !== original.address ||
      r.notes !== original.notes
    );
  });

  protected readonly canSubmit = computed(
    () =>
      this.loadStatus() === 'ready' &&
      !this.saving() &&
      this.legalName().trim() !== '' &&
      this.taxIdError() === null &&
      this.personConflict() === null &&
      (!this.linking() || this.person() !== null) &&
      this.changed(),
  );

  // ---- Buscador de personas ----------------------------------------------

  protected readonly personQuery = signal('');
  protected readonly personResults = signal<PersonResult[]>([]);
  protected readonly personStatus = signal<'idle' | 'loading' | 'ready' | 'error'>('idle');
  private timer: ReturnType<typeof setTimeout> | null = null;
  private lastSearch = 0;

  ngOnInit(): void {
    const given = this.thirdParty();
    const id = this.thirdPartyId();
    if (given) {
      this.fill(given);
    } else if (id !== null) {
      this.loadStatus.set('loading');
      void this.load(id);
    }
  }

  private async load(id: number): Promise<void> {
    try {
      this.fill(await this.api.get(id));
      this.loadStatus.set('ready');
    } catch {
      this.loadStatus.set('error');
    }
  }

  private fill(tp: ThirdParty): void {
    this.original.set(tp);
    this.legalName.set(tp.legalName);
    this.taxId.set(tp.taxId ? formatTaxId(tp.taxId) : '');
    this.email.set(tp.email ?? '');
    this.phone.set(tp.phone ?? '');
    this.address.set(tp.address ?? '');
    this.notes.set(tp.notes ?? '');
    this.linking.set(tp.person !== null);
    this.person.set(tp.person);
  }

  // ---- Edición de campos -------------------------------------------------

  protected onTaxId(value: string): void {
    this.taxId.set(value);
    this.taxIdError.set(null);
  }

  /** Al salir del campo, un CUIT inválido se marca y uno válido se muestra con guiones. */
  protected onTaxIdBlur(): void {
    if (!isValidTaxId(this.taxId())) {
      this.taxIdError.set({ kind: 'invalid' });
    } else if (this.taxId().trim()) {
      this.taxId.set(formatTaxId(this.taxId()));
    }
  }

  protected toggleLinking(): void {
    if (this.linking()) {
      this.unlink();
    } else {
      this.linking.set(true);
    }
  }

  /**
   * Quitar el vínculo deja el tercero sin persona y con el contacto vacío,
   * para cargarlo. Si todavía no se había elegido a nadie, lo cargado queda.
   */
  protected unlink(): void {
    if (this.person()) {
      this.email.set('');
      this.phone.set('');
      this.address.set('');
    }
    this.person.set(null);
    this.personConflict.set(null);
    this.linking.set(false);
    this.resetPersonSearch();
  }

  /** La persona ya vinculada a otro tercero no se puede elegir. */
  protected linkedElsewhere(result: PersonResult): OtherThirdParty | null {
    const own = this.original()?.id ?? null;
    return result.thirdParty && result.thirdParty.id !== own ? result.thirdParty : null;
  }

  protected personMeta(result: PersonResult): string {
    return personMeta(result);
  }

  protected document(person: LinkedPerson): string | null {
    return person.documentNumber ? formatDocument(person.documentType, person.documentNumber) : null;
  }

  protected choosePerson(result: PersonResult): void {
    if (this.linkedElsewhere(result)) {
      return;
    }
    this.person.set({
      id: result.id,
      firstName: result.firstName,
      lastName: result.lastName,
      documentType: result.documentType,
      documentNumber: result.documentNumber,
      email: result.email,
      phone: result.phone,
      address: result.address,
    });
    this.personConflict.set(null);
    this.resetPersonSearch();
  }

  protected onPersonQuery(value: string): void {
    this.personQuery.set(value);
    if (this.timer) {
      clearTimeout(this.timer);
    }
    const text = value.trim();
    if (!text) {
      this.lastSearch++;
      this.personStatus.set('idle');
      this.personResults.set([]);
      return;
    }
    this.personStatus.set('loading');
    this.timer = setTimeout(() => void this.searchPeople(text), PERSON_SEARCH_DELAY_MS);
  }

  private async searchPeople(text: string): Promise<void> {
    const id = ++this.lastSearch;
    try {
      const results = await this.peopleApi.searchPeople(text);
      if (id === this.lastSearch) {
        this.personResults.set(results);
        this.personStatus.set('ready');
      }
    } catch {
      if (id === this.lastSearch) {
        this.personStatus.set('error');
      }
    }
  }

  private resetPersonSearch(): void {
    if (this.timer) {
      clearTimeout(this.timer);
      this.timer = null;
    }
    this.lastSearch++;
    this.personQuery.set('');
    this.personResults.set([]);
    this.personStatus.set('idle');
  }

  // ---- Confirmar ---------------------------------------------------------

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    this.legalNameTouched.set(true);
    if (!isValidTaxId(this.taxId())) {
      this.taxIdError.set({ kind: 'invalid' });
    }
    if (!this.canSubmit()) {
      return;
    }
    this.saving.set(true);
    this.failed.set(false);
    try {
      const original = this.original();
      const id = original?.id ?? this.thirdPartyId();
      const saved =
        id !== null
          ? await this.api.update(id, this.request())
          : await this.api.create(this.request());
      this.saved.emit(saved);
    } catch (error) {
      this.showError(error);
    } finally {
      this.saving.set(false);
    }
  }

  private showError(error: unknown): void {
    const problem = asProblem(error);
    const details = problem?.details ?? {};
    switch (problem?.code) {
      case 'DUPLICATE_TAX_ID':
        this.taxIdError.set({
          kind: 'duplicate',
          thirdParty: details['thirdParty'] as OtherThirdParty,
        });
        break;
      case 'PERSON_ALREADY_LINKED':
        this.personConflict.set(details['thirdParty'] as OtherThirdParty);
        break;
      case 'VALIDATION_ERROR': {
        // La razón social y el CUIT se marcan en su campo; cualquier otro dato, en el aviso general.
        const fields = (details['fields'] as string[] | undefined) ?? [];
        if (fields.includes('legalName')) {
          this.legalNameTouched.set(true);
        }
        if (fields.includes('taxId')) {
          this.taxIdError.set({ kind: 'invalid' });
        }
        const known = fields.filter((f) => f === 'legalName' || f === 'taxId');
        this.failed.set(fields.length === 0 || known.length < fields.length);
        break;
      }
      default:
        this.failed.set(true);
    }
  }

  ngOnDestroy(): void {
    if (this.timer) {
      clearTimeout(this.timer);
    }
  }
}
