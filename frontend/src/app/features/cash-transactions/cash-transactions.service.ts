import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type CashDirection = 'EXPENSE' | 'INCOME';
export type FiscalDocumentType = 'FACTURA_A' | 'FACTURA_B' | 'FACTURA_C' | 'RECIBO' | 'TICKET';

export interface CashDocument {
  type: FiscalDocumentType;
  number: string;
  date: string;
}

export interface CashTransactionRequest {
  direction: CashDirection;
  date: string;
  description: string;
  amount: number;
  resultAccountId: number;
  financialAccountId: number;
  paymentMethodId: number;
  thirdPartyId: number | null;
  thirdPartyName: string | null;
  document: CashDocument | null;
}

interface NamedReference {
  id: number;
  name: string;
}

export interface CashTransaction extends Pick<
  CashTransactionRequest,
  'direction' | 'date' | 'description' | 'amount' | 'thirdPartyName' | 'document'
> {
  id: number;
  status: 'ACTIVE';
  resultAccount: NamedReference & { numberCode: string };
  financialAccount: NamedReference;
  paymentMethod: NamedReference;
  thirdParty: { id: number; legalName: string } | null;
  createdBy: NamedReference;
  createdAt: string;
}

@Injectable({ providedIn: 'root' })
export class CashTransactionsService {
  private readonly http = inject(HttpClient);

  register(request: CashTransactionRequest): Promise<CashTransaction> {
    return firstValueFrom(this.http.post<CashTransaction>('/api/cash-transactions', request));
  }
}
