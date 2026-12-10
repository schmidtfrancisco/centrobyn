import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { DocumentType } from '../../shared/format/person';

export type MemberStatus = 'ACTIVE' | 'INACTIVE';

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

/** Cliente de socios, personas y grupos familiares: el alta (US-1) y la ficha (US-3). */
@Injectable({ providedIn: 'root' })
export class MembersService {
  private readonly http = inject(HttpClient);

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
