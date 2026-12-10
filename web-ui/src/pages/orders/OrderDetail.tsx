import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'

import { cancelOrder, getOrder, payOrder } from '../../api/endpoints'
import type { OrderResponse } from '../../api/types'
import { AsyncView, ErrorBox, StatusBadge } from '../../components/ui'
import { formatDateTime, formatVnd } from '../../format'
import { currentLanguage } from '../../i18n'
import { useAction, useAsync } from '../../useAsync'

const POLL_MS = 1000

/**
 * /orders/:id (17.6): đặt hàng là bất đồng bộ (202 rồi PENDING), nên hỏi lại mỗi 1 giây cho tới RESERVED hoặc
 * CANCELLED. RESERVED: thanh toán trước expiresAt; bị từ chối (402) thì đơn vẫn RESERVED, hàng vẫn được giữ.
 */
export function OrderDetail() {
  const { id = '' } = useParams()
  const { t } = useTranslation()
  const order = useAsync(() => getOrder(id), [id])
  const [latest, setLatest] = useState<OrderResponse>()
  const action = useAction()
  const lang = currentLanguage()
  const current = latest && order.data && latest.updatedAt >= order.data.updatedAt ? latest : order.data

  useEffect(() => {
    if (current?.status !== 'PENDING') return
    const timer = window.setInterval(() => {
      getOrder(id).then(setLatest).catch(() => {})
    }, POLL_MS)
    return () => window.clearInterval(timer)
  }, [id, current?.status])

  const pay = async () => {
    const result = await action.run(() => payOrder(id))
    if (result) setLatest(result)
    else order.reload()
  }
  const cancel = async () => {
    if (!window.confirm(t('order.confirmCancel'))) return
    const result = await action.run(() => cancelOrder(id))
    if (result) setLatest(result)
  }

  return (
    <section className="stack">
      <Link to="/orders">← {t('order.historyTitle')}</Link>
      <AsyncView data={current} error={order.error} loading={order.loading}>
        {(o) => (
          <>
            <div className="row" style={{ justifyContent: 'space-between', alignItems: 'center' }}>
              <h1 style={{ margin: 0 }}>{t('order.detailTitle')}</h1>
              <StatusBadge status={o.status} />
            </div>
            <div aria-live="polite">
              <StatusMessage order={o} />
            </div>
            <ErrorBox error={action.error} />
            <div className="btn-group">
              {o.status === 'RESERVED' ? (
                <button className="btn btn-accent" disabled={action.busy} onClick={pay}>
                  {action.busy ? t('common.sending') : t('order.pay', { total: formatVnd(o.totalVnd, lang) })}
                </button>
              ) : null}
              {o.status === 'PENDING' || o.status === 'RESERVED' || o.status === 'PAID' ? (
                <button className="btn btn-danger" disabled={action.busy} onClick={cancel}>{t('order.cancel')}</button>
              ) : null}
            </div>
            <OrderSummary order={o} />
          </>
        )}
      </AsyncView>
    </section>
  )
}

function StatusMessage({ order }: { order: OrderResponse }) {
  const { t } = useTranslation()
  const lang = currentLanguage()
  switch (order.status) {
    case 'PENDING':
      return <div className="alert alert-info" role="status">{t('order.pendingHint')}</div>
    case 'RESERVED':
      return (
        <div className="alert alert-info" role="status">
          {t('order.reservedHint', { time: order.expiresAt ? formatDateTime(order.expiresAt, lang) : '—' })}
        </div>
      )
    case 'CANCELLED':
      return (
        <div className="alert alert-warn" role="status">
          {t(`order.cancelReason.${order.cancelReason}`, { defaultValue: order.cancelReason ?? '' })}
        </div>
      )
    default:
      return null
  }
}

/** Chi tiết đơn: dòng hàng với giá đã chụp lúc tạo đơn, tổng, giảm giá, thông tin nhận hàng. */
export function OrderSummary({ order }: { order: OrderResponse }) {
  const { t } = useTranslation()
  const lang = currentLanguage()
  return (
    <>
      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th>{t('cart.product')}</th>
              <th>SKU</th>
              <th className="num">{t('product.price')}</th>
              <th className="num">{t('cart.quantity')}</th>
              <th className="num">{t('cart.lineTotal')}</th>
            </tr>
          </thead>
          <tbody>
            {order.items.map((i) => (
              <tr key={i.variantId}>
                <td>{i.productName}</td>
                <td>{i.sku}</td>
                <td className="num">{formatVnd(i.unitPriceVnd, lang)}</td>
                <td className="num">{i.quantity}</td>
                <td className="num">{formatVnd(i.lineTotalVnd, lang)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <dl className="card" style={{ display: 'grid', gridTemplateColumns: 'max-content 1fr', gap: 'var(--space-xs) var(--space-md)', margin: 0 }}>
        <dt>{t('order.subtotal')}</dt><dd className="price" style={{ margin: 0 }}>{formatVnd(order.subtotalVnd, lang)}</dd>
        <dt>{t('order.discount')}</dt><dd style={{ margin: 0 }}>{formatVnd(order.discountVnd, lang)}{order.promoCode ? ` (${order.promoCode})` : ''}</dd>
        <dt>{t('order.total')}</dt><dd className="price" style={{ margin: 0 }}>{formatVnd(order.totalVnd, lang)}</dd>
        <dt>{t('cart.shippingName')}</dt><dd style={{ margin: 0 }}>{order.shippingName} · {order.shippingPhone}</dd>
        <dt>{t('cart.shippingAddress')}</dt><dd style={{ margin: 0 }}>{order.shippingAddress}</dd>
        <dt>{t('order.locale')}</dt><dd style={{ margin: 0 }}>{order.locale.toUpperCase()}</dd>
        <dt>{t('order.createdAt')}</dt><dd style={{ margin: 0 }}>{formatDateTime(order.createdAt, lang)}</dd>
      </dl>
    </>
  )
}
