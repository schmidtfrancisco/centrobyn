import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** El mes facturado de un cargo. */
export interface ChargePeriod {
  year: number;
  month: number;
}

/** Un cargo pendiente del socio (US-47). */
export interface PendingCharge {
  id: number;
  period: ChargePeriod;
  description: string;
  amount: number;
  /** El vencimiento efectivo: el propio del cargo si lo tiene, si no el del período. */
  dueDate: string;
  /** Está en el débito automático del mes: no se puede cobrar a mano. */
  inDebit: boolean;
}

/** El responsable primario a cuyo nombre quedan los cargos de un socio menor. */
export interface BilledTo {
  /** El de la persona. */
  id: number;
  firstName: string;
  lastName: string;
  relationship: string | null;
}

/** Tal como lo devuelve `/api/members/{memberId}/charges/pending`. */
export interface PendingCharges {
  /** Del período más viejo al más reciente. */
  items: PendingCharge[];
  /** Suma solo los pendientes. */
  totalDue: number;
  /** Solo si el socio es menor. */
  billedTo: BilledTo | null;
  /** A nombre de quién conviene cobrar: el socio o, si es menor, su responsable primario. */
  suggestedPayer: { id: number; firstName: string; lastName: string } | null;
}

/** Un cargo pagado o anulado. */
export interface HistoryCharge {
  id: number;
  period: ChargePeriod;
  description: string;
  amount: number;
  status: 'PAID' | 'CANCELLED';
  /** Solo en los pagados. */
  paidOn: string | null;
  paymentId: number | null;
  /** Solo en los anulados. */
  cancelledOn: string | null;
  cancelledReason: string | null;
}

/** Tal como lo devuelve `/api/members/{memberId}/charges/history`. `page` empieza en 0. */
export interface ChargeHistoryPage {
  items: HistoryCharge[];
  page: number;
  size: number;
  total: number;
}

export type HistoryDirection = 'asc' | 'desc';

/** Cliente de los cargos de un socio en su ficha (US-47). Solo consulta. */
@Injectable({ providedIn: 'root' })
export class MemberChargesService {
  private readonly http = inject(HttpClient);

  /** Con `paidOn` (`AAAA-MM-DD`), el pagador sugerido es según la edad a esa fecha, y no a hoy. */
  pending(memberId: number, paidOn?: string): Promise<PendingCharges> {
    return firstValueFrom(
      this.http.get<PendingCharges>(`/api/members/${memberId}/charges/pending`, {
        params: paidOn ? { paidOn } : {},
      }),
    );
  }

  /** Pagados y anulados, de a 5. `desc`: del período más reciente al más viejo. */
  history(memberId: number, direction: HistoryDirection, page: number): Promise<ChargeHistoryPage> {
    const params = new HttpParams().set('direction', direction).set('page', page);
    return firstValueFrom(
      this.http.get<ChargeHistoryPage>(`/api/members/${memberId}/charges/history`, { params }),
    );
  }
}
