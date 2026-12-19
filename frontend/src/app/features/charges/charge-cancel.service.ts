import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Tal como lo devuelve `/api/charges/{id}/cancel`. */
export interface CancelledCharge {
  id: number;
  status: 'CANCELLED';
  cancelledOn: string;
  cancelledReason: string;
}

/** Cliente de la anulación de un cargo (US-46). */
@Injectable({ providedIn: 'root' })
export class ChargeCancelService {
  private readonly http = inject(HttpClient);

  cancel(chargeId: number, reason: string): Promise<CancelledCharge> {
    return firstValueFrom(
      this.http.post<CancelledCharge>(`/api/charges/${chargeId}/cancel`, { reason }),
    );
  }
}
