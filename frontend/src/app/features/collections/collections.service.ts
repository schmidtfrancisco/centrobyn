import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ExportedFile, fetchFile } from '../../core/api/exported-file';
import { TeacherRole } from '../teachers/teachers.service';

export interface CollectionGroup {
  id: number;
  name: string;
  discipline: { id: number; name: string };
}

/** Un cargo de actividad cobrado. */
export interface CollectedCharge {
  chargeId: number;
  /** `AAAA-MM-DD`. */
  paidOn: string;
  amount: number;
  /** El mes abonado: el del cargo, no el del pago. */
  period: { year: number; month: number };
  member: { id: number; firstName: string; lastName: string };
}

/** Los cobros de un grupo en un mes, por fecha de pago y apellido. */
export interface CollectedCharges {
  count: number;
  totalAmount: number;
  items: CollectedCharge[];
}

/** `GET /api/teachers/{id}/collections`. */
export interface TeacherCollections {
  /** `AAAA-MM`. */
  month: string;
  /** La suma de los grupos pedidos. */
  totalAmount: number;
  /** Todos los que da hoy, pedidos o no. */
  teacherGroups: (CollectionGroup & { role: TeacherRole })[];
  groups: (CollectedCharges & { group: CollectionGroup; role: TeacherRole })[];
}

/** `GET /api/discipline-groups/{id}/collections`. */
export interface GroupCollections extends CollectedCharges {
  month: string;
  group: CollectionGroup;
  /** Los que lo dan hoy; vacía si no tiene ninguno. */
  teachers: { id: number; firstName: string; lastName: string; role: TeacherRole }[];
}

/** Lo cobrado en el mes en cada grupo (US-103). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class CollectionsService {
  private readonly http = inject(HttpClient);

  /** Sin mes, el mes en curso. Sin grupos, todos los que da hoy. */
  ofTeacher(
    teacherId: number,
    month: string | null = null,
    groupIds: readonly number[] | null = null,
  ): Promise<TeacherCollections> {
    return firstValueFrom(
      this.http.get<TeacherCollections>(`/api/teachers/${teacherId}/collections`, {
        params: toParams(month, groupIds),
      }),
    );
  }

  exportOfTeacher(
    teacherId: number,
    month: string,
    groupIds: readonly number[] | null,
  ): Promise<ExportedFile> {
    return this.export(`/api/teachers/${teacherId}/collections/export`, month, groupIds);
  }

  ofGroup(groupId: number, month: string): Promise<GroupCollections> {
    return firstValueFrom(
      this.http.get<GroupCollections>(`/api/discipline-groups/${groupId}/collections`, {
        params: toParams(month, null),
      }),
    );
  }

  exportOfGroup(groupId: number, month: string): Promise<ExportedFile> {
    return this.export(`/api/discipline-groups/${groupId}/collections/export`, month, null);
  }

  private export(
    url: string,
    month: string,
    groupIds: readonly number[] | null,
  ): Promise<ExportedFile> {
    return fetchFile(this.http, url, toParams(month, groupIds), `cobros-${month}.xlsx`);
  }
}

function toParams(month: string | null, groupIds: readonly number[] | null): HttpParams {
  let params = new HttpParams();
  if (month !== null) {
    params = params.set('month', month);
  }
  if (groupIds !== null) {
    params = params.set('groupIds', groupIds.join(','));
  }
  return params;
}
