import { signal } from '@angular/core';
import { problemCode } from '../../core/api/api-problem';
import { ExportFailure } from './export-alert';
import { EXPORT_LABELS, ExportFormat, ExportedFile, downloadFile } from './export-file';

/**
 * Qué hacer con un rechazo de la API: un aviso propio, `null` si quien exporta ya se
 * ocupó (por ejemplo, sin permiso), o `undefined` para el aviso de siempre, que deja
 * volver a intentar.
 */
export type ExportProblemHandler = (code: string | null) => ExportFailure | null | undefined;

/**
 * Una exportación de una pantalla (US-110): genera el archivo, lo descarga solo y,
 * si no se pudo, lo avisa y deja repetir exactamente la misma.
 */
export class ExportRunner {
  /** El formato que se está generando; mientras tanto no se puede pedir otro. */
  readonly exporting = signal<ExportFormat | null>(null);
  readonly failure = signal<ExportFailure | null>(null);

  private last: { format: ExportFormat; request: () => Promise<ExportedFile> } | null = null;
  private readonly onProblem: ExportProblemHandler;

  constructor(onProblem: ExportProblemHandler = () => undefined) {
    this.onProblem = onProblem;
  }

  async run(format: ExportFormat, request: () => Promise<ExportedFile>): Promise<void> {
    if (this.exporting()) {
      return;
    }
    this.last = { format, request };
    this.exporting.set(format);
    this.failure.set(null);
    try {
      downloadFile(await request());
    } catch (error) {
      const handled = this.onProblem(problemCode(error));
      if (handled !== null) {
        this.failure.set(
          handled ?? {
            message: `No se pudo generar el archivo ${EXPORT_LABELS[format]}. No se descargó nada; podés volver a intentar.`,
            retryable: true,
          },
        );
      }
    } finally {
      this.exporting.set(null);
    }
  }

  /** Repite la última exportación, con lo mismo que se había pedido. */
  retry(): void {
    if (this.last) {
      void this.run(this.last.format, this.last.request);
    }
  }

  dismiss(): void {
    this.failure.set(null);
  }
}
