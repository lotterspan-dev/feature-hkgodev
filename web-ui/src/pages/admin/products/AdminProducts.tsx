import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'

import {
  createCategory, createProduct, getProduct, listCategories, setProductActive, updateProduct,
} from '../../../api/endpoints'
import type { Language, ProductDetail, Translation } from '../../../api/types'
import { ProductPicker } from '../../../components/admin'
import { AsyncView, ErrorBox, Field, ProductImage, Switch } from '../../../components/ui'
import { LANGUAGES } from '../../../i18n'
import { useAction, useAsync } from '../../../useAsync'
import { Variants } from './Variants'

/** /admin/products (17.8): danh sách gồm cả sản phẩm ẩn; bên phải là hai tab "Thông tin" và "Biến thể". */
export function AdminProducts() {
  const { t } = useTranslation()
  const [selected, setSelected] = useState<string | 'new' | null>(null)
  const [addingCategory, setAddingCategory] = useState(false)
  const [categoriesVersion, setCategoriesVersion] = useState(0)
  const [listVersion, setListVersion] = useState(0)

  return (
    <section className="stack">
      <div className="page-head">
        <h1>{t('admin.products.title')}</h1>
        <div className="btn-group">
          <button className="btn" aria-expanded={addingCategory} onClick={() => setAddingCategory(!addingCategory)}>
            {t('admin.categories.new')}
          </button>
          <button className="btn btn-primary" onClick={() => setSelected('new')}>{t('admin.products.new')}</button>
        </div>
      </div>
      {addingCategory ? <CategoryForm onCreated={() => setCategoriesVersion((v) => v + 1)} /> : null}
      <div className="admin-split">
        <ProductPicker selected={selected} onSelect={setSelected} version={listVersion} />
        <div>
          {selected === null ? <p className="empty-pane">{t('admin.products.pick')}</p> : (
            <ProductEditor key={selected} id={selected === 'new' ? null : selected} categoriesVersion={categoriesVersion}
              onSaved={(id) => { setSelected(id); setListVersion((v) => v + 1) }} />
          )}
        </div>
      </div>
    </section>
  )
}

function CategoryForm({ onCreated }: { onCreated: () => void }) {
  const { t } = useTranslation()
  const [names, setNames] = useState<Record<Language, string>>({ vi: '', en: '' })
  const [done, setDone] = useState(false)
  const action = useAction()
  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    const translations: Partial<Record<Language, { name: string }>> = { vi: { name: names.vi.trim() } }
    if (names.en.trim()) translations.en = { name: names.en.trim() }
    if (await action.run(() => createCategory(translations))) {
      setNames({ vi: '', en: '' })
      setDone(true)
      onCreated()
    }
  }
  return (
    <div className="card stack">
      <form className="row" onSubmit={onSubmit}>
        {LANGUAGES.map((l) => (
          <Field key={l} id={`cat-${l}`} label={`${t('admin.categories.name')} (${l.toUpperCase()})`}>
            <input id={`cat-${l}`} value={names[l]} required={l === 'vi'} maxLength={100}
              onChange={(e) => { setDone(false); setNames((n) => ({ ...n, [l]: e.target.value })) }} />
          </Field>
        ))}
        <button className="btn btn-primary" disabled={action.busy}>{t('admin.common.create')}</button>
        {done ? <span role="status" className="muted">{t('admin.common.saved')}</span> : null}
      </form>
      <ErrorBox error={action.error} />
    </div>
  )
}

type Texts = Record<Language, Translation>
const emptyTexts = (): Texts => ({ vi: { name: '', description: '' }, en: { name: '', description: '' } })

function textsOf(p: ProductDetail | null): Texts {
  if (!p) return emptyTexts()
  return {
    vi: { name: p.translations.vi?.name ?? '', description: p.translations.vi?.description ?? '' },
    en: { name: p.translations.en?.name ?? '', description: p.translations.en?.description ?? '' },
  }
}

