import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Un período de facturación (`GET /api/billing-periods`). */
export interface BillingPeriod {
  id: number;
  year: number;
  month: number;
  dueDate: string;
  /** `GENERATED`: ya se corrió la generación mensual. */
  status: 'OPEN' | 'GENERATED';
  generatedAt: string | null;
}

export type ChargeType = 'MEMBERSHIP' | 'ACTIVITY' | 'OTHER';

export interface ConceptOption {
  id: number;
  /** En los de un grupo o una categoría, solo el agregado; `null` en el general. */
  name: string | null;
  /** Precio vigente hoy; `null` si no tiene. */
  currentPrice: number | null;
}

/** Un grupo donde el socio está inscripto. */
export interface GroupOption {
  enrollmentId: number;
  group: { id: number; name: string; discipline: { id: number; name: string } };
  /** El que usaría la generación mensual; `null` si el grupo no tiene ninguno. */
  proposedConceptId: number | null;
  concepts: ConceptOption[];
}

export type UnavailableReason = 'ALREADY_ISSUED' | 'NOT_BILLED_MONTH' | 'OUTSIDE_ENROLLMENT';

export interface PeriodPreview {
  year: number;
  month: number;
  dueDate: string;
  isPastDue: boolean;
  /** Lo que no se emite en ese mes. Sin `enrollmentId`, la cuota societaria. */
  unavailable: {
    chargeType: ChargeType;
    enrollmentId: number | null;
    reason: UnavailableReason;
  }[];
}

/** Lo que se le puede emitir a un socio (`GET /api/members/{id}/charges/preview`). */
export interface ChargePreview {
  proposedDueDate: string;
  /** `null` si la categoría no tiene cuota societaria. */
  membership: { concept: ConceptOption } | null;
  groups: GroupOption[];
  others: ConceptOption[];
  periods: PeriodPreview[];
}

/** Cuerpo de `POST /api/members/{id}/charges`. */
export interface IssueChargesRequest {
  periods: { year: number; month: number }[];
  membership: boolean;
  groups: { enrollmentId: number; conceptId: number }[];
  otherConceptIds: number[];
  /** Solo se aplica a los meses ya vencidos; `null`: el vencimiento del período. */
  dueDate: string | null;
}

export interface IssuedCharge {
  id: number;
  year: number;
  month: number;
  chargeType: ChargeType;
  enrollmentId: number | null;
  conceptId: number;
  description: string;
  amount: number;
  incomeAccountId: number;
  billedToPersonId: number;
  dueDate: string;
  status: 'PENDING';
}

/** Cliente de la emisión manual de cargos (US-48). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class ChargeIssueService {
  private readonly http = inject(HttpClient);

  /** Vacío si el año todavía no está abierto. */
  periods(year: number): Promise<BillingPeriod[]> {
    const params = new HttpParams().set('year', year);
    return firstValueFrom(this.http.get<BillingPeriod[]>('/api/billing-periods', { params }));
  }

  /** @param months como `AAAA-MM`; sin ninguno, vienen solo los conceptos */
  preview(memberId: number, months: readonly string[]): Promise<ChargePreview> {
    const params = months.length ? new HttpParams().set('periods', months.join(',')) : undefined;
    return firstValueFrom(
      this.http.get<ChargePreview>(`/api/members/${memberId}/charges/preview`, { params }),
    );
  }

  issue(memberId: number, request: IssueChargesRequest): Promise<IssuedCharge[]> {
    return firstValueFrom(
      this.http.post<IssuedCharge[]>(`/api/members/${memberId}/charges`, request),
    );
  }
}
