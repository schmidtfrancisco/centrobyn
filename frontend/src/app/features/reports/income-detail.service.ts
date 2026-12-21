import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ExportFormat, ExportedFile, fetchFile } from '../../shared/export/export-file';

/** Los tamaños de página que acepta el reporte; el primero es el de entrada. */
export const INCOME_DETAIL_PAGE_SIZES = [25, 50, 100] as const;
export type IncomeDetailPageSize = (typeof INCOME_DETAIL_PAGE_SIZES)[number];

/** Una línea: un cargo de un cobro o un ingreso vario. No dice quién pagó. */
export interface IncomeLine {
  /** `AAAA-MM-DD`. */
  date: string;
  /** Lo que dice el cargo, con su mes, o el ingreso vario. */
  concept: string;
  /** `null` en un ingreso vario sin recibo. */
  receiptNumber: string | null;
  amount: number;
  account: { id: number; numberCode: string; name: string };
  financialAccount: { id: number; name: string };
}

/** Ingresos detallados, tal como los devuelve `GET /api/reports/income-detail`. */
export interface IncomeDetailReport {
  /** `AAAA-MM-DD`, las dos incluidas. */
  from: string;
  to: string;
  /** La página pedida, por fecha y recibo. */
  items: IncomeLine[];
  page: number;
  size: number;
  /** Cuántas líneas cumplen el filtro y cuánto suman, en todas las páginas. */
  total: number;
  totalAmount: number;
}

/** Lo que se filtra, sin la página. */
export interface IncomeDetailFilter {
  from: string;
  to: string;
  /** Vacío: todas. */
  accountIds: readonly number[];
  /** Vacío: todas. */
  financialAccountIds: readonly number[];
}

export interface IncomeDetailQuery extends IncomeDetailFilter {
  /** Empieza en 0. */
  page: number;
  size: IncomeDetailPageSize;
}

/** Cliente del reporte de ingresos detallados (US-108) y su exportación (US-110). Los errores llegan como Problem Details. */
@Injectable({ providedIn: 'root' })
export class IncomeDetailService {
  private readonly http = inject(HttpClient);

  report(query: IncomeDetailQuery): Promise<IncomeDetailReport> {
    const params = this.params(query).set('page', query.page).set('size', query.size);
    return firstValueFrom(
      this.http.get<IncomeDetailReport>('/api/reports/income-detail', { params }),
    );
  }

  /**
   * Todas las líneas que cumplen el filtro, sin importar la página, como archivo
   * (US-110). Falla con `NOTHING_TO_EXPORT` si no hay ninguna.
   */
  export(filter: IncomeDetailFilter, format: ExportFormat): Promise<ExportedFile> {
    return fetchFile(
      this.http,
      '/api/reports/income-detail/export',
      this.params(filter).set('format', format),
      `ingresos-detallados_${filter.from}_${filter.to}.${format}`,
    );
  }

  private params(filter: IncomeDetailFilter): HttpParams {
    let params = new HttpParams().set('from', filter.from).set('to', filter.to);
    if (filter.accountIds.length) {
      params = params.set('accountIds', filter.accountIds.join(','));
    }
    if (filter.financialAccountIds.length) {
      params = params.set('financialAccountIds', filter.financialAccountIds.join(','));
    }
    return params;
  }
}
