import { NgTemplateOutlet } from '@angular/common';
import {
  AfterViewInit,
  Component,
  ElementRef,
  computed,
  input,
  output,
  viewChild,
} from '@angular/core';
import { formatDate } from '../../shared/format/date';
import { formatMoney } from '../../shared/format/money';
import { moneyInWords } from '../../shared/format/money-words';
import { formatMemberNumber, formatPerson } from '../../shared/format/person';
import { Payment } from './payments.service';

/** Un renglón del recibo: el concepto y su período, por separado. */
export interface ReceiptLine {
  id: number;
  concept: string;
  period: string;
  amount: number;
}

/**
 * El recibo de un pago recién registrado (US-51), con su cheque si lo hubo
 * (US-59): se ve en pantalla y se imprime en A4, original y duplicado en la misma
 * hoja. No lleva íconos. Buscarlo y
 * reimprimirlo es de la US-53.
 */
@Component({
  selector: 'app-payment-receipt',
  imports: [NgTemplateOutlet],
  host: { class: 'flex flex-1 flex-col items-center py-10 print:block print:py-0' },
  template: `
    @let button =
      'inline-flex h-10 cursor-pointer items-center justify-center rounded-md px-6 text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-neutral-900';

    <div class="flex w-120 flex-col gap-6 print:hidden">
      <article
        aria-labelledby="receipt-title"
        class="flex flex-col gap-6 rounded-lg border bg-white p-10"
      >
        <div class="flex flex-col items-center gap-2">
          <img src="logo.png" alt="Escudo Centro Blanco y Negro" class="block size-10" />
          <div class="text-13 font-semibold">Centro Blanco y Negro</div>
        </div>
        <div class="flex flex-col items-center gap-1.5 text-center">
          <h1
            #title
            id="receipt-title"
            tabindex="-1"
            class="text-2xl font-semibold tracking-title outline-none"
          >
            Recibo N° {{ payment().receiptNumber }}
          </h1>
          <div class="text-13 text-neutral-500">{{ formatDate(payment().paidOn) }}</div>
          <div class="text-xs text-neutral-500">Recibo oficial. No es válido como factura.</div>
          @if (payment().payer; as payer) {
            <div class="text-sm text-neutral-700">A nombre de: {{ formatPerson(payer) }}</div>
          }
        </div>
        <ng-container [ngTemplateOutlet]="body" />
      </article>

      <div class="flex flex-col items-center gap-4">
        <div role="status" class="text-center text-xs text-neutral-500">{{ emailNote() }}</div>
        <div class="flex items-center justify-center gap-3">
          <button
            type="button"
            [class]="
              button +
              ' border border-neutral-300 bg-white hover:border-neutral-900 hover:bg-neutral-100'
            "
            (click)="print()"
          >
            Imprimir
          </button>
          <button
            type="button"
            [class]="button + ' bg-neutral-900 text-white hover:bg-neutral-700'"
            (click)="another.emit()"
          >
            Registrar otro cobro
          </button>
        </div>
      </div>
    </div>

    <!-- Lo que sale en papel. -->
    <div data-testid="printed-receipt" aria-hidden="true" class="hidden print:block">
      @for (copy of copies; track copy) {
        <div
          class="flex break-inside-avoid flex-col gap-3 py-5 first:border-b first:border-dashed first:border-neutral-400 first:pt-0"
        >
          <div class="flex items-start justify-between gap-8 border-b pb-3">
            <div class="flex flex-col gap-1">
              <div class="flex items-center gap-3">
                <img src="logo.png" alt="" class="block size-10" />
                <div class="text-13 font-semibold">Centro Blanco y Negro</div>
              </div>
              <div class="text-xl font-semibold">Recibo N° {{ payment().receiptNumber }}</div>
              <div class="text-13">{{ formatDate(payment().paidOn) }}</div>
              <div class="text-xs">Recibo oficial. No es válido como factura.</div>
              @if (payment().payer; as payer) {
                <div class="text-sm">A nombre de: {{ formatPerson(payer) }}</div>
              }
            </div>
            <div class="text-sm font-semibold">{{ copy }}</div>
          </div>
          <ng-container [ngTemplateOutlet]="body" />
          <div class="mt-8 flex justify-end gap-8 text-center text-xs">
            <div class="w-40 border-t border-neutral-900 pt-1">Firma</div>
            <div class="w-40 border-t border-neutral-900 pt-1">Aclaración</div>
          </div>
        </div>
      }
    </div>

    <ng-template #body>
      <div class="flex flex-col gap-2 print:gap-1">
        <div class="subsection-title">{{ memberLabel() }}</div>
        @for (line of lines(); track line.id) {
          <div class="grid grid-cols-[minmax(0,1fr)_72px_96px] items-baseline gap-x-4 text-sm">
            <span class="min-w-0 wrap-anywhere text-neutral-700">{{ line.concept }}</span>
            <span class="text-neutral-700">{{ line.period }}</span>
            <span class="text-right tabular-nums">{{ formatMoney(line.amount) }}</span>
          </div>
        }
      </div>
      <div class="flex flex-col gap-2 border-t pt-4 text-right print:gap-1 print:pt-2">
        <div class="flex items-baseline justify-end gap-3">
          <span class="text-sm font-semibold">Total:</span>
          <span class="text-xl font-semibold">{{ formatMoney(payment().totalAmount) }}</span>
        </div>
        <div class="text-sm text-neutral-700">{{ inWords() }}</div>
        <div class="text-sm text-neutral-700">
          Medio de pago: {{ payment().paymentMethod.name }}
        </div>
      </div>
      @if (payment().check; as check) {
        <div data-testid="receipt-check" class="overflow-hidden rounded-md border">
          <div
            class="subsection-title grid grid-cols-[minmax(0,1fr)_110px] gap-3 border-b bg-neutral-50 px-3 py-2 print:py-1"
          >
            <div>N° de cheque y banco</div>
            <div class="text-right">Importe</div>
          </div>
          <div
            class="grid grid-cols-[minmax(0,1fr)_110px] gap-3 px-3 py-3 text-sm tabular-nums print:py-1"
          >
            <div class="min-w-0 wrap-anywhere text-neutral-700">
              N° {{ check.number }} · {{ check.bank }}
            </div>
            <div class="text-right">{{ formatMoney(check.amount) }}</div>
          </div>
        </div>
      }
      <div class="text-xs text-neutral-500">
        Cobrado por: {{ formatPerson(payment().receivedBy) }}
      </div>
    </ng-template>
  `,
})
export class PaymentReceipt implements AfterViewInit {
  private readonly title = viewChild.required<ElementRef<HTMLElement>>('title');

  readonly payment = input.required<Payment>();
  readonly member = input.required<{
    firstName: string;
    lastName: string;
    memberNumber: number;
  }>();
  readonly lines = input.required<ReceiptLine[]>();
  readonly another = output<void>();

  protected readonly copies = ['Original', 'Duplicado'];
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPerson = formatPerson;

  protected readonly memberLabel = computed(
    () => `${formatPerson(this.member())} · ${formatMemberNumber(this.member().memberNumber)}`,
  );
  protected readonly inWords = computed(
    () => `Son pesos ${moneyInWords(this.payment().totalAmount)}.`,
  );
  protected readonly emailNote = computed(() => {
    const address = this.payment().emailedTo;
    return address
      ? `Recibo enviado por correo a ${address}`
      : 'Sin correo registrado: no se pudo enviar el recibo.';
  });

  /** La pantalla cambió entera: el foco va al recibo. */
  ngAfterViewInit(): void {
    this.title().nativeElement.focus();
  }

  protected print(): void {
    window.print();
  }
}
