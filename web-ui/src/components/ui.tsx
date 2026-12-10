import { type FormEvent, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'

import type { ApiError } from '../api/client'
import { colorCode, COLOR_HEX } from '../attributes'
import type { OrderStatus } from '../api/types'

/** Hộp lỗi chung: thông điệp theo mã lỗi (đã dịch), detail của server và correlationId để tra log (17.2). */
export function ErrorBox({ error }: { error: ApiError | undefined }) {
  const { t } = useTranslation()
  if (!error) return null
  // detail đã được server dịch theo Accept-Language; bản dịch phía client chỉ dùng khi không có detail.
  const message = error.status === 0 ? t('error.NETWORK_ERROR')
    : error.status === 403 ? t('error.FORBIDDEN')
    : error.detail || t(`error.${error.code}`, { defaultValue: t('error.UNKNOWN') })
  return (
    <div className="alert alert-error" role="alert">
      <strong>{message}</strong>
      {error.errors.length > 0 ? (
        <ul>{error.errors.map((e, i) => <li key={i}>{e.message}</li>)}</ul>
      ) : null}
      {error.correlationId ? <small>{t('common.correlationId')}: <code>{error.correlationId}</code></small> : null}
    </div>
  )
}

interface ViewProps<T> {
  data: T | undefined
  error: ApiError | undefined
  loading: boolean
  isEmpty?: (data: T) => boolean
  empty?: ReactNode
  children: (data: T) => ReactNode
}

/** Bốn trạng thái của mỗi màn hình: đang tải, có dữ liệu, rỗng, lỗi (17.2). */
export function AsyncView<T>({ data, error, loading, isEmpty, empty, children }: ViewProps<T>) {
  const { t } = useTranslation()
  if (error && data === undefined) return <ErrorBox error={error} />
  if (data === undefined) {
    return loading ? <div className="skeleton" aria-busy="true" aria-label={t('common.loading')} /> : null
  }
  return (
    <>
      {error ? <ErrorBox error={error} /> : null}
      {isEmpty?.(data) ? <p className="muted">{empty ?? t('common.empty')}</p> : children(data)}
    </>
  )
}

/** Ảnh sản phẩm: giữ tỉ lệ khung (không giật bố cục), tải lười, và hiện khung giữ chỗ khi thiếu hoặc lỗi ảnh. */
export function ProductImage({ src, alt, className = '' }: { src: string | null | undefined; alt: string; className?: string }) {
  const { t } = useTranslation()
  const [failed, setFailed] = useState<string | null>(null)
  if (!src || failed === src) {
    return <div className={`img-frame img-empty ${className}`} role="img" aria-label={alt || t('product.noPhoto')}><span>{t('product.noPhoto')}</span></div>
  }
  return (
    <div className={`img-frame ${className}`}>
      <img src={src} alt={alt} loading="lazy" decoding="async" onError={() => setFailed(src)} />
    </div>
  )
}

const STATUS_CLASS: Record<OrderStatus, string> = {
  PENDING: 'badge-warn', RESERVED: 'badge-warn', PAID: 'badge-ok', SHIPPED: 'badge-ok', CANCELLED: 'badge-bad',
}

export function StatusBadge({ status }: { status: OrderStatus }) {
  const { t } = useTranslation()
  return <span className={`badge ${STATUS_CLASS[status]}`}>{t(`order.status.${status}`)}</span>
}

export function Field({ label, error, children, id }: { label: string; error?: string; children: ReactNode; id: string }) {
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {children}
      {error ? <span className="field-error" id={`${id}-error`}>{error}</span> : null}
    </div>
  )
}

export function Pager({ page, size, total, hasNext, onPage }: {
  page: number; size: number; total?: number; hasNext?: boolean; onPage: (page: number) => void
}) {
  const { t } = useTranslation()
  const last = total === undefined ? !hasNext : (page + 1) * size >= total
  return (
    <nav className="btn-group" aria-label={t('common.pagination')}>
      <button className="btn btn-sm" disabled={page === 0} onClick={() => onPage(page - 1)}>{t('common.prev')}</button>
      <span className="muted">
        {total === undefined
          ? t('common.page', { page: page + 1 })
          : `${t('common.pageOf', { page: page + 1, pages: Math.max(1, Math.ceil(total / size)) })} · ${t('common.total', { count: total })}`}
      </span>
      <button className="btn btn-sm" disabled={last} onClick={() => onPage(page + 1)}>{t('common.next')}</button>
    </nav>
  )
}

/** Công tắc bật/tắt: thay cho cặp "nhãn trạng thái + nút ẩn/hiện". */
export function Switch({ checked, onChange, label, hideLabel, disabled }: {
  checked: boolean; onChange: () => void; label: string; hideLabel?: boolean; disabled?: boolean
}) {
  return (
    <label className="switch">
      <input type="checkbox" role="switch" checked={checked} onChange={onChange} disabled={disabled} />
      <span aria-hidden="true" />
      <em className={hideLabel ? 'sr-only' : undefined}>{label}</em>
    </label>
  )
}

/** Chấm màu cho tên màu đã biết; tên lạ thì không vẽ. */
export function ColorSwatch({ value }: { value: string }) {
  const code = colorCode(value)
  return code ? <span className="swatch" style={{ background: COLOR_HEX[code] }} aria-hidden="true" /> : null
}

/** Ô tìm kiếm dùng chung (trang sản phẩm và quản trị). Gửi khi bấm Enter hoặc nút Tìm. */
export function SearchBar({ value, onSearch }: { value: string; onSearch: (q: string) => void }) {
  const { t } = useTranslation()
  return (
    <form className="search" role="search" key={value} onSubmit={(e: FormEvent<HTMLFormElement>) => {
      e.preventDefault()
      onSearch(String(new FormData(e.currentTarget).get('q') ?? '').trim())
    }}>
      <input type="search" name="q" aria-label={t('product.searchLabel')} defaultValue={value} maxLength={100}
        placeholder={t('product.search')} />
      <button className="btn" type="submit">{t('product.searchBtn')}</button>
      {value ? <button className="btn btn-ghost-dark" type="button" onClick={() => onSearch('')}>{t('product.clear')}</button> : null}
    </form>
  )
}
