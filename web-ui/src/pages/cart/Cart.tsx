import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'

import { ApiError, newIdempotencyKey } from '../../api/client'
import { listProducts, lookupVariants, placeOrder } from '../../api/endpoints'
import { useAuth } from '../../auth'
import { attributeValueLabel } from '../../attributes'
import { cart, MAX_QUANTITY, useCart } from '../../cart'
import { ErrorBox, Field, ProductImage } from '../../components/ui'
import { formatVnd } from '../../format'
import { currentLanguage } from '../../i18n'
import { useAction, useAsync } from '../../useAsync'

/**
 * /cart (17.5): giỏ ở localStorage, giá làm mới bằng GET /variants?ids= (chỉ để tham khảo). Đặt hàng gửi
 * Idempotency-Key giữ nguyên qua các lần bấm lại cho cùng nội dung, nên bấm hai lần không tạo hai đơn (8.3).
 */
export function Cart() {
  const { t, i18n } = useTranslation()
  const lines = useCart()
  const { session } = useAuth()
  const navigate = useNavigate()
  const lang = currentLanguage()
  const [removed, setRemoved] = useState<string[]>([])
  const [form, setForm] = useState({ shippingName: '', shippingPhone: '', shippingAddress: '', promoCode: '' })
  const submit = useAction()
  const isEmpty = lines.length === 0
  const picks = useAsync(() => (isEmpty ? listProducts({ size: 4 }) : Promise.resolve(null)), [isEmpty, i18n.language])
  const key = useRef<{ content: string; value: string } | null>(null)

  const ids = lines.map((l) => l.variantId).join(',')
  useEffect(() => {
    if (!ids) return
    let active = true
    lookupVariants(ids.split(','))
      .then((found) => {
        if (!active) return
        const byId = new Map(found.map((v) => [v.variantId, v]))
        cart.refreshPrices(new Map(found.filter((v) => v.active).map((v) => [v.variantId, v.priceVnd])))
        const gone = ids.split(',').filter((id) => !byId.get(id)?.active)
        if (gone.length) {
          setRemoved(lines.filter((l) => gone.includes(l.variantId)).map((l) => l.productName))
          cart.remove(gone)
        }
      })
      .catch(() => {}) // giá trong giỏ chỉ tham khảo; lỗi mạng không chặn đặt hàng
    return () => {
      active = false
    }
  }, [ids, i18n.language]) // lines đọc trong closure chỉ để lấy tên hiển thị

  const total = lines.reduce((sum, l) => sum + l.priceVnd * l.quantity, 0)

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const order = {
      items: lines.map((l) => ({ variantId: l.variantId, quantity: l.quantity })),
      promoCode: form.promoCode.trim() || undefined,
      shippingName: form.shippingName.trim(),
      shippingPhone: form.shippingPhone.trim(),
      shippingAddress: form.shippingAddress.trim(),
    }
    const content = JSON.stringify(order)
    if (key.current?.content !== content) key.current = { content, value: newIdempotencyKey() }
    const accepted = await submit.run(() => placeOrder(order, key.current!.value).catch((e: unknown) => {
      removeInactive(e)
      throw e
    }))
    if (accepted) {
      key.current = null
      cart.clear()
      navigate(`/orders/${accepted.orderId}`)
    }
  }

  // VARIANT_INACTIVE chỉ ra dòng nào (items[i].variantId): gỡ các dòng đó khỏi giỏ (BR-15).
  const removeInactive = (error: unknown) => {
    if (!(error instanceof ApiError) || error.code !== 'VARIANT_INACTIVE') return
    const indexes = error.errors.map((f) => /^items\[(\d+)]/.exec(f.field)?.[1]).filter(Boolean).map(Number)
    const gone = indexes.map((i) => lines[i]?.variantId).filter((v): v is string => !!v)
    if (gone.length) {
      setRemoved(lines.filter((l) => gone.includes(l.variantId)).map((l) => l.productName))
      cart.remove(gone)
    }
  }

  const set = (field: keyof typeof form) => (e: { target: { value: string } }) =>
    setForm((f) => ({ ...f, [field]: e.target.value }))
  const fieldError = (name: string) => submit.error?.fieldError(name)

  return (
    <section className="stack">
      <h1>{t('cart.title')}</h1>
      {removed.length ? (
        <div className="alert alert-warn" role="status">{t('cart.removedInactive', { names: removed.join(', ') })}</div>
      ) : null}
      {lines.length === 0 ? (
        <div className="empty-cart">
          <svg viewBox="0 0 64 64" width="72" height="72" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M6 10h8l6 30h28l6-22H17" /><circle cx="26" cy="52" r="4" /><circle cx="44" cy="52" r="4" />
          </svg>
          <h2>{t('cart.emptyTitle')}</h2>
          <p className="muted">{t('cart.emptyHint')}</p>
          <Link className="btn btn-gold" to="/products">{t('cart.browse')}</Link>
          {picks.data?.content.length ? (
            <div className="empty-picks">
              <h3 className="section-title">{t('cart.pick')}</h3>
              <ul className="grid">
                {picks.data.content.map((p) => (
                  <li key={p.id} className="product-card">
                    <ProductImage src={p.imageUrl} alt={t('product.photoAlt', { name: p.name })} />
                    <div className="info">
                      <Link to={`/products/${p.id}`} className="name">{p.name}</Link>
                      <span className="price">{p.priceFromVnd === null ? '—' : t('product.priceFrom', { price: formatVnd(p.priceFromVnd, lang) })}</span>
                    </div>
                  </li>
                ))}
              </ul>
            </div>
          ) : null}
        </div>
      ) : (
        <>
          <div className="cart-layout">
            <div>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>{t('cart.product')}</th>
                  <th className="num">{t('product.price')}</th>
                  <th>{t('cart.quantity')}</th>
                  <th className="num">{t('cart.lineTotal')}</th>
                  <th><span className="sr-only">{t('cart.remove')}</span></th>
                </tr>
              </thead>
              <tbody>
                {lines.map((l) => (
                  <tr key={l.variantId}>
                    <td>
                      <div className="cart-item">
                        <ProductImage src={l.imageUrl} alt="" className="cart-thumb" />
                        <div>
                          <Link to={`/products/${l.productId}`}>{l.productName}</Link>
                          <div className="muted"><small>{Object.entries(l.attributes).map(([k, v]) => attributeValueLabel(t, k, v)).join(' / ') || l.sku}</small></div>
                        </div>
                      </div>
                    </td>
                    <td className="num">{formatVnd(l.priceVnd, lang)}</td>
                    <td>
                      <label className="sr-only" htmlFor={`q-${l.variantId}`}>{t('cart.quantity')}</label>
                      <input id={`q-${l.variantId}`} type="number" min={1} max={MAX_QUANTITY} value={l.quantity}
                        style={{ width: 80, minHeight: 36 }}
                        onChange={(e) => cart.setQuantity(l.variantId, Number(e.target.value))} />
                    </td>
                    <td className="num price">{formatVnd(l.priceVnd * l.quantity, lang)}</td>
                    <td><button className="btn btn-sm btn-danger" onClick={() => cart.remove([l.variantId])}>{t('cart.remove')}</button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
            </div>
            <aside className="card stack cart-summary">
          <p><strong>{t('cart.estimatedTotal')}: <span className="price">{formatVnd(total, lang)}</span></strong>
            <br /><small className="muted">{t('cart.priceHint')}</small></p>

          {!session ? (
            <div className="alert alert-info">
              {t('cart.loginToOrder')} <Link to="/login?next=/cart">{t('nav.login')}</Link>
            </div>
          ) : (
            <form className="card stack" onSubmit={onSubmit} noValidate>
              <h2>{t('cart.shipping')}</h2>
              <ErrorBox error={submit.error} />
              <div className="row">
                <Field id="shippingName" label={t('cart.shippingName')} error={fieldError('shippingName')}>
                  <input id="shippingName" value={form.shippingName} onChange={set('shippingName')} required maxLength={100}
                    autoComplete="name" aria-invalid={!!fieldError('shippingName')} />
                </Field>
                <Field id="shippingPhone" label={t('cart.shippingPhone')} error={fieldError('shippingPhone')}>
                  <input id="shippingPhone" value={form.shippingPhone} onChange={set('shippingPhone')} required
                    inputMode="tel" autoComplete="tel" placeholder="+84900000000" aria-invalid={!!fieldError('shippingPhone')} />
                </Field>
                <Field id="promoCode" label={t('cart.promoCode')} error={fieldError('promoCode')}>
                  <input id="promoCode" value={form.promoCode} onChange={set('promoCode')} maxLength={20}
                    aria-invalid={!!fieldError('promoCode')} />
                </Field>
              </div>
              <Field id="shippingAddress" label={t('cart.shippingAddress')} error={fieldError('shippingAddress')}>
                <textarea id="shippingAddress" value={form.shippingAddress} onChange={set('shippingAddress')} required
                  maxLength={300} autoComplete="street-address" aria-invalid={!!fieldError('shippingAddress')} />
              </Field>
              <div>
                <button className="btn btn-accent" type="submit" disabled={submit.busy}>
                  {submit.busy ? t('common.sending') : t('cart.placeOrder')}
                </button>
              </div>
            </form>
          )}
            </aside>
          </div>
        </>
      )}
    </section>
  )
}
