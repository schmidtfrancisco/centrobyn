import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import type { ChargeType } from '../billable-concepts/billable-concepts.service';
import type { BillingPeriod } from '../charges/charge-issue.service';

export interface GenerationResult {
  period: BillingPeriod;
  issued: number;
  totalAmount: number;
}

export interface MissingConcept {
  conceptId: number;
  conceptName: string;
  affected: number;
}

interface MissingMember {
  memberId: number;
  memberNumber: number;
  name: string;
}

export interface MissingBillingData {
  missingPrice: MissingConcept[];
  missingAccount: MissingConcept[];
  minorsWithoutGuardian: MissingMember[];
  pendingReclassification: (MissingMember & { category: string; age: number })[];
}

export interface PreviewSummary {
  count: number;
  total: number;
}

/** Un concepto de lo que se emitiría: cuántos cargos y por cuánto. */
export interface PreviewConcept {
  conceptId: number;
  conceptName: string;
  chargeType: ChargeType;
  count: number;
  unitAmount: number;
  total: number;
}

/**
 * Lo que se emitiría hoy (sin precio cero, ya emitidos, anulados ni faltantes)
 * y lo que impide generar. La previa calcula, no reserva (US-43).
 */
export interface BillingPreview extends MissingBillingData {
  period: BillingPeriod;
  membership: PreviewSummary;
  activity: PreviewSummary;
  /** Primero las cuotas societarias y después las actividades, cada parte por nombre. */
  concepts: PreviewConcept[];
  zeroPriceCount: number;
  alreadyIssuedCount: number;
  /** Sin faltantes y sin generar. */
  readyToGenerate: boolean;
}

@Injectable({ providedIn: 'root' })
export class BillingGenerationService {
  private readonly http = inject(HttpClient);

  preview(year: number, month: number): Promise<BillingPreview> {
    return firstValueFrom(
      this.http.get<BillingPreview>(`/api/billing-periods/${year}/${month}/preview`),
    );
  }

  generate(year: number, month: number): Promise<GenerationResult> {
    return firstValueFrom(
      this.http.post<GenerationResult>(`/api/billing-periods/${year}/${month}/generate`, null),
    );
  }
}
