import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ExportFormat, fetchFile } from '../../shared/export/export-file';

export type PaymentStatus = 'ACTIVE' | 'CANCELLED';
export type PaymentMatch = 'PAYER' | 'CHARGES' | 'BOTH';

export interface PaymentFilters {
  from: string;
  to: string;
  search: string;
  paymentMethodIds: number[];
  financialAccountIds: number[];
  status: PaymentStatus | '';
}

export interface NamedPaymentReference {
  id: number;
  name: string;
}

export interface CoveredMember extends NamedPaymentReference {
  memberNumber: number;
}

export interface ListedPayment {
  id: number;
  receiptNumber: string;
  paidOn: string;
  total: number;
  status: PaymentStatus;
  payer: NamedPaymentReference | null;
  paymentMethod: NamedPaymentReference;
  financialAccount: NamedPaymentReference;
  members: CoveredMember[];
  matchedBy: PaymentMatch | null;
  cancellation: {
    cancelledOn: string;
    reason: string | null;
    cancelledBy: NamedPaymentReference | null;
  } | null;
}

export interface PaymentDetail extends ListedPayment {
  charges: { id: number; member: CoveredMember; description: string; amount: number }[];
  checks: { number: string; bank: string; amount: number }[];
  payerMemberId: number | null;
}

interface Breakdown extends NamedPaymentReference {
  amount: number;
}

export interface PaymentPage {
  items: ListedPayment[];
  page: number;
  size: number;
  total: number;
  totals: {
    amount: number;
    byPaymentMethod: Breakdown[];
    byFinancialAccount: Breakdown[];
  };
}

@Injectable({ providedIn: 'root' })
export class PaymentQueryService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/payments';

  list(filters: PaymentFilters, page: number, size: number): Promise<PaymentPage> {
    const params = this.params(filters).set('page', page).set('size', size);
    return firstValueFrom(this.http.get<PaymentPage>(this.url, { params }));
  }

  detail(id: number): Promise<PaymentDetail> {
    return firstValueFrom(this.http.get<PaymentDetail>(`${this.url}/${id}`));
  }

  export(filters: PaymentFilters, format: ExportFormat) {
    return fetchFile(
      this.http,
      `${this.url}/export`,
      this.params(filters).set('format', format),
      `cobros.${format}`,
    );
  }

  private params(filters: PaymentFilters): HttpParams {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(filters)) {
      if (value.length) {
        params = params.set(key, Array.isArray(value) ? value.join(',') : value);
      }
    }
    return params;
  }
}
