import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { DocumentType } from '../../shared/format/person';

/** Tamaños de página que acepta la API; el primero es el de siempre. */
export const PAGE_SIZES = [25, 50, 100] as const;
export type PageSize = (typeof PAGE_SIZES)[number];

/** Un tercero del listado (`GET /api/third-parties`). */
export interface ThirdPartyListItem {
  id: number;
  legalName: string;
  /** Solo los 11 números; los guiones los pone la pantalla. */
  taxId: string | null;
  person: { id: number; firstName: string; lastName: string } | null;
  isActive: boolean;
}

export interface ThirdPartyPage {
  items: ThirdPartyListItem[];
  page: number;
  size: number;
  /** Terceros que coinciden con la búsqueda, no solo los de la página. */
  total: number;
}

/** La persona vinculada, con su contacto: es el que se muestra para el tercero. */
export interface LinkedPerson {
  id: number;
  firstName: string;
  lastName: string;
  documentType: DocumentType | null;
  documentNumber: string | null;
  email: string | null;
  phone: string | null;
  address: string | null;
}

/** Un tercero con todos sus datos (`GET /api/third-parties/{id}`). Vinculado, su contacto propio es nulo. */
export interface ThirdParty {
  id: number;
  legalName: string;
  taxId: string | null;
  email: string | null;
  phone: string | null;
  address: string | null;
  notes: string | null;
  isActive: boolean;
  person: LinkedPerson | null;
}

/** Con `personId`, la API ignora el email, teléfono y dirección y los deja vacíos. */
export interface ThirdPartyRequest {
  legalName: string;
  taxId: string | null;
  personId: number | null;
  email: string | null;
  phone: string | null;
  address: string | null;
  notes: string | null;
}

/** Cliente de `/api/third-parties` (US-64). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class ThirdPartiesService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/third-parties';

  list(search: string, page: number, size: PageSize, activeOnly = false): Promise<ThirdPartyPage> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (activeOnly) {
      params = params.set('activeOnly', true);
    }
    if (search.trim()) {
      params = params.set('search', search.trim());
    }
    return firstValueFrom(this.http.get<ThirdPartyPage>(this.url, { params }));
  }

  get(id: number): Promise<ThirdParty> {
    return firstValueFrom(this.http.get<ThirdParty>(`${this.url}/${id}`));
  }

  create(request: ThirdPartyRequest): Promise<ThirdParty> {
    return firstValueFrom(this.http.post<ThirdParty>(this.url, request));
  }

  update(id: number, request: ThirdPartyRequest): Promise<ThirdParty> {
    return firstValueFrom(this.http.put<ThirdParty>(`${this.url}/${id}`, request));
  }

  async deactivate(id: number): Promise<void> {
    await firstValueFrom(this.http.post<void>(`${this.url}/${id}/deactivate`, null));
  }

  async reactivate(id: number): Promise<void> {
    await firstValueFrom(this.http.post<void>(`${this.url}/${id}/reactivate`, null));
  }
}

/** Enlace para llamar: `351 472-3310` → `tel:+543514723310`. */
export function phoneHref(phone: string): string {
  const digits = phone.replace(/\D/g, '');
  return phone.trim().startsWith('+') ? `tel:+${digits}` : `tel:+54${digits}`;
}
