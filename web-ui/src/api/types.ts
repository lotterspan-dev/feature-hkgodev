/** Kiểu dữ liệu theo DTO của 4 service (Detail Design 6.1–6.4). Tiền là số nguyên VND, hậu tố Vnd. */

export type Role = 'CUSTOMER' | 'ADMIN'
export type Language = 'vi' | 'en'

export interface TokenResponse { accessToken: string; tokenType: string; expiresIn: number }
export interface UserResponse { id: string; email: string; fullName: string; roles: Role[] }

export interface Page<T> { content: T[]; page: number; size: number; totalElements: number }

export interface ProductSummary {
  id: string; categoryId: string; name: string; imageUrl: string | null; active: boolean
  priceFromVnd: number | null; available: number
}
export interface Translation { name: string; description: string | null }
export interface VariantView {
  id: string; sku: string; attributes: Record<string, string>; imageUrl: string | null; priceVnd: number; active: boolean
  available: number
}
export interface ProductDetail {
  id: string; categoryId: string; name: string; description: string | null; imageUrl: string | null; active: boolean
  translations: Partial<Record<Language, Translation>>; variants: VariantView[]
}
export interface VariantLookup { variantId: string; sku: string; priceVnd: number; active: boolean; productName: string }
export interface CategoryView {
  id: string; parentId: string | null; name: string; active: boolean; names: Partial<Record<Language, string>>
}

export interface InventoryResponse {
  variantId: string; sku: string; onHand: number; reserved: number; available: number; version: number
}

export type OrderStatus = 'PENDING' | 'RESERVED' | 'PAID' | 'SHIPPED' | 'CANCELLED'
export const ORDER_STATUSES: OrderStatus[] = ['PENDING', 'RESERVED', 'PAID', 'SHIPPED', 'CANCELLED']

export interface OrderItem {
  variantId: string; sku: string; productName: string; quantity: number; unitPriceVnd: number; lineTotalVnd: number
}
export interface OrderResponse {
  id: string; status: OrderStatus; subtotalVnd: number; discountVnd: number; totalVnd: number
  promoCode: string | null; shippingName: string; shippingPhone: string; shippingAddress: string; locale: string
  expiresAt: string | null; cancelReason: string | null; createdAt: string; updatedAt: string; items: OrderItem[]
}
export interface OrderAccepted { orderId: string; status: OrderStatus }

export interface DailySales { salesDate: string; sku: string; units: number; revenueVnd: number }

export type AuditSource = 'identity' | 'catalog' | 'inventory' | 'order'
export const AUDIT_SOURCES: AuditSource[] = ['identity', 'catalog', 'inventory', 'order']
export interface AuditEntry {
  id: string; occurredAt: string; actorId: string | null; action: string; resourceType: string
  resourceId: string | null; details: string | null; correlationId: string | null
}
export interface AuditPage { content: AuditEntry[]; page: number; size: number; hasNext: boolean }
