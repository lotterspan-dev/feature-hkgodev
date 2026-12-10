/**
 * Client REST dùng chung (Detail Design 17.2): mọi request đi qua cùng origin /api/v1 (Vite proxy), tự gửi
 * Accept-Language và Bearer token, đọc lỗi application/problem+json thành ApiError.
 */

export const API_BASE = '/api/v1'

export interface FieldError {
  field: string
  message: string
}

/** Lỗi từ server (problem+json có code, detail, correlationId) hoặc lỗi mạng (status 0). */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly detail: string
  readonly correlationId?: string
  readonly errors: FieldError[]

  constructor(status: number, code: string, detail: string, correlationId?: string, errors: FieldError[] = []) {
    super(detail)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.detail = detail
    this.correlationId = correlationId
    this.errors = errors
  }

  fieldError(field: string): string | undefined {
    return this.errors.find((e) => e.field === field)?.message
  }
}

export interface ClientContext {
  language: () => string
  token: () => string | null
  /** Gọi khi server trả 401 cho một request có gửi token: phiên hết hạn, về trang đăng nhập. */
  onUnauthorized: () => void
}

let context: ClientContext = {
  language: () => 'vi',
  token: () => null,
  onUnauthorized: () => {},
}

export function configureClient(next: Partial<ClientContext>): void {
  context = { ...context, ...next }
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT'
  body?: unknown
  query?: Record<string, string | number | boolean | undefined | null>
  idempotencyKey?: string
  signal?: AbortSignal
}

export function buildUrl(path: string, query?: RequestOptions['query']): string {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== null && value !== '') params.set(key, String(value))
  }
  const qs = params.toString()
  return `${API_BASE}${path}${qs ? `?${qs}` : ''}`
}

export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = {
    Accept: 'application/json',
    'Accept-Language': context.language(),
  }
  const token = context.token()
  if (token) headers.Authorization = `Bearer ${token}`
  if (options.idempotencyKey) headers['Idempotency-Key'] = options.idempotencyKey
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'

  let response: Response
  try {
    response = await fetch(buildUrl(path, options.query), {
      method: options.method ?? 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal,
    })
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ApiError(0, 'NETWORK_ERROR', '')
  }

  if (response.status === 401 && token) context.onUnauthorized()
  if (!response.ok) throw await toApiError(response)
  if (response.status === 204) return undefined as T
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export async function toApiError(response: Response): Promise<ApiError> {
  const correlationHeader = response.headers.get('X-Correlation-Id') ?? undefined
  try {
    const body = (await response.json()) as Record<string, unknown>
    const errors = Array.isArray(body.errors)
      ? (body.errors as FieldError[]).filter((e) => typeof e?.field === 'string')
      : []
    return new ApiError(
      response.status,
      typeof body.code === 'string' ? body.code : `HTTP_${response.status}`,
      typeof body.detail === 'string' ? body.detail : '',
      typeof body.correlationId === 'string' ? body.correlationId : correlationHeader,
      errors,
    )
  } catch {
    return new ApiError(response.status, `HTTP_${response.status}`, '', correlationHeader)
  }
}

/** Khóa idempotency mới cho mỗi lần bấm gửi đơn (8.3). */
export function newIdempotencyKey(): string {
  return crypto.randomUUID()
}
