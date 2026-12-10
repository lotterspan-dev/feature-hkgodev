import { api, newIdempotencyKey } from './client'
import type {
  AuditPage, AuditSource, CategoryView, DailySales, InventoryResponse, Language, OrderAccepted, OrderResponse,
  OrderStatus, Page, ProductDetail, ProductSummary, Role, TokenResponse, Translation, UserResponse, VariantLookup,
} from './types'

/** Một hàm cho mỗi endpoint đang dùng ở giao diện (17.1). Đường dẫn là phần sau /api/v1. */

// identity
export const login = (email: string, password: string) =>
  api<TokenResponse>('/auth/login', { method: 'POST', body: { email, password } })
export const register = (email: string, password: string, fullName: string) =>
  api<UserResponse>('/auth/register', { method: 'POST', body: { email, password, fullName } })
export const me = () => api<UserResponse>('/auth/me')
export const setRoles = (userId: string, roles: Role[]) =>
  api<UserResponse>(`/users/${userId}/roles`, { method: 'PUT', body: { roles } })

// catalog
export const listProducts = (q: { page?: number; size?: number; categoryId?: string; q?: string; includeInactive?: boolean }) =>
  api<Page<ProductSummary>>('/products', { query: q })
export const getProduct = (id: string, includeInactive = false) =>
  api<ProductDetail>(`/products/${id}`, { query: { includeInactive: includeInactive || undefined } })
export const lookupVariants = (ids: string[]) => api<VariantLookup[]>('/variants', { query: { ids: ids.join(',') } })
export const listCategories = (includeInactive = false) =>
  api<CategoryView[]>('/categories', { query: { includeInactive: includeInactive || undefined } })

type Translations<T> = Partial<Record<Language, T>>
export const createCategory = (translations: Translations<{ name: string }>, parentId?: string | null) =>
  api<{ id: string }>('/categories', { method: 'POST', body: { parentId: parentId ?? null, translations } })
export const createProduct = (categoryId: string, imageUrl: string | null, translations: Translations<Translation>) =>
  api<{ id: string }>('/products', { method: 'POST', body: { categoryId, imageUrl, translations } })
// PATCH của catalog trả body rỗng: các hàm dưới trả true để phân biệt thành công với lỗi trong useAction.
const done = () => true as const
export const updateProduct = (id: string, categoryId: string, imageUrl: string | null, translations: Translations<Translation>) =>
  api<void>(`/products/${id}`, { method: 'PATCH', body: { categoryId, imageUrl, translations } }).then(done)
export const setProductActive = (id: string, active: boolean) =>
  api<void>(`/products/${id}/active`, { method: 'PATCH', body: { active } }).then(done)
export const createVariant = (productId: string, sku: string, attributes: Record<string, string>, priceVnd: number, imageUrl: string | null) =>
  api<{ id: string }>(`/products/${productId}/variants`, { method: 'POST', body: { sku, attributes, priceVnd, imageUrl } })
export const setVariantPrice = (id: string, priceVnd: number) =>
  api<void>(`/variants/${id}/price`, { method: 'PATCH', body: { priceVnd } }).then(done)
export const setVariantActive = (id: string, active: boolean) =>
  api<void>(`/variants/${id}/active`, { method: 'PATCH', body: { active } }).then(done)

// inventory
export const getInventory = (variantId: string) => api<InventoryResponse>(`/inventory/${variantId}`)
export const receiveStock = (variantId: string, quantity: number, sku: string) =>
  api<InventoryResponse>(`/inventory/${variantId}/receipts`, { method: 'POST', body: { quantity, sku } })
export const adjustStock = (variantId: string, newOnHand: number, reason: string, version: number) =>
  api<InventoryResponse>(`/inventory/${variantId}/adjustments`, { method: 'POST', body: { newOnHand, reason, version } })

// order
export interface PlaceOrder {
  items: { variantId: string; quantity: number }[]
  promoCode?: string
  shippingName: string
  shippingPhone: string
  shippingAddress: string
}
export const placeOrder = (order: PlaceOrder, idempotencyKey = newIdempotencyKey()) =>
  api<OrderAccepted>('/orders', { method: 'POST', body: order, idempotencyKey })
export const getOrder = (id: string) => api<OrderResponse>(`/orders/${id}`)
export const myOrders = (page = 0, size = 20) => api<Page<OrderResponse>>('/orders', { query: { page, size } })
export const payOrder = (id: string) => api<OrderResponse>(`/orders/${id}/pay`, { method: 'POST' })
export const cancelOrder = (id: string, reason?: string) =>
  api<OrderResponse>(`/orders/${id}/cancel`, { method: 'POST', body: reason ? { reason } : {} })
export const shipOrder = (id: string) => api<OrderResponse>(`/orders/${id}/ship`, { method: 'POST' })
export const adminOrders = (status: OrderStatus | '', page = 0, size = 20) =>
  api<Page<OrderResponse>>('/admin/orders', { query: { status, page, size } })
export const dailySales = (from?: string, to?: string) =>
  api<DailySales[]>('/admin/reports/daily-sales', { query: { from, to } })
export const runDailySales = (date?: string) =>
  api<{ status: string }>('/admin/jobs/daily-sales', { method: 'POST', query: { date } })

// audit: Vite proxy ghi /api/v1/audit/{service} thành /admin/audit của service đó (6.10)
export const audit = (source: AuditSource, q: { from?: string; to?: string; action?: string; actorId?: string; page?: number; size?: number }) =>
  api<AuditPage>(`/audit/${source}`, { query: q })
