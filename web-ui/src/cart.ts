import { useSyncExternalStore } from 'react'

/**
 * Giỏ hàng ở localStorage (17.2): không có API giỏ; giá lưu ở đây chỉ để tham khảo, giá chính thức do
 * order-service chụp lúc tạo đơn.
 */
export interface CartLine {
  variantId: string
  productId: string
  productName: string
  /** Giỏ cũ trong localStorage chưa có trường này. */
  imageUrl?: string | null
  sku: string
  attributes: Record<string, string>
  priceVnd: number
  quantity: number
}

const STORAGE_KEY = 'shopflow.cart'
export const MAX_QUANTITY = 100
export const MAX_LINES = 50
const listeners = new Set<() => void>()
let cache: CartLine[] | null = null

function read(): CartLine[] {
  if (cache) return cache
  try {
    const parsed = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '[]') as CartLine[]
    cache = Array.isArray(parsed) ? parsed : []
  } catch {
    cache = []
  }
  return cache
}

function write(lines: CartLine[]): void {
  cache = lines
  localStorage.setItem(STORAGE_KEY, JSON.stringify(lines))
  listeners.forEach((l) => l())
}

export const cart = {
  lines: read,
  add(line: Omit<CartLine, 'quantity'>, quantity = 1): void {
    const lines = read()
    const existing = lines.find((l) => l.variantId === line.variantId)
    if (existing) {
      write(lines.map((l) => (l === existing ? { ...l, quantity: Math.min(MAX_QUANTITY, l.quantity + quantity) } : l)))
    } else if (lines.length < MAX_LINES) {
      write([...lines, { ...line, quantity: Math.min(MAX_QUANTITY, quantity) }])
    }
  },
  setQuantity(variantId: string, quantity: number): void {
    const q = Math.max(1, Math.min(MAX_QUANTITY, Math.floor(quantity) || 1))
    write(read().map((l) => (l.variantId === variantId ? { ...l, quantity: q } : l)))
  },
  /** Cập nhật giá hiển thị theo GET /variants?ids=. */
  refreshPrices(prices: Map<string, number>): void {
    write(read().map((l) => (prices.has(l.variantId) ? { ...l, priceVnd: prices.get(l.variantId)! } : l)))
  },
  remove(variantIds: string[]): void {
    write(read().filter((l) => !variantIds.includes(l.variantId)))
  },
  clear(): void {
    write([])
  },
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener)
  const onStorage = (e: StorageEvent) => {
    if (e.key === STORAGE_KEY) {
      cache = null
      listener()
    }
  }
  window.addEventListener('storage', onStorage)
  return () => {
    listeners.delete(listener)
    window.removeEventListener('storage', onStorage)
  }
}

export function useCart(): CartLine[] {
  return useSyncExternalStore(subscribe, read)
}
