import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'

import { ApiError } from '../../../api/client'
import { adjustStock, getInventory, getProduct, receiveStock } from '../../../api/endpoints'
import type { InventoryResponse, ProductDetail, VariantView } from '../../../api/types'
import { ProductPicker, VariantGroups, VariantLabel } from '../../../components/admin'
import { AsyncView, ErrorBox, Field } from '../../../components/ui'
import { useAction, useAsync } from '../../../useAsync'

/**
 * /admin/inventory (17.7): chọn sản phẩm, xem trong kho / đang giữ / có thể bán của từng biến thể (gom theo màu);
 * mở một dòng để nhập kho hoặc điều chỉnh. Điều chỉnh gửi version đã đọc; người khác sửa trước thì
 * 409 VERSION_CONFLICT → tải lại (FR-05).
 */
export function AdminInventory() {
  const { t } = useTranslation()
  const [productId, setProductId] = useState<string | null>(null)
  const product = useAsync(() => (productId ? getProduct(productId, true) : Promise.resolve(null)), [productId])

  return (
    <section className="stack">
      <h1>{t('admin.inventory.title')}</h1>
      <div className="admin-split">
        <ProductPicker selected={productId} onSelect={setProductId} />
        <div>
          {productId === null ? <p className="empty-pane">{t('admin.inventory.pick')}</p> : (
            <AsyncView {...product} isEmpty={(p) => !p || p.variants.length === 0} empty={t('admin.inventory.noVariants')}>
              {(p) => (p ? <StockTable key={p.id} product={p} /> : null)}
            </AsyncView>
          )}
        </div>
      </div>
    </section>
  )
}

function StockTable({ product }: { product: ProductDetail }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState<string | null>(null)
  return (
    <div className="card stack">
      <h2 style={{ margin: 0 }}>{product.name}</h2>
      <VariantGroups product={product}
        headings={[t('admin.variants.attributes'), 'SKU', t('admin.inventory.onHand'), t('admin.inventory.reserved'),
          t('admin.inventory.available'), '']}
        row={(v) => (
          <StockRow key={v.id} variant={v} open={open === v.id} onToggle={() => setOpen(open === v.id ? null : v.id)} />
        )} />
    </div>
  )
}

function StockRow({ variant, open, onToggle }: { variant: VariantView; open: boolean; onToggle: () => void }) {
  const { t } = useTranslation()
  const stock = useAsync<InventoryResponse | null>(
    () => getInventory(variant.id).catch((e: unknown) => {
      if (e instanceof ApiError && e.status === 404) return null // chưa từng nhập kho
      throw e
    }),
    [variant.id],
  )
  const s = stock.data
  const count = (n: number | undefined) => (s === undefined ? '…' : (n ?? '—'))

  return (
    <>
      <tr>
        <td><VariantLabel variant={variant} /></td>
        <td className="muted">{variant.sku}</td>
        <td>{count(s?.onHand)}</td>
        <td>{count(s?.reserved)}</td>
        <td className={s && s.available <= 0 ? 'stock-out' : s && s.available <= 5 ? 'stock-low' : 'price'}>{count(s?.available)}</td>
        <td>
          <button type="button" className="btn btn-sm" aria-expanded={open} onClick={onToggle}
            aria-label={`${open ? t('admin.inventory.close') : t('admin.inventory.update')} ${variant.sku}`}>
            {open ? t('admin.inventory.close') : t('admin.inventory.update')}
          </button>
        </td>
      </tr>
      {open || stock.error ? (
        <tr className="stock-panel">
          <td colSpan={6}>
            <ErrorBox error={stock.error} />
            {open && s !== undefined ? <StockForms variant={variant} stock={s} reload={stock.reload} /> : null}
          </td>
        </tr>
      ) : null}
    </>
  )
}

function StockForms({ variant, stock, reload }: { variant: VariantView; stock: InventoryResponse | null; reload: () => void }) {
  const { t } = useTranslation()
  const [receipt, setReceipt] = useState('')
  const [adjust, setAdjust] = useState({ newOnHand: '', reason: '' })
  const [message, setMessage] = useState('')
  const action = useAction()

  const onReceive = async (e: FormEvent) => {
    e.preventDefault()
    setMessage('')
    if (await action.run(() => receiveStock(variant.id, Number(receipt), variant.sku))) {
      setReceipt('')
      setMessage(t('admin.inventory.received'))
      reload()
    }
  }

  const onAdjust = async (e: FormEvent) => {
    e.preventDefault()
    if (!stock) return
    setMessage('')
    const result = await action.run(() => adjustStock(variant.id, Number(adjust.newOnHand), adjust.reason.trim(), stock.version))
    if (result) {
      setAdjust({ newOnHand: '', reason: '' })
      setMessage(t('admin.inventory.adjusted'))
    }
    reload() // thành công hay 409 đều đọc lại số và version mới
  }

  const conflict = action.error?.code === 'VERSION_CONFLICT'

  return (
    <div className="stack">
      {stock ? null : <p className="muted">{t('admin.inventory.never')}</p>}
      {conflict ? <div className="alert alert-warn" role="alert">{t('admin.inventory.conflict')}</div> : <ErrorBox error={action.error} />}
      {message ? <div className="alert alert-info" role="status">{message}</div> : null}
      <form className="row" onSubmit={onReceive}>
        <Field id={`r-${variant.id}`} label={t('admin.inventory.receiptQty')} error={action.error?.fieldError('quantity')}>
          <input id={`r-${variant.id}`} type="number" min={1} max={100000} value={receipt} required
            onChange={(e) => setReceipt(e.target.value)} />
        </Field>
        <button className="btn btn-primary" disabled={action.busy}>{t('admin.inventory.receive')}</button>
      </form>
      {stock ? (
        <form className="row" onSubmit={onAdjust}>
          <Field id={`a-${variant.id}`} label={t('admin.inventory.newOnHand')} error={action.error?.fieldError('newOnHand')}>
            <input id={`a-${variant.id}`} type="number" min={0} value={adjust.newOnHand} required
              onChange={(e) => setAdjust({ ...adjust, newOnHand: e.target.value })} />
          </Field>
          <Field id={`ar-${variant.id}`} label={t('admin.inventory.reason')} error={action.error?.fieldError('reason')}>
            <input id={`ar-${variant.id}`} value={adjust.reason} required maxLength={200}
              onChange={(e) => setAdjust({ ...adjust, reason: e.target.value })} />
          </Field>
          <button className="btn" disabled={action.busy}>{t('admin.inventory.adjust')}</button>
          <small className="muted">{t('admin.inventory.version')}: {stock.version}</small>
        </form>
      ) : null}
    </div>
  )
}
