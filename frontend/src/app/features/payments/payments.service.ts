import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { FinancialAccountType } from '../financial-accounts/financial-accounts.service';

/** Medio de pago (`GET /api/payment-methods`), activo o no. */
export interface PaymentMethod {
  id: number;
  code: string | null;
  name: string;
  isActive: boolean;
  /** A qué tipo de cuenta puede ir; `null` si no tiene restricción. */
  financialAccountType: FinancialAccountType | null;
}

/** Cuerpo de `POST /api/payments`. El total lo calcula el servidor. */
export interface PaymentRequest {
  memberId: number;
  chargeIds: number[];
  /** `null`: sin pagador. */
  payerPersonId: number | null;
  paymentMethodId: number;
  financialAccountId: number;
  /** `AAAA-MM-DD`. */
  paidOn: string;
}

export interface PersonReference {
  id: number;
  firstName: string;
  lastName: string;
}

/** El pago registrado, con lo que lleva su recibo. */
export interface Payment {
  id: number;
  /** Con el prefijo de su serie: `S-001248`. */
  receiptNumber: string;
  paidOn: string;
  totalAmount: number;
  payer: PersonReference | null;
  paymentMethod: { id: number; name: string };
  financialAccount: { id: number; name: string };
  receivedBy: PersonReference;
  charges: { id: number; description: string; amount: number }[];
  /** El correo al que se encoló el recibo; `null` si no había ninguno. */
  emailedTo: string | null;
}

/**
 * Si un pago con ese medio puede entrar a una cuenta de ese tipo. La cartera de
 * cheques solo acepta medios de su tipo: uno sin restricción tampoco entra.
 */
export function acceptsAccount(method: PaymentMethod, type: FinancialAccountType): boolean {
  return method.financialAccountType === null
    ? type !== 'CHECKS'
    : method.financialAccountType === type;
}

/** Cliente de los cobros (US-51). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class PaymentsService {
  private readonly http = inject(HttpClient);

  methods(): Promise<PaymentMethod[]> {
    return firstValueFrom(this.http.get<PaymentMethod[]>('/api/payment-methods'));
  }

  register(request: PaymentRequest): Promise<Payment> {
    return firstValueFrom(this.http.post<Payment>('/api/payments', request));
  }
}
