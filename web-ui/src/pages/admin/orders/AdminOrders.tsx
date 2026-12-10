import { useState } from 'react'
import { useTranslation } from 'react-i18next'

import { adminOrders, cancelOrder, shipOrder } from '../../../api/endpoints'
import { ORDER_STATUSES, type OrderResponse, type OrderStatus } from '../../../api/types'
import { AsyncView, ErrorBox, Field, Pager, StatusBadge } from '../../../components/ui'
import { formatDateTime, formatVnd } from '../../../format'
import { currentLanguage } from '../../../i18n'
import { OrderSummary } from '../../orders/OrderDetail'
import { useAction, useAsync } from '../../../useAsync'

/** /admin/orders (17.9): lọc theo trạng thái, xem thông tin nhận hàng, giao (PAID) hoặc hủy kèm lý do bắt buộc. */
export function AdminOrders() {
  const { t } = useTranslation()
  const [status, setStatus] = useState<OrderStatus | ''>('')
  const [page, setPage] = useState(0)
  const [open, setOpen] = useState<string | null>(null)
  const orders = useAsync(() => adminOrders(status, page, 20), [status, page])
  const lang = currentLanguage()

  return (
    <section className="stack">
      <h1>{t('admin.orders.title')}</h1>
      <Field id="status" label={t('order.statusLabel')}>
        <select id="status" value={status} onChange={(e) => { setStatus(e.target.value as OrderStatus | ''); setPage(0) }}>
          <option value="">{t('admin.orders.allStatuses')}</option>
          {ORDER_STATUSES.map((s) => <option key={s} value={s}>{t(`order.status.${s}`)}</option>)}
        </select>
      </Field>
      <AsyncView {...orders} isEmpty={(d) => d.content.length === 0} empty={t('order.none')}>
        {(data) => (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>{t('order.createdAt')}</th><th>{t('cart.shippingName')}</th>
                    <th className="num">{t('order.total')}</th><th>{t('order.statusLabel')}</th><th />
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((o) => (
                    <OrderRow key={o.id} order={o} open={open === o.id} lang={lang}
                      onToggle={() => setOpen(open === o.id ? null : o.id)} onChanged={orders.reload} />
                  ))}
                </tbody>
              </table>
            </div>
            <Pager page={data.page} size={data.size} total={data.totalElements} onPage={setPage} />
          </>
        )}
      </AsyncView>
    </section>
  )
}

function OrderRow({ order, open, lang, onToggle, onChanged }: {
  order: OrderResponse; open: boolean; lang: 'vi' | 'en'; onToggle: () => void; onChanged: () => void
}) {
  const { t } = useTranslation()
  const [reason, setReason] = useState('')
  const action = useAction()
  const ship = async () => { if (await action.run(() => shipOrder(order.id))) onChanged() }
  const cancel = async () => { if (await action.run(() => cancelOrder(order.id, reason.trim()))) onChanged() }
  const cancellable = order.status === 'PENDING' || order.status === 'RESERVED' || order.status === 'PAID'

  return (
    <>
      <tr>
        <td>{formatDateTime(order.createdAt, lang)}</td>
        <td>{order.shippingName}</td>
        <td className="num price">{formatVnd(order.totalVnd, lang)}</td>
        <td><StatusBadge status={order.status} /></td>
        <td><button className="btn btn-sm" aria-expanded={open} onClick={onToggle}>{open ? t('admin.common.close') : t('admin.common.details')}</button></td>
      </tr>
      {open ? (
        <tr>
          <td colSpan={5}>
            <div className="stack">
              <OrderSummary order={order} />
              <ErrorBox error={action.error} />
              <div className="row">
                {order.status === 'PAID' ? (
                  <button className="btn btn-primary" disabled={action.busy} onClick={ship}>{t('admin.orders.ship')}</button>
                ) : null}
                {cancellable ? (
                  <>
                    <Field id={`reason-${order.id}`} label={t('admin.orders.cancelReason')} error={action.error?.fieldError('reason')}>
                      <input id={`reason-${order.id}`} value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} />
                    </Field>
                    <button className="btn btn-danger" disabled={action.busy || !reason.trim()} onClick={cancel}>
                      {t('order.cancel')}
                    </button>
                  </>
                ) : null}
              </div>
            </div>
          </td>
        </tr>
      ) : null}
    </>
  )
}