function ProductEditor({ id, categoriesVersion, onSaved }: {
  id: string | null; categoriesVersion: number; onSaved: (id: string) => void
}) {
  const { t } = useTranslation()
  const [section, setSection] = useState<'info' | 'variants'>('info')
  const product = useAsync<ProductDetail | null>(() => (id ? getProduct(id, true) : Promise.resolve(null)), [id])
  const action = useAction()
  if (id && product.data === undefined) return <AsyncView {...product}>{() => null}</AsyncView>
  const p = product.data ?? null

  const toggleActive = async () => {
    if (p && await action.run(() => setProductActive(p.id, !p.active))) {
      product.reload()
      onSaved(p.id)
    }
  }

  return (
    <div className="card stack">
      <div className="editor-head">
        <h2>{p ? p.name : t('admin.products.new')}</h2>
        {p ? <Switch checked={p.active} disabled={action.busy} onChange={toggleActive} label={t('admin.common.active')} /> : null}
      </div>
      <ErrorBox error={action.error} />
      {p ? (
        <div className="tabs" role="tablist">
          <button type="button" role="tab" aria-selected={section === 'info'} onClick={() => setSection('info')}>
            {t('admin.products.tabInfo')}
          </button>
          <button type="button" role="tab" aria-selected={section === 'variants'} onClick={() => setSection('variants')}>
            {t('admin.products.tabVariants', { count: p.variants.length })}
          </button>
        </div>
      ) : null}
      {p && section === 'variants' ? (
        <Variants product={p} onChanged={() => { product.reload(); onSaved(p.id) }} />
      ) : (
        // key theo nội dung đã tải: form khởi tạo lại từ dữ liệu mới mà không cần setState trong effect
        <ProductForm key={p ? JSON.stringify([p.categoryId, p.imageUrl, p.translations]) : 'new'} product={p}
          categoriesVersion={categoriesVersion} onSaved={(saved) => { onSaved(saved); product.reload() }} />
      )}
    </div>
  )
}

function ProductForm({ product, categoriesVersion, onSaved }: {
  product: ProductDetail | null; categoriesVersion: number; onSaved: (id: string) => void
}) {
  const { t, i18n } = useTranslation()
  const categories = useAsync(() => listCategories(true), [i18n.language, categoriesVersion])
  const [tab, setTab] = useState<Language>('vi')
  const [categoryId, setCategoryId] = useState(product?.categoryId ?? '')
  const [imageUrl, setImageUrl] = useState(product?.imageUrl ?? '')
  const [texts, setTexts] = useState<Texts>(() => textsOf(product))
  const [saved, setSaved] = useState(false)
  const action = useAction()
  const id = product?.id ?? null

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setSaved(false)
    const translations: Partial<Texts> = {}
    for (const l of LANGUAGES) {
      if (texts[l].name.trim()) translations[l] = { name: texts[l].name.trim(), description: texts[l].description?.trim() || null }
    }
    const result = await action.run(async () => {
      if (!id) return (await createProduct(categoryId, imageUrl.trim() || null, translations)).id
      await updateProduct(id, categoryId, imageUrl.trim() || null, translations)
      return id
    })
    if (result) {
      setSaved(true)
      onSaved(result)
    }
  }

  const setText = (field: keyof Translation) => (e: { target: { value: string } }) =>
    setTexts((x) => ({ ...x, [tab]: { ...x[tab], [field]: e.target.value } }))
  const err = (f: string) => action.error?.fieldError(f)

  return (
    <form className="stack" onSubmit={onSubmit}>
      <ErrorBox error={action.error} />
      <div className="editor-grid">
        <div className="stack">
          <Field id="categoryId" label={t('product.category')} error={err('categoryId')}>
            <select id="categoryId" value={categoryId} onChange={(e) => setCategoryId(e.target.value)} required>
              <option value="" disabled>—</option>
              {categories.data?.map((c) => <option key={c.id} value={c.id}>{c.name}{c.active ? '' : ` (${t('admin.common.hidden')})`}</option>)}
            </select>
          </Field>
          {/* type="text": ảnh được phép là đường dẫn bắt đầu bằng "/", type="url" sẽ chặn. */}
          <Field id="imageUrl" label={t('admin.products.imageUrl')} error={err('imageUrl')}>
            <input id="imageUrl" type="text" inputMode="url" value={imageUrl} maxLength={500} placeholder="https://…"
              onChange={(e) => setImageUrl(e.target.value)} />
          </Field>
        </div>
        <ProductImage src={imageUrl.trim() || null} alt="" className="image-preview" />
      </div>
      <div className="lang-box">
        <div className="chips" role="tablist" aria-label={t('admin.products.languages')}>
          {LANGUAGES.map((l) => (
            <button key={l} type="button" role="tab" className="chip" aria-selected={tab === l} aria-pressed={tab === l}
              onClick={() => setTab(l)}>
              {t(`lang.${l}`)}{l === 'vi' ? ' *' : ''}
            </button>
          ))}
        </div>
        <div role="tabpanel" className="stack">
          <Field id="name" label={t('admin.products.name')} error={err(`translations[${tab}].name`) ?? err(`translations.${tab}.name`)}>
            <input id="name" value={texts[tab].name} onChange={setText('name')} maxLength={200} required={tab === 'vi'} />
          </Field>
          <Field id="description" label={t('admin.products.description')}>
            <textarea id="description" value={texts[tab].description ?? ''} onChange={setText('description')} maxLength={2000} />
          </Field>
        </div>
      </div>
      <div className="btn-group">
        <button className="btn btn-primary" type="submit" disabled={action.busy}>{t('admin.common.save')}</button>
        {saved ? <span role="status" className="muted">{t('admin.common.saved')}</span> : null}
      </div>
    </form>
  )
}
