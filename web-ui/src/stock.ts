import { useEffect, useState } from 'react'

import { API_BASE } from './api/client'

/**
 * Tồn kho trực tiếp qua SSE GET /stock/stream (catalog, 7.4): sự kiện "stock" {variantId, available}.
 * Số tồn chỉ là gợi ý (stock_view, nhất quán cuối cùng); giữ hàng thật do inventory quyết định.
 */
export function useLiveStock(): Map<string, number> {
  const [live, setLive] = useState<Map<string, number>>(() => new Map())
  useEffect(() => {
    const source = new EventSource(`${API_BASE}/stock/stream`)
    const onStock = (event: MessageEvent<string>) => {
      try {
        const update = JSON.parse(event.data) as { variantId: string; available: number }
        setLive((prev) => new Map(prev).set(update.variantId, update.available))
      } catch {
        // bỏ qua sự kiện hỏng; EventSource tự nối lại khi mất kết nối
      }
    }
    source.addEventListener('stock', onStock)
    return () => {
      source.removeEventListener('stock', onStock)
      source.close()
    }
  }, [])
  return live
}
