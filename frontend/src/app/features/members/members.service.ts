import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { DocumentType } from '../../shared/format/person';

export type MemberStatus = 'ACTIVE' | 'INACTIVE';

/** Filtro de estado del listado: `ALL` trae activos e inactivos. */
export type MemberStatusFilter = MemberStatus | 'ALL';

/** Columnas por las que se puede ordenar el listado. */
export type MemberSort = 'memberNumber' | 'name' | 'documentNumber' | 'category' | 'status';
export type SortDirection = 'asc' | 'desc';

/** Tamaños de página que acepta la API; el primero es el de siempre. */
export const MEMBER_PAGE_SIZES = [25, 50, 100] as const;
export type MemberPageSize = (typeof MEMBER_PAGE_SIZES)[number];

/** Lo que se pide al listado de socios (US-2). */
export interface MemberListQuery {
  search: string;
  status: MemberStatusFilter;
  categoryId: number | null;
  sort: MemberSort;
  direction: SortDirection;
  page: number;
  size: MemberPageSize;
}

/** Formatos en los que se exporta el listado (US-11). */
export type MemberExportFormat = 'pdf' | 'xlsx';

export interface ExportedFile {
  name: string;
  content: Blob;
}

/** Un socio del listado (`GET /api/members`). */
export interface MemberListItem {
  id: number;
  memberNumber: number;
  firstName: string;
  lastName: string;
  documentType: DocumentType | null;
  documentNumber: string | null;
  category: { id: number; name: string; isActive: boolean };
  status: MemberStatus;
}

export interface MemberPage {
  items: MemberListItem[];
  page: number;
  size: number;
  /** Socios que coinciden con la búsqueda y los filtros, no solo los de la página. */
  total: number;
}

/** Persona del buscador (`GET /api/people/search`), con los roles que ya tiene. */
export interface PersonResult {
  id: number;
  firstName: string;
  lastName: string;
  documentType: DocumentType | null;
  documentNumber: string | null;
  /** `AAAA-MM-DD`. */
  birthDate: string | null;
  email: string | null;
  phone: string | null;
  address: string | null;
  member: { id: number; memberNumber: number; status: MemberStatus } | null;
  isTeacher: boolean;
  /** Es responsable de un socio activo. */
  isGuardian: boolean;
  thirdParty: { id: number; legalName: string } | null;
  /** Es cobrador activo. */
  isCollector: boolean;
  /** Su usuario, activo o desactivado; `null` si no tiene. */
  user: { id: number; isActive: boolean } | null;
}

/** Grupo familiar con los socios que lo forman (`GET /api/family-groups`). */
export interface FamilyGroup {
  id: number;
  name: string;
  members: {
    id: number;
    firstName: string;
    lastName: string;
    memberNumber: number;
    status: MemberStatus;
  }[];
}

export interface PersonData {
  firstName: string | null;
  lastName: string | null;
  documentType: DocumentType | null;
  documentNumber: string | null;
  birthDate: string | null;
  email: string | null;
  phone: string | null;
  address?: string | null;
}

/** Cuerpo de `POST /api/members`. */
export interface MemberRequest {
  /** Persona ya registrada; `null` para crear una con `person`. */
  personId: number | null;
  /** Con `personId`, solo completa los datos que la persona no tiene. */
  person: PersonData | null;
  categoryId: number | null;
  joinedOn: string | null;
  memberNumber: number | null;
  guardian: { personId: number | null; person: PersonData | null; relationship: string } | null;
  /** `id` elige un grupo existente; `name` crea uno nuevo. */
  familyGroup: { id: number | null; name: string | null } | null;
}

export interface CreatedMember {
  id: number;
  memberNumber: number;
  status: MemberStatus;
  joinedOn: string;
  person: { id: number; firstName: string; lastName: string };
  category: { id: number; name: string };
  familyGroup: { id: number; name: string } | null;
}

/** Ficha del socio (`GET /api/members/{id}`). Las fechas van como `AAAA-MM-DD`. */
export interface MemberProfile {
  id: number;
  memberNumber: number;
  status: MemberStatus;
  joinedOn: string;
  /** Fecha de baja; `null` si está activo. */
  leftOn: string | null;
  isMinor: boolean;
  person: {
    id: number;
    firstName: string;
    lastName: string;
    documentType: DocumentType | null;
    documentNumber: string | null;
    birthDate: string | null;
    email: string | null;
    phone: string | null;
    address: string | null;
  };
  category: { id: number; name: string; isActive: boolean };
  /** Con los otros socios del grupo, sin el de la ficha; `null` si no pertenece a ninguno. */
  familyGroup: {
    id: number;
    name: string;
    members: {
      id: number;
      memberNumber: number;
      firstName: string;
      lastName: string;
      documentNumber: string | null;
      status: MemberStatus;
    }[];
  } | null;
}

