import { Fragment, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'

import { audit } from '../../../api/endpoints'
import { AUDIT_SOURCES, type AuditSource } from '../../../api/types'
import { AsyncView, Field, Pager } from '../../../components/ui'
import { formatDateTime } from '../../../format'
import { currentLanguage } from '../../../i18n'
import { useAsync } from '../../../useAsync'

interface Filter { from: string; to: string; action: string; actorId: string }

/** datetime-local (giờ trình duyệt) → Instant ISO cho tham số from/to. */
const toInstant = (local: string) => (local ? new Date(local).toISOString() : undefined)

/** /admin/audit (17.13): nhật ký theo 4 tab nguồn, lọc theo thời gian, hành động, người làm. Chỉ đọc. */
export function AdminAudit() {
  const { t } = useTranslation()
  const [source, setSource] = useState<AuditSource>('order')
  const [form, setForm] = useState<Filter>({ from: '', to: '', action: '', actorId: '' })
  const [filter, setFilter] = useState<Filter>(form)
  const [page, setPage] = useState(0)
  const [open, setOpen] = useState<string | null>(null)
  const entries = useAsync(() => audit(source, {
    from: toInstant(filter.from), to: toInstant(filter.to), action: filter.action || undefined,
    actorId: filter.actorId || undefined, page, size: 50,
  }), [source, filter, page])
  const lang = currentLanguage()

  const onSubmit = (e: FormEvent) => { e.preventDefault(); setFilter(form); setPage(0) }

  return (
    <section className="stack">
      <h1>{t('admin.audit.title')}</h1>
      <div className="tabs" role="tablist" aria-label={t('admin.audit.source')}>
        {AUDIT_SOURCES.map((s) => (
          <button key={s} role="tab" aria-selected={source === s} onClick={() => { setSource(s); setPage(0) }}>
            {t(`admin.audit.sources.${s}`)}
          </button>
        ))}
      </div>
      <form className="row" onSubmit={onSubmit}>
        <Field id="af" label={t('admin.reports.from')}>
          <input id="af" type="datetime-local" value={form.from} onChange={(e) => setForm({ ...form, from: e.target.value })} />
        </Field>
        <Field id="at" label={t('admin.reports.to')}>
          <input id="at" type="datetime-local" value={form.to} onChange={(e) => setForm({ ...form, to: e.target.value })} />
        </Field>
        <Field id="aa" label={t('admin.audit.action')}>
          <input id="aa" value={form.action} placeholder="ORDER_PAY" onChange={(e) => setForm({ ...form, action: e.target.value.toUpperCase() })} />
        </Field>
        <Field id="ac" label={t('admin.audit.actor')}>
          <input id="ac" value={form.actorId} onChange={(e) => setForm({ ...form, actorId: e.target.value.trim() })} />
        </Field>
        <button className="btn btn-primary">{t('admin.audit.filter')}</button>
      </form>
      <p className="muted">{t('admin.audit.rangeHint')}</p>
      <AsyncView {...entries} isEmpty={(d) => d.content.length === 0} empty={t('admin.audit.empty')}>
        {(data) => (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr><th>{t('admin.audit.time')}</th><th>{t('admin.audit.action')}</th><th>{t('admin.audit.resource')}</th><th>{t('admin.audit.actor')}</th><th /></tr>
                </thead>
                <tbody>
                  {data.content.map((e) => (
                    <Fragment key={e.id}>
                      <tr>
                        <td>{formatDateTime(e.occurredAt, lang)}</td>
                        <td><code>{e.action}</code></td>
                        <td>{e.resourceType}{e.resourceId ? <div className="muted"><small>{e.resourceId}</small></div> : null}</td>
                        <td><small>{e.actorId ?? t('admin.audit.system')}</small></td>
                        <td>
                          <button className="btn btn-sm" aria-expanded={open === e.id} onClick={() => setOpen(open === e.id ? null : e.id)}>
                            {open === e.id ? t('admin.common.close') : t('admin.common.details')}
                          </button>
                        </td>
                      </tr>
                      {open === e.id ? (
                        <tr>
                          <td colSpan={5}>
                            <div className="muted"><small>{t('common.correlationId')}: <code>{e.correlationId ?? '—'}</code></small></div>
                            <pre style={{ whiteSpace: 'pre-wrap', margin: 0 }}>{e.details ?? '—'}</pre>
                          </td>
                        </tr>
                      ) : null}
                    </Fragment>
                  ))}
                </tbody>
              </table>
            </div>
            <Pager page={data.page} size={data.size} hasNext={data.hasNext} onPage={setPage} />
          </>
        )}
      </AsyncView>
    </section>
  )
}
