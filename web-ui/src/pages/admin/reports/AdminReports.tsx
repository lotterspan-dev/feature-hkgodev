import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'

import { dailySales, runDailySales } from '../../../api/endpoints'
import { AsyncView, ErrorBox, Field } from '../../../components/ui'
import { formatVnd, todayVn } from '../../../format'
import { currentLanguage } from '../../../i18n'
import { useAction, useAsync } from '../../../useAsync'

/** /admin/reports (17.10): doanh thu theo SKU từ daily_sales (ngày theo giờ Việt Nam), chạy lại dailySalesJob. */
export function AdminReports() {
  const { t } = useTranslation()
  const [range, setRange] = useState({ from: todayVn(-7), to: todayVn(-1) })
  const [query, setQuery] = useState(range)
  const [jobDate, setJobDate] = useState(todayVn(-1))
  const [jobStatus, setJobStatus] = useState('')
  const report = useAsync(() => dailySales(query.from, query.to), [query])
  const job = useAction()
  const lang = currentLanguage()

  const onRun = async (e: FormEvent) => {
    e.preventDefault()
    setJobStatus('')
    const result = await job.run(() => runDailySales(jobDate))
    if (result) {
      setJobStatus(result.status)
      report.reload()
    }
  }

  const totalUnits = report.data?.reduce((s, r) => s + r.units, 0) ?? 0
  const totalRevenue = report.data?.reduce((s, r) => s + r.revenueVnd, 0) ?? 0

  return (
    <section className="stack">
      <h1>{t('admin.reports.title')}</h1>
      <form className="row" onSubmit={(e) => { e.preventDefault(); setQuery(range) }}>
        <Field id="from" label={t('admin.reports.from')}>
          <input id="from" type="date" value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} />
        </Field>
        <Field id="to" label={t('admin.reports.to')}>
          <input id="to" type="date" value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} />
        </Field>
        <button className="btn btn-primary">{t('admin.reports.view')}</button>
      </form>
      <AsyncView {...report} isEmpty={(d) => d.length === 0} empty={t('admin.reports.empty')}>
        {(rows) => (
          <div className="table-wrap">
            <table>
              <thead>
                <tr><th>{t('admin.reports.date')}</th><th>SKU</th><th className="num">{t('admin.reports.units')}</th><th className="num">{t('admin.reports.revenue')}</th></tr>
              </thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={`${r.salesDate}-${r.sku}`}>
                    <td>{r.salesDate}</td><td>{r.sku}</td><td className="num">{r.units}</td>
                    <td className="num">{formatVnd(r.revenueVnd, lang)}</td>
                  </tr>
                ))}
              </tbody>
              <tfoot>
                <tr><th colSpan={2}>{t('admin.reports.total')}</th><th className="num">{totalUnits}</th><th className="num">{formatVnd(totalRevenue, lang)}</th></tr>
              </tfoot>
            </table>
          </div>
        )}
      </AsyncView>
      <form className="card row" onSubmit={onRun}>
        <Field id="jobDate" label={t('admin.reports.jobDate')}>
          <input id="jobDate" type="date" value={jobDate} onChange={(e) => setJobDate(e.target.value)} required />
        </Field>
        <button className="btn" disabled={job.busy}>{job.busy ? t('common.sending') : t('admin.reports.rerun')}</button>
        {jobStatus ? <span role="status" className="muted">{t('admin.reports.jobStatus', { status: jobStatus })}</span> : null}
      </form>
      <ErrorBox error={job.error} />
    </section>
  )
}