/** Cliente de socios, personas y grupos familiares: el alta (US-1), el listado (US-2 y US-11) y la ficha (US-3). */
@Injectable({ providedIn: 'root' })
export class MembersService {
  private readonly http = inject(HttpClient);

  /** Solo manda lo que no es el valor por defecto de la API, salvo la página y su tamaño. */
  list(query: MemberListQuery): Promise<MemberPage> {
    const params = this.filterParams(query).set('page', query.page).set('size', query.size);
    return firstValueFrom(this.http.get<MemberPage>('/api/members', { params }));
  }

  /**
   * El archivo con todos los socios que coinciden, sin importar la página.
   * Falla con `NOTHING_TO_EXPORT` si no hay ninguno.
   */
  async exportList(query: MemberListQuery, format: MemberExportFormat): Promise<ExportedFile> {
    const params = this.filterParams(query).set('format', format);
    try {
      const response = await firstValueFrom(
        this.http.get('/api/members/export', { params, responseType: 'blob', observe: 'response' }),
      );
      const disposition = response.headers.get('Content-Disposition') ?? '';
      return {
        name: /filename="([^"]+)"/.exec(disposition)?.[1] ?? `socios.${format}`,
        content: response.body!,
      };
    } catch (error) {
      throw await withJsonBody(error);
    }
  }

  private filterParams(query: MemberListQuery): HttpParams {
    let params = new HttpParams();
    if (query.search.trim()) {
      params = params.set('search', query.search.trim());
    }
    if (query.status !== 'ACTIVE') {
      params = params.set('status', query.status);
    }
    if (query.categoryId !== null) {
      params = params.set('categoryId', query.categoryId);
    }
    if (query.sort !== 'name' || query.direction !== 'asc') {
      params = params.set('sort', query.sort).set('direction', query.direction);
    }
    return params;
  }

  searchPeople(text: string): Promise<PersonResult[]> {
    const params = new HttpParams().set('q', text);
    return firstValueFrom(this.http.get<PersonResult[]>('/api/people/search', { params }));
  }

  findPeopleByEmail(email: string): Promise<PersonResult[]> {
    const params = new HttpParams().set('email', email);
    return firstValueFrom(this.http.get<PersonResult[]>('/api/people/search', { params }));
  }

  nextNumber(): Promise<number> {
    return firstValueFrom(this.http.get<{ memberNumber: number }>('/api/members/next-number')).then(
      (r) => r.memberNumber,
    );
  }

  /** Falla con `ENROLLMENT_NOT_CONFIGURED` si el concepto de inscripción no se puede usar. */
  enrollmentFee(): Promise<number> {
    return firstValueFrom(this.http.get<{ amount: number }>('/api/members/enrollment-fee')).then(
      (r) => r.amount,
    );
  }

  searchFamilyGroups(text: string): Promise<FamilyGroup[]> {
    const params = new HttpParams().set('search', text);
    return firstValueFrom(this.http.get<FamilyGroup[]>('/api/family-groups', { params }));
  }

  familyGroupsOfGuardian(personId: number): Promise<FamilyGroup[]> {
    const params = new HttpParams().set('guardianPersonId', personId);
    return firstValueFrom(this.http.get<FamilyGroup[]>('/api/family-groups', { params }));
  }

  /** Falla con `MEMBER_NOT_FOUND` si el socio no existe. */
  profile(id: string): Promise<MemberProfile> {
    return firstValueFrom(this.http.get<MemberProfile>(`/api/members/${encodeURIComponent(id)}`));
  }

  register(request: MemberRequest): Promise<CreatedMember> {
    return firstValueFrom(this.http.post<CreatedMember>('/api/members', request));
  }
}

/** Al pedir un archivo, el cuerpo de un error también llega como `Blob`: lo pasa a JSON. */
async function withJsonBody(error: unknown): Promise<unknown> {
  if (!(error instanceof HttpErrorResponse) || !(error.error instanceof Blob)) {
    return error;
  }
  let body: unknown = null;
  try {
    body = JSON.parse(await error.error.text());
  } catch {
    // No es un Problem Details (por ejemplo, el backend no responde).
  }
  return new HttpErrorResponse({
    error: body,
    headers: error.headers,
    status: error.status,
    statusText: error.statusText,
    url: error.url ?? undefined,
  });
}
