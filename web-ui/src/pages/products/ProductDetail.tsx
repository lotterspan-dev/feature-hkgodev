import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'

import { getProduct, listProducts } from '../../api/endpoints'
import type { ProductDetail, VariantView } from '../../api/types'
import { attributeValueLabel } from '../../attributes'
import { cart, MAX_QUANTITY } from '../../cart'
import { AsyncView, ColorSwatch, ProductImage } from '../../components/ui'
import { formatVnd } from '../../format'
import { currentLanguage } from '../../i18n'
import { useLiveStock } from '../../stock'
import { useAsync } from '../../useAsync'

/**
 * /products/:id (17.4): mỗi biến thể có giá và số còn; số còn cập nhật qua SSE. Hết hàng thì khóa nút thêm vào
 * giỏ và tự mở lại khi SSE báo available > 0, không cần tải lại trang (FR-04, BR-17).
 */
export function ProductDetailPage() {
  const { id = '' } = useParams()
  const { t, i18n } = useTranslation()
  const product = useAsync(() => getProduct(id), [id, i18n.language])
  const live = useLiveStock()
  const [variantImage, setVariantImage] = useState<string | null>(null)

  return (
    <section className="stack">
      <nav className="breadcrumb" aria-label="breadcrumb">
        <Link to="/products">{t('product.back')}</Link>
        <span aria-hidden="true">/</span>
        <span aria-current="page">{product.data?.name ?? '…'}</span>
      </nav>
      <AsyncView {...product}>
        {(p) => {
          const prices = p.variants.filter((v) => v.active).map((v) => v.priceVnd)
          return (
            <>
            <div className="detail">
              <div className="detail-photo">
                <ProductImage key={variantImage ?? p.imageUrl ?? ''} src={variantImage ?? p.imageUrl}
                  alt={t('product.photoAlt', { name: p.name })} />
              </div>
              <div className="stack">
                <div>
                  <h1>{p.name}</h1>
                  {prices.length > 0 ? (
                    <p className="from">{t('product.priceFrom', { price: formatVnd(Math.min(...prices), currentLanguage()) })}</p>
                  ) : null}
                  {p.description ? <p className="desc">{p.description}</p> : null}
                </div>
                <h3 style={{ margin: 0 }}>{t('product.sizes')}</h3>
                <VariantPicker key={p.id} product={p} variants={p.variants.filter((v) => v.active)} live={live} onImage={setVariantImage} />
                <ul className="assurances">
                  <li>{t('product.assure.hold')}</li>
                  <li>{t('product.assure.live')}</li>
                  <li>{t('product.assure.pay')}</li>
                </ul>
                <p className="muted"><small>{t('product.stockHint')}</small></p>
              </div>
            </div>
            <Related productId={p.id} categoryId={p.categoryId} />
            </>
          )
        }}
      </AsyncView>
    </section>
  )
}

/**
 * Một khối chọn phân loại: mỗi thuộc tính (size, màu...) là một nhóm nút; chọn đủ thì ra đúng biến thể, giá,
 * tồn kho và thành tiền = giá × số lượng. Giá trị không có biến thể ứng với lựa chọn hiện tại bị khóa.
 */
