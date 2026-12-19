import { signal } from '@angular/core';
import { problemCode } from '../../core/api/api-problem';
import { ExportedFile, download } from '../../core/api/exported-file';
import { monthName, todayIso } from '../../shared/format/date';

/** El mes en curso en la zona del club, como `AAAA-MM`. */
export function currentMonth(): string {
  return todayIso().slice(0, 7);
}

/** `2026-09` → `Septiembre 2026`. */
export function monthLabel(month: string): string {
  const [year, number] = month.split('-');
  return `${monthName(Number(number))} ${year}`;
}

/**
 * La carga y la exportación de un listado de cobros (US-103), iguales desde el
 * profesor y desde el grupo. Qué se pide lo decide la solapa.
 */
export class CollectionsList<T> {
  readonly status = signal<'loading' | 'ready' | 'error' | 'forbidden'>('loading');
  readonly data = signal<T | null>(null);
  readonly exporting = signal(false);
  readonly exportFailed = signal(false);

  /** Solo vale la respuesta del último pedido. */
  private lastLoad = 0;

  /**
   * @param onInvalid la API rechazó lo pedido (el profesor dejó de dar un grupo elegido):
   *   lo corrige y devuelve `true` si vale la pena pedir de nuevo
   */
  constructor(
    private readonly fetch: () => Promise<T>,
    private readonly fetchFile: () => Promise<ExportedFile>,
    private readonly onInvalid: () => boolean = () => false,
  ) {}

  /** Lo anterior se oculta mientras carga: es de otro mes o de otros grupos. */
  async load(): Promise<void> {
    this.status.set('loading');
    this.exportFailed.set(false);
    await this.refresh();
  }

  /** Deja de esperar lo pedido, sin pedir nada más. */
  cancel(): void {
    this.lastLoad++;
    this.status.set('ready');
    this.exportFailed.set(false);
  }

  async export(): Promise<void> {
    if (this.exporting() || this.status() !== 'ready') {
      return;
    }
    this.exporting.set(true);
    this.exportFailed.set(false);
    const load = this.lastLoad;
    try {
      download(await this.fetchFile());
      // Si se cobró o se anuló algo desde que se abrió, la pantalla queda igual que el archivo.
      if (load === this.lastLoad) {
        await this.refresh();
      }
    } catch (error) {
      if (load === this.lastLoad) {
        await this.exportError(error);
      }
    } finally {
      this.exporting.set(false);
    }
  }

  private async exportError(error: unknown): Promise<void> {
    const code = problemCode(error);
    if (code === 'FORBIDDEN') {
      this.status.set('forbidden');
      return;
    }
    if (code === 'VALIDATION_ERROR' && this.onInvalid()) {
      await this.load();
    }
    this.exportFailed.set(true);
  }

  private async refresh(): Promise<void> {
    const load = ++this.lastLoad;
    try {
      const data = await this.fetch();
      if (load === this.lastLoad) {
        this.data.set(data);
        this.status.set('ready');
      }
    } catch (error) {
      if (load !== this.lastLoad) {
        return;
      }
      const code = problemCode(error);
      if (code === 'VALIDATION_ERROR' && this.onInvalid()) {
        await this.load();
        return;
      }
      this.status.set(code === 'FORBIDDEN' ? 'forbidden' : 'error');
    }
  }
}
