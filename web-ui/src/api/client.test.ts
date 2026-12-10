import { afterEach, describe, expect, it, vi } from 'vitest'

import { api, configureClient, buildUrl } from './client'

function respond(status: number, body?: unknown, headers: Record<string, string> = {}) {
  return vi.fn(async (_url: string, _init: RequestInit) => new Response(body === undefined ? null : JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/problem+json', ...headers },
  }))
}

afterEach(() => vi.unstubAllGlobals())

describe('api client (17.2)', () => {
  it('sends Accept-Language, Bearer token and Idempotency-Key on the same origin', async () => {
    const fetch = respond(202, { orderId: 'o1', status: 'PENDING' })
    vi.stubGlobal('fetch', fetch)
    configureClient({ language: () => 'en', token: () => 'tok', onUnauthorized: () => {} })

    await api('/orders', { method: 'POST', body: { items: [] }, idempotencyKey: 'k-1' })

    const [url, init] = fetch.mock.calls[0]
    expect(url).toBe('/api/v1/orders')
    expect(init.headers).toMatchObject({
      'Accept-Language': 'en', Authorization: 'Bearer tok', 'Idempotency-Key': 'k-1', 'Content-Type': 'application/json',
    })
  })

  it('turns problem+json into ApiError with code, detail, correlationId and field errors', async () => {
    vi.stubGlobal('fetch', respond(400, {
      code: 'VALIDATION_FAILED', detail: 'Dữ liệu không hợp lệ', correlationId: 'c-1',
      errors: [{ field: 'shippingPhone', message: 'Số điện thoại sai' }],
    }))
    configureClient({ language: () => 'vi', token: () => null })

    const error = await api('/orders', { method: 'POST', body: {} }).catch((e: unknown) => e)

    expect(error).toMatchObject({ status: 400, code: 'VALIDATION_FAILED', detail: 'Dữ liệu không hợp lệ', correlationId: 'c-1' })
    expect((error as { fieldError: (f: string) => string }).fieldError('shippingPhone')).toBe('Số điện thoại sai')
  })

  it('calls onUnauthorized for 401 only when a token was sent (wrong password is not an expired session)', async () => {
    const onUnauthorized = vi.fn()
    vi.stubGlobal('fetch', respond(401, { code: 'UNAUTHENTICATED' }))

    configureClient({ token: () => null, onUnauthorized })
    await api('/auth/login', { method: 'POST', body: {} }).catch(() => {})
    expect(onUnauthorized).not.toHaveBeenCalled()

    configureClient({ token: () => 'expired' })
    await api('/orders').catch(() => {})
    expect(onUnauthorized).toHaveBeenCalledOnce()
  })

  it('reports network failures as status 0 and falls back to the correlation header for non-JSON errors', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new TypeError('offline') }))
    await expect(api('/products')).rejects.toMatchObject({ status: 0, code: 'NETWORK_ERROR' })

    vi.stubGlobal('fetch', vi.fn(async () => new Response('<html>bad gateway</html>', { status: 502, headers: { 'X-Correlation-Id': 'c-9' } })))
    await expect(api('/products')).rejects.toMatchObject({ status: 502, code: 'HTTP_502', correlationId: 'c-9' })
  })

  it('drops empty query values', () => {
    expect(buildUrl('/admin/orders', { status: '', page: 0, size: 20, x: undefined })).toBe('/api/v1/admin/orders?page=0&size=20')
  })
})
