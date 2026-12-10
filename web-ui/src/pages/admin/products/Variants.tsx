import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'

import { createVariant, setVariantActive, setVariantPrice } from '../../../api/endpoints'
import type { ProductDetail, VariantView } from '../../../api/types'
import { VariantGroups, VariantLabel } from '../../../components/admin'
import { ErrorBox, Field, Switch } from '../../../components/ui'
import { useAction } from '../../../useAsync'

/**
 * Biến thể gom theo màu (tên màu và ảnh chỉ hiện một lần mỗi nhóm), mỗi dòng là một size. Sửa nhiều giá rồi
 * lưu một lần; bật tắt bán bằng công tắc.
 */
export function Variants({ product, onChanged }: { product: ProductDetail; onChanged: () => void }) {
  const { t } = useTranslation()
  const [prices, setPrices] = useState<Record<string, string>>({})
  const action = useAction()

  const changed = product.variants.filter((v) => prices[v.id] !== undefined && prices[v.id] !== '' && Number(prices[v.id]) !== v.priceVnd)

  const savePrices = async () => {
    // Lần lượt từng biến thể (API không có cập nhật theo lô); lỗi giữa chừng thì dừng và hiện lỗi.
    await action.run(async () => {
      for (const v of changed) await setVariantPrice(v.id, Number(prices[v.id]))
      return true
    })
    onChanged()
  }

  const toggle = async (v: VariantView) => {
    if (await action.run(() => setVariantActive(v.id, !v.active))) onChanged()
  }

  return (
    <div className="stack">
      <ErrorBox error={action.error} />
      <VariantGroups product={product}
        headings={[t('admin.variants.attributes'), 'SKU', t('admin.variants.priceVnd'), t('admin.common.active')]}
        row={(v) => (
          <tr key={v.id}>
            <td><VariantLabel variant={v} /></td>
            <td className="muted">{v.sku}</td>
            <td>
              <input type="number" min={0} max={1_000_000_000} aria-label={`${t('admin.variants.priceVnd')} ${v.sku}`}
                value={prices[v.id] ?? String(v.priceVnd)} onChange={(e) => setPrices((x) => ({ ...x, [v.id]: e.target.value }))} />
            </td>
            <td>
              <Switch checked={v.active} disabled={action.busy} onChange={() => toggle(v)}
                label={`${t('admin.common.active')} ${v.sku}`} hideLabel />
            </td>
          </tr>
        )} />
      {changed.length ? (
        <div className="save-bar">
          <button className="btn btn-primary" disabled={action.busy} onClick={savePrices}>
            {t('admin.variants.savePrices', { count: changed.length })}
          </button>
          <button className="btn" onClick={() => setPrices({})}>{t('admin.variants.discard')}</button>
        </div>
      ) : null}
      <AddVariant productId={product.id} onAdded={onChanged} />
    </div>
  )
}

function AddVariant({ productId, onAdded }: { productId: string; onAdded: () => void }) {
  const { t } = useTranslation()
  const [form, setForm] = useState({ sku: '', attributes: '', price: '', imageUrl: '' })
  const action = useAction()

  const onAdd = async (e: FormEvent) => {
    e.preventDefault()
    const attributes = Object.fromEntries(form.attributes.split(',').map((kv) => kv.split('=').map((s) => s.trim()))
      .filter(([k, v]) => k && v))
    const created = await action.run(() => createVariant(productId, form.sku.trim().toUpperCase(), attributes,
      Number(form.price), form.imageUrl.trim() || null))
    if (created) {
      setForm({ sku: '', attributes: '', price: '', imageUrl: '' })
      onAdded()
    }
  }
  const set = (field: keyof typeof form) => (e: { target: { value: string } }) =>
    setForm((f) => ({ ...f, [field]: e.target.value }))

  return (
    <details className="add-variant">
      <summary>{t('admin.variants.add')}</summary>
      <ErrorBox error={action.error} />
      <form className="form-grid" onSubmit={onAdd}>
        <Field id="sku" label="SKU" error={action.error?.fieldError('sku')}>
          <input id="sku" value={form.sku} onChange={set('sku')} required pattern="[A-Za-z0-9-]{3,40}" />
        </Field>
        <Field id="price" label={t('admin.variants.priceVnd')} error={action.error?.fieldError('priceVnd')}>
          <input id="price" type="number" min={0} max={1_000_000_000} value={form.price} required onChange={set('price')} />
        </Field>
        <Field id="attrs" label={t('admin.variants.attributesHint')}>
          <input id="attrs" value={form.attributes} placeholder="size=M, color=đỏ" onChange={set('attributes')} />
        </Field>
        <Field id="vimg" label={t('admin.variants.imageUrl')} error={action.error?.fieldError('imageUrl')}>
          <input id="vimg" value={form.imageUrl} placeholder="/products/shirts-red.svg" maxLength={500} onChange={set('imageUrl')} />
        </Field>
        <div><button className="btn btn-primary" disabled={action.busy}>{t('admin.variants.add')}</button></div>
      </form>
    </details>
  )
}
