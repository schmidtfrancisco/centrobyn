import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** El resultado de una visita del cobrador. `PENDING`: todavía no se visitó. */
export type VisitResult =
  'COLLECTED' | 'NOT_HOME' | 'WILL_PAY_LATER' | 'ALREADY_PAID' | 'REFUSED' | 'MOVED' | 'PENDING';

/** Cómo le fue a un cobrador con su cartera en el mes. */
export interface CollectorSummary {
  /** `name` es `Apellido, Nombre`. */
  collector: { id: number; name: string; isActive: boolean };
  assigned: number;
  pending: number;
  collected: number;
  collectedAmount: number;
  alreadyPaid: number;
  willPayLater: number;
  notHome: number;
  refused: number;
  moved: number;
  /** El saldo de hoy de su cuenta financiera, sea cual sea el mes. */
  unrendered: number;
}

/** `GET /api/collection-follow-up`. */
export interface FollowUp {
  /** `AAAA-MM`. */
  month: string;
  /** Los que tuvieron cartera en el mes, activos o no, por nombre. */
  collectors: CollectorSummary[];
}

/** Una visita de la cartera. Los nombres van como `Apellido, Nombre`. */
export interface Visit {
  id: number;
  collector: { id: number; name: string };
  member: { id: number; memberNumber: number; name: string; phone: string | null };
  /** Lo que debe hoy, de cualquier período. */
  debt: number;
  result: VisitResult;
  /** `AAAA-MM-DD`; `null` si todavía no se visitó. */
  visitedOn: string | null;
  notes: string | null;
  /** Solo en una visita cobrada. */
  payment: { id: number; receiptNumber: string; amount: number } | null;
}

/** `GET /api/collection-follow-up/visits`. */
export interface Visits {
  month: string;
  items: Visit[];
}

export interface VisitsQuery {
  month: string;
  /** `null`: de todos los cobradores. */
  collectorId: number | null;
  /** Vacío: todos. */
  results: readonly VisitResult[];
  search: string;
}

/** Cliente del seguimiento de cobradores (US-83). Solo consulta; los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class CollectionFollowUpService {
  private readonly http = inject(HttpClient);

  summaries(month: string): Promise<FollowUp> {
    return firstValueFrom(
      this.http.get<FollowUp>('/api/collection-follow-up', { params: { month } }),
    );
  }

  visits(query: VisitsQuery): Promise<Visits> {
    let params = new HttpParams().set('month', query.month);
    if (query.collectorId !== null) {
      params = params.set('collectorId', query.collectorId);
    }
    if (query.results.length) {
      params = params.set('results', query.results.join(','));
    }
    const search = query.search.trim();
    if (search) {
      params = params.set('search', search);
    }
    return firstValueFrom(this.http.get<Visits>('/api/collection-follow-up/visits', { params }));
  }
}
