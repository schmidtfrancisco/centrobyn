import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export type ReceiptBookKey = 'desk' | 'collector' | 'income';

export interface ReceiptBook {
  /** El número que va a llevar el próximo recibo. */
  nextNumber: number;
  /** Ya se emitió al menos un recibo de este talonario (aunque esté anulado): no se puede cambiar. */
  locked: boolean;
}

/** La configuración del club (`GET /api/club-settings`); también la respuesta de guardar. */
export interface ClubSettings {
  clubName: string;
  gracePeriodDays: number;
  paymentDueDay: number;
  morosityProlongedDays: number;
  fullMemberCategory: { id: number; name: string; isActive: boolean } | null;
  enrollmentConcept: {
    id: number;
    name: string;
    isActive: boolean;
    /** Tiene una cuenta de ingreso que se puede usar. */
    hasIncomeAccount: boolean;
    /** Precio vigente hoy; `null` si no tiene. */
    currentPrice: number | null;
  } | null;
  /** Existe al menos un grupo, activo o no. */
  hasGroups: boolean;
  receiptBooks: Record<ReceiptBookKey, ReceiptBook>;
}

/** Cuerpo de `PUT /api/club-settings`. `firstNumber` en `null` deja el talonario como está. */
export interface ClubSettingsRequest {
  clubName: string;
  gracePeriodDays: number;
  paymentDueDay: number;
  morosityProlongedDays: number;
  fullMemberCategoryId: number | null;
  enrollmentConceptId: number | null;
  receiptBooks: Record<ReceiptBookKey, { firstNumber: number | null }>;
}

/** Un concepto esporádico del catálogo (`GET /api/billable-concepts?type=OTHER`). */
export interface OtherConcept {
  id: number;
  code: string;
  name: string;
  isActive: boolean;
  /** Precio vigente hoy; `null` si no tiene. */
  currentPrice: number | null;
}

/** Cliente de `/api/club-settings` (US-99). Solo el administrador. Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class ClubSettingsService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/club-settings';

  get(): Promise<ClubSettings> {
    return firstValueFrom(this.http.get<ClubSettings>(this.url));
  }

  save(request: ClubSettingsRequest): Promise<ClubSettings> {
    return firstValueFrom(this.http.put<ClubSettings>(this.url, request));
  }

  /** Activos e inactivos, los activos primero. */
  otherConcepts(): Promise<OtherConcept[]> {
    return firstValueFrom(
      this.http.get<OtherConcept[]>('/api/billable-concepts', { params: { type: 'OTHER' } }),
    );
  }
}
