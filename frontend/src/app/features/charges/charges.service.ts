import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ChargeType } from '../billable-concepts/billable-concepts.service';

export type ChargeStatus = 'PENDING' | 'PAID' | 'CANCELLED';

/** La agrupación de un cargo; la disciplina, solo en las actividades. */
export interface ChargeGroup {
  chargeType: ChargeType;
  discipline: { id: number; name: string } | null;
}

/** Un cargo emitido, tal como lo devuelve `GET /api/charges`. */
export interface Charge {
  id: number;
  /** Se copió al emitir: el nombre del concepto de entonces más el período. */
  description: string;
  amount: number;
  status: ChargeStatus;
  /** El propio del cargo o, si no tiene, el del período. */
  dueDate: string;
  hasOwnDueDate: boolean;
  issuedOn: string;
  /** Solo en los anulados. */
  cancelledOn: string | null;
  cancelledReason: string | null;
  /** En un débito presentado: no se puede anular. */
  inDebit: boolean;
  period: { id: number; year: number; month: number };
  member: {
    id: number;
    memberNumber: number;
    firstName: string;
    lastName: string;
    /** La actual del socio. */
    category: { id: number; name: string };
  };
  /** A nombre de quién quedó al emitirse; `id` es el de la persona. */
  billedTo: { id: number; firstName: string; lastName: string };
  concept: { id: number; chargeType: ChargeType; fullName: string };
  group: ChargeGroup;
}

/** El desglose de una agrupación, de todas las páginas. Los anulados no cuentan ni suman. */
export interface ChargeGroupTotal extends ChargeGroup {
  count: number;
  totalAmount: number;
}

export interface ChargePage {
  items: Charge[];
  groups: ChargeGroupTotal[];
  /** Empieza en 0. */
  page: number;
  size: number;
  /** Con los anulados: es lo que se pagina. */
  total: number;
  /** Sin los anulados. */
  totalAmount: number;
}

export const CHARGE_PAGE_SIZES = [25, 50, 100] as const;
export type ChargePageSize = (typeof CHARGE_PAGE_SIZES)[number];

export interface ChargeQuery {
  search: string;
  /** Vacío: el mes actual. */
  periodIds: readonly number[];
  /** Vacío: todos. */
  statuses: readonly ChargeStatus[];
  /** Vacío: todos. */
  conceptIds: readonly number[];
  disciplineId: number | null;
  categoryId: number | null;
  page: number;
  size: ChargePageSize;
}

/** Cliente del listado de cargos emitidos (US-45). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class ChargesService {
  private readonly http = inject(HttpClient);

  list(query: ChargeQuery): Promise<ChargePage> {
    let params = new HttpParams();
    if (query.search.trim()) {
      params = params.set('search', query.search.trim());
    }
    if (query.periodIds.length) {
      params = params.set('periodIds', query.periodIds.join(','));
    }
    if (query.statuses.length) {
      params = params.set('statuses', query.statuses.join(','));
    }
    if (query.conceptIds.length) {
      params = params.set('conceptIds', query.conceptIds.join(','));
    }
    if (query.disciplineId !== null) {
      params = params.set('disciplineId', query.disciplineId);
    }
    if (query.categoryId !== null) {
      params = params.set('categoryId', query.categoryId);
    }
    params = params.set('page', query.page).set('size', query.size);
    return firstValueFrom(this.http.get<ChargePage>('/api/charges', { params }));
  }
}
