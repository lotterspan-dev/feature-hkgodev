import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'

import { myOrders } from '../../api/endpoints'
import { AsyncView, Pager, StatusBadge } from '../../components/ui'
import { formatDateTime, formatVnd } from '../../format'
import { currentLanguage } from '../../i18n'
import { useAsync } from '../../useAsync'

/** /orders (17.11): lịch sử đơn của khách, mới nhất trước. */
export function OrderList() {
  const { t } = useTranslation()
  const [page, setPage] = useState(0)
  const orders = useAsync(() => myOrders(page, 20), [page])
  const lang = currentLanguage()

  return (
    <section className="stack">
      <h1>{t('order.historyTitle')}</h1>
      <AsyncView {...orders} isEmpty={(d) => d.content.length === 0} empty={t('order.none')}>
        {(data) => (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>{t('order.createdAt')}</th>
                    <th>{t('order.items')}</th>
                    <th className="num">{t('order.total')}</th>
                    <th>{t('order.statusLabel')}</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((o) => (
                    <tr key={o.id}>
                      <td><Link to={`/orders/${o.id}`}>{formatDateTime(o.createdAt, lang)}</Link></td>
                      <td>{o.items.map((i) => `${i.productName} × ${i.quantity}`).join(', ')}</td>
                      <td className="num price">{formatVnd(o.totalVnd, lang)}</td>
                      <td><StatusBadge status={o.status} /></td>
                    </tr>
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
