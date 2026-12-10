import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'

import { listProducts } from '../api/endpoints'
import type { ProductDetail, VariantView } from '../api/types'
import { attributeValueLabel } from '../attributes'
import { formatVnd } from '../format'
import { currentLanguage } from '../i18n'
import { useAsync } from '../useAsync'
import { AsyncView, ColorSwatch, Pager, ProductImage, SearchBar } from './ui'

/** Cột trái của các màn quản trị: tìm theo tên, chọn một sản phẩm (gồm cả sản phẩm ẩn), phân trang. */
export function ProductPicker({ selected, onSelect, version = 0 }: {
  selected: string | null; onSelect: (id: string) => void; version?: number
}) {
  const { t, i18n } = useTranslation()
  const [page, setPage] = useState(0)
  const [q, setQ] = useState('')
  const products = useAsync(
    () => listProducts({ page, size: 12, q: q || undefined, includeInactive: true }), [page, q, version, i18n.language])
  const lang = currentLanguage()

  return (
    <aside className="stack">
      <SearchBar value={q} onSearch={(next) => { setQ(next); setPage(0) }} />
      <AsyncView {...products} isEmpty={(d) => d.content.length === 0}
        empty={q ? t('product.noResults', { q }) : t('product.empty')}>
        {(data) => (
          <>
            <ul className="pick-list">
              {data.content.map((p) => (
                <li key={p.id}>
                  <button type="button" aria-current={selected === p.id} onClick={() => onSelect(p.id)}>
                    <ProductImage src={p.imageUrl} alt="" className="pick-thumb" />
                    <span className="pick-text">
                      <strong>{p.name}</strong>
                      <small>{p.priceFromVnd === null ? '—' : t('product.priceFrom', { price: formatVnd(p.priceFromVnd, lang) })}</small>
                    </span>
                    {/* Chỉ đánh dấu ngoại lệ: đa số đang bán nên không lặp nhãn ở mọi dòng. */}
                    {p.active ? null : <span className="badge badge-bad">{t('admin.common.hidden')}</span>}
                  </button>
                </li>
              ))}
            </ul>
            <Pager page={data.page} size={data.size} total={data.totalElements} onPage={setPage} />
          </>
        )}
      </AsyncView>
    </aside>
  )
}

const SIZE_ORDER = ['XS', 'S', 'M', 'L', 'XL', 'XXL', '3XL']
const sizeRank = (v: VariantView) => {
  const i = SIZE_ORDER.indexOf((v.attributes.size ?? '').toUpperCase())
  return i < 0 ? SIZE_ORDER.length : i
}

/** Các thuộc tính ngoài màu (thường là size) của một biến thể, dùng làm nhãn dòng. */
export function VariantLabel({ variant }: { variant: VariantView }) {
  const { t } = useTranslation()
  const text = Object.entries(variant.attributes).filter(([k]) => k !== 'color')
    .map(([k, value]) => attributeValueLabel(t, k, value)).join(' / ')
  return <strong>{text || '—'}</strong>
}

/** Biến thể gom theo màu: ảnh và tên màu chỉ hiện một lần mỗi nhóm, các dòng xếp theo size. */
export function VariantGroups({ product, headings, row }: {
  product: ProductDetail; headings: string[]; row: (variant: VariantView) => ReactNode
}) {
  const { t } = useTranslation()
  const groups = new Map<string, VariantView[]>()
  for (const v of product.variants) {
    const color = v.attributes.color ?? ''
    groups.set(color, [...(groups.get(color) ?? []), v])
  }
  for (const list of groups.values()) list.sort((a, b) => sizeRank(a) - sizeRank(b) || a.sku.localeCompare(b.sku))

  return (
    <>
      {[...groups.entries()].map(([color, list]) => (
        <section key={color} className="var-group">
          <header>
            <ProductImage src={list[0].imageUrl ?? product.imageUrl} alt="" className="var-thumb" />
            {color ? <><ColorSwatch value={color} /><strong>{attributeValueLabel(t, 'color', color)}</strong></> : null}
            <span className="muted">{t('admin.variants.count', { count: list.length })}</span>
          </header>
          <table>
            <thead>
              <tr>{headings.map((h) => <th key={h}>{h}</th>)}</tr>
            </thead>
            <tbody>{list.map(row)}</tbody>
          </table>
        </section>
      ))}
    </>
  )
}