function VariantPicker({ product, variants, live, onImage }: {
  product: ProductDetail; variants: VariantView[]; live: Map<string, number>; onImage: (url: string | null) => void
}) {
  const { t } = useTranslation()
  const lang = currentLanguage()
  const availableOf = (v: VariantView) => live.get(v.id) ?? v.available
  const keys = [...new Set(variants.flatMap((v) => Object.keys(v.attributes)))]
  const first = variants.find((v) => availableOf(v) > 0) ?? variants[0]
  const [picked, setPicked] = useState<Record<string, string>>(first?.attributes ?? {})
  const [quantity, setQuantity] = useState(1)
  const [added, setAdded] = useState(false)

  const match = (sel: Record<string, string>) => variants.filter((v) => keys.every((k) => !(k in sel) || v.attributes[k] === sel[k]))
  const variant = keys.length === 0 ? first : keys.every((k) => k in picked) ? match(picked)[0] : undefined
  const available = variant ? availableOf(variant) : 0
  const soldOut = !variant || available <= 0
  const image = variant?.imageUrl ?? null
  useEffect(() => onImage(image), [image, onImage])
  const max = Math.max(1, Math.min(MAX_QUANTITY, available || 1))
  const qty = Math.min(quantity, max)

  // Chọn một giá trị: giữ các lựa chọn khác nếu còn hợp lệ, nếu không thì lấy biến thể đầu tiên có giá trị đó.
  const choose = (key: string, value: string) => {
    const keep = { ...picked, [key]: value }
    const ok = match(keep).find((v) => keys.every((k) => v.attributes[k] === keep[k]))
    setPicked(ok ? keep : (variants.find((v) => v.attributes[key] === value)?.attributes ?? keep))
    setAdded(false)
  }

  const add = () => {
    if (!variant) return
    cart.add({
      variantId: variant.id, productId: product.id, productName: product.name, imageUrl: variant.imageUrl ?? product.imageUrl, sku: variant.sku,
      attributes: variant.attributes, priceVnd: variant.priceVnd,
    }, qty)
    setAdded(true)
    window.setTimeout(() => setAdded(false), 2000)
  }

  return (
    <div className="picker">
      {keys.map((k) => {
        const values = [...new Set(variants.map((v) => v.attributes[k]).filter(Boolean))]
        return (
          <fieldset key={k} className="opt-group">
            <legend>{t(`product.attr.${k}`, { defaultValue: k })}</legend>
            <div className="chips">
              {values.map((val) => {
                const others = { ...picked }
                delete others[k]
                const options = match({ ...others, [k]: val })
                return (
                  <button key={val} type="button" className="chip" aria-pressed={picked[k] === val}
                    disabled={options.length === 0} onClick={() => choose(k, val)}>
                    {k === 'color' ? <ColorSwatch value={val} /> : null}
                    {attributeValueLabel(t, k, val)}
                  </button>
                )
              })}
            </div>
          </fieldset>
        )
      })}

      {variant ? (
        <div className="picker-summary">
          <div>
            <div className="price big">{formatVnd(variant.priceVnd, lang)}</div>
            <div className="sku">{variant.sku}</div>
            {soldOut ? <span className="badge badge-bad">{t('product.outOfStock')}</span>
              : available <= 5 ? <span className="badge badge-warn">{t('product.lowStock', { count: available })}</span>
              : <span className="badge badge-ok">{t('product.inStock')}</span>}
          </div>
          <div className="qty">
            <label htmlFor="pick-qty">{t('cart.quantity')}</label>
            <div className="stepper">
              <button type="button" aria-label="−" disabled={soldOut || qty <= 1} onClick={() => setQuantity(qty - 1)}>−</button>
              <input id="pick-qty" type="number" min={1} max={max} value={qty} disabled={soldOut}
                onChange={(e) => setQuantity(Math.max(1, Math.min(max, Number(e.target.value) || 1)))} />
              <button type="button" aria-label="+" disabled={soldOut || qty >= max} onClick={() => setQuantity(qty + 1)}>+</button>
            </div>
          </div>
        </div>
      ) : (
        <p className="muted">{t('product.pickAll')}</p>
      )}

      <div className="picker-total">
        <span>{t('cart.lineTotal')}</span>
        <strong className="price big">{variant ? formatVnd(variant.priceVnd * qty, lang) : '—'}</strong>
      </div>
      <div className="buy">
        <button className="btn btn-primary" disabled={soldOut} onClick={add}>
          {soldOut ? (variant ? t('product.outOfStock') : t('product.pickAll')) : t('product.addToCart')}
        </button>
        <span role="status" aria-live="polite" className="muted">{added ? t('product.added') : ''}</span>
      </div>
    </div>
  )
}

/** Gợi ý cùng danh mục, bỏ chính sản phẩm đang xem. */
function Related({ productId, categoryId }: { productId: string; categoryId: string }) {
  const { t } = useTranslation()
  const lang = currentLanguage()
  const list = useAsync(() => listProducts({ size: 5, categoryId }), [categoryId, lang])
  const items = list.data?.content.filter((x) => x.id !== productId).slice(0, 4) ?? []
  if (items.length === 0) return null
  return (
    <section className="stack related" aria-labelledby="related-title">
      <h2 id="related-title" className="section-title">{t('product.related')}</h2>
      <ul className="grid">
        {items.map((x) => (
          <li key={x.id} className="product-card">
            <ProductImage src={x.imageUrl} alt={t('product.photoAlt', { name: x.name })} />
            <div className="info">
              <Link to={`/products/${x.id}`} className="name">{x.name}</Link>
              <span className="price">{x.priceFromVnd === null ? '—' : t('product.priceFrom', { price: formatVnd(x.priceFromVnd, lang) })}</span>
            </div>
          </li>
        ))}
      </ul>
    </section>
  )
}
