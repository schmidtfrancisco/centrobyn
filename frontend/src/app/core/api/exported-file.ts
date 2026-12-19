import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';

/** Un archivo generado por la API. */
export interface ExportedFile {
  name: string;
  content: Blob;
}

/** Pide un archivo. Los errores llegan como Problem Details, igual que en los demás pedidos. */
export async function fetchFile(
  http: HttpClient,
  url: string,
  params: HttpParams,
  fallbackName: string,
): Promise<ExportedFile> {
  try {
    const response = await firstValueFrom(
      http.get(url, { params, responseType: 'blob', observe: 'response' }),
    );
    const disposition = response.headers.get('Content-Disposition') ?? '';
    return {
      name: /filename="([^"]+)"/.exec(disposition)?.[1] ?? fallbackName,
      content: response.body!,
    };
  } catch (error) {
    throw await withJsonBody(error);
  }
}

/** Descarga el archivo con su nombre, como si se hubiera tocado un link. */
export function download(file: ExportedFile): void {
  const url = URL.createObjectURL(file.content);
  const link = document.createElement('a');
  link.href = url;
  link.download = file.name;
  document.body.append(link);
  link.click();
  link.remove();
  // Se libera después: algunos navegadores empiezan la descarga un instante más tarde.
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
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
