import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** Cuota societaria (de una categoría), actividad (de un grupo) o esporádico. */
export type ChargeType = 'MEMBERSHIP' | 'ACTIVITY' | 'OTHER';

/** Concepto cobrable, tal como lo devuelve `/api/billable-concepts`. */
export interface BillableConcept {
  id: number;
  chargeType: ChargeType;
  /** Solo los esporádicos. */
  code: string | null;
  /** El nombre en los esporádicos; en los demás, el agregado (`null` en el general). */
  name: string | null;
  fullName: string;
  isDefault: boolean;
  isActive: boolean;
  /** Solo los de actividad. */
  group: { id: number; name: string; discipline: { id: number; name: string } } | null;
  /** Los de cuota societaria y las tarifas por categoría de un grupo. */
  category: { id: number; name: string } | null;
  /** La propia en los esporádicos; en los demás, la del grupo o la categoría. */
  account: { id: number; numberCode: string; name: string } | null;
  /** Precio vigente hoy; `null` si no tiene. */
  currentPrice: number | null;
  /** Si es la que se le aplicaría al socio pedido sin tarifa fija; sin socio, no viene. */
  isApplicable?: boolean;
}

/** Lo que se puede editar. El código y la cuenta, solo en los esporádicos. */
export interface UpdateConceptRequest {
  name: string | null;
  code: string | null;
  incomeAccountId: number | null;
}

export interface CreateConceptRequest extends UpdateConceptRequest {
  chargeType: ChargeType;
  disciplineGroupId: number | null;
  memberCategoryId: number | null;
}

export interface ConceptPriceRequest {
  amount: number;
  validFrom: string;
}

export interface ConceptPrice extends ConceptPriceRequest {
  id: number;
  isCurrent: boolean;
  editable: boolean;
}

export interface ConceptPriceHistory {
  concept: { id: number; name: string; isActive: boolean; suggestedPrice: number | null };
  items: ConceptPrice[];
}

/** `Vóley · Sub-14` o `Cadete`: de quién es el concepto. Vacío en los esporádicos. */
export function conceptOwner(concept: BillableConcept): string {
  return concept.group
    ? `${concept.group.discipline.name} · ${concept.group.name}`
    : (concept.category?.name ?? '');
}

/** Cliente de `/api/billable-concepts` (US-79). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class BillableConceptsService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/billable-concepts';

  /** Todo el catálogo, con activos e inactivos. */
  list(): Promise<BillableConcept[]> {
    return firstValueFrom(this.http.get<BillableConcept[]>(this.url));
  }

  /**
   * Los de un grupo, activos e inactivos, con el por defecto primero. Con un
   * socio, viene señalada la tarifa que le corresponde (US-29).
   */
  ofGroup(groupId: number, memberId: number | null = null): Promise<BillableConcept[]> {
    let params = new HttpParams().set('type', 'ACTIVITY').set('disciplineGroupId', groupId);
    if (memberId !== null) {
      params = params.set('memberId', memberId);
    }
    return firstValueFrom(this.http.get<BillableConcept[]>(this.url, { params }));
  }

  create(request: CreateConceptRequest): Promise<BillableConcept> {
    return firstValueFrom(this.http.post<BillableConcept>(this.url, request));
  }

  update(id: number, request: UpdateConceptRequest): Promise<BillableConcept> {
    return firstValueFrom(this.http.put<BillableConcept>(`${this.url}/${id}`, request));
  }

  /** El que era el por defecto de su grupo o categoría deja de serlo. */
  makeDefault(id: number): Promise<BillableConcept> {
    return this.act(id, 'make-default');
  }

  deactivate(id: number): Promise<BillableConcept> {
    return this.act(id, 'deactivate');
  }

  reactivate(id: number): Promise<BillableConcept> {
    return this.act(id, 'reactivate');
  }

  prices(id: number): Promise<ConceptPriceHistory> {
    return firstValueFrom(this.http.get<ConceptPriceHistory>(`${this.url}/${id}/prices`));
  }

  savePrice(id: number, request: ConceptPriceRequest, priceId?: number): Promise<ConceptPrice> {
    const url = `${this.url}/${id}/prices`;
    return firstValueFrom(
      priceId === undefined
        ? this.http.post<ConceptPrice>(url, request)
        : this.http.put<ConceptPrice>(`${url}/${priceId}`, request),
    );
  }

  deletePrice(id: number, priceId: number): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`${this.url}/${id}/prices/${priceId}`));
  }

  private act(id: number, action: string): Promise<BillableConcept> {
    return firstValueFrom(this.http.post<BillableConcept>(`${this.url}/${id}/${action}`, null));
  }
}
