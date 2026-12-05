import { Component, input, model } from '@angular/core';
import { LucideChevronDown } from '@lucide/angular';
import { FieldError } from '../field-error/field-error';
import { DOCUMENT_TYPE_LABELS, DocumentType } from '../format/person';

/**
 * Datos de una persona nueva que se crea desde otra pantalla (un usuario, un
 * cobrador): nombre y apellido obligatorios, y el documento, opcional. Los
 * errores los decide quien lo usa; acá solo se muestran.
 */
@Component({
  selector: 'app-new-person-fields',
  imports: [FieldError, LucideChevronDown],
  host: { class: 'grid grid-cols-2 gap-4' },
  template: `
    <div class="flex min-w-0 flex-col gap-1.5">
      <label [for]="idPrefix() + '-nombre'" class="field-label">Nombre</label>
      <input
        #firstNameInput
        type="text"
        autocomplete="off"
        maxlength="60"
        [id]="idPrefix() + '-nombre'"
        [class]="inputClass + ' ' + border(firstNameError())"
        [value]="firstName()"
        [attr.aria-invalid]="firstNameError() ? true : null"
        [attr.aria-describedby]="firstNameError() ? idPrefix() + '-nombre-error' : null"
        (input)="firstName.set(firstNameInput.value)"
      />
      <app-field-error [errorId]="idPrefix() + '-nombre-error'" [message]="firstNameError()" />
    </div>
    <div class="flex min-w-0 flex-col gap-1.5">
      <label [for]="idPrefix() + '-apellido'" class="field-label">Apellido</label>
      <input
        #lastNameInput
        type="text"
        autocomplete="off"
        maxlength="60"
        [id]="idPrefix() + '-apellido'"
        [class]="inputClass + ' ' + border(lastNameError())"
        [value]="lastName()"
        [attr.aria-invalid]="lastNameError() ? true : null"
        [attr.aria-describedby]="lastNameError() ? idPrefix() + '-apellido-error' : null"
        (input)="lastName.set(lastNameInput.value)"
      />
      <app-field-error [errorId]="idPrefix() + '-apellido-error'" [message]="lastNameError()" />
    </div>
    <div class="flex min-w-0 flex-col gap-1.5">
      <label [for]="idPrefix() + '-tipodoc'" class="field-label">
        Tipo de documento<span class="font-normal text-neutral-500"> · opcional</span>
      </label>
      <div class="relative">
        <select
          #typeSelect
          [id]="idPrefix() + '-tipodoc'"
          class="h-10 w-full cursor-pointer appearance-none rounded-md border border-neutral-200 bg-white pr-9 pl-3 text-sm outline-none hover:border-neutral-300 focus:border-neutral-900"
          (change)="documentType.set($any(typeSelect.value))"
        >
          @for (type of documentTypes; track type[0]) {
            <option [value]="type[0]" [selected]="type[0] === documentType()">{{ type[1] }}</option>
          }
        </select>
        <svg
          lucideChevronDown
          [size]="16"
          aria-hidden="true"
          class="pointer-events-none absolute top-3 right-3 text-neutral-500"
        ></svg>
      </div>
    </div>
    <div class="flex min-w-0 flex-col gap-1.5">
      <label [for]="idPrefix() + '-numdoc'" class="field-label">
        Número<span class="font-normal text-neutral-500"> · opcional</span>
      </label>
      <input
        #numberInput
        type="text"
        autocomplete="off"
        maxlength="20"
        [id]="idPrefix() + '-numdoc'"
        [class]="inputClass + ' ' + border(documentError())"
        [value]="documentNumber()"
        [attr.aria-invalid]="documentError() ? true : null"
        [attr.aria-describedby]="documentError() ? idPrefix() + '-numdoc-error' : null"
        (input)="documentNumber.set(numberInput.value)"
      />
    </div>
    @if (documentError(); as message) {
      <div class="col-span-2">
        <app-field-error [errorId]="idPrefix() + '-numdoc-error'" [message]="message" />
      </div>
    }
  `,
})
export class NewPersonFields {
  readonly idPrefix = input.required<string>();
  readonly firstName = model('');
  readonly lastName = model('');
  readonly documentType = model<DocumentType>('DNI');
  readonly documentNumber = model('');

  readonly firstNameError = input<string | null>(null);
  readonly lastNameError = input<string | null>(null);
  readonly documentError = input<string | null>(null);

  protected readonly documentTypes = Object.entries(DOCUMENT_TYPE_LABELS) as [
    DocumentType,
    string,
  ][];
  protected readonly inputClass =
    'h-10 w-full rounded-md border bg-white px-3 text-sm outline-none';

  protected border(error: string | null): string {
    return error
      ? 'border-danger'
      : 'border-neutral-200 hover:border-neutral-300 focus:border-neutral-900';
  }
}
