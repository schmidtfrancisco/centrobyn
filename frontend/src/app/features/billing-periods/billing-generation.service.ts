import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import type { BillingPeriod } from '../charges/charge-issue.service';

export interface GenerationResult {
  period: BillingPeriod;
  issued: number;
  totalAmount: number;
}

interface MissingConcept {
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

@Injectable({ providedIn: 'root' })
export class BillingGenerationService {
  private readonly http = inject(HttpClient);

  generate(year: number, month: number): Promise<GenerationResult> {
    return firstValueFrom(
      this.http.post<GenerationResult>(`/api/billing-periods/${year}/${month}/generate`, null),
    );
  }
}
