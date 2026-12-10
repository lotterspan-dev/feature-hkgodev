import { useTranslation } from 'react-i18next'

import { listProducts } from '../api/endpoints'
import type { CategoryView } from '../api/types'
import { useAsync } from '../useAsync'
import { ProductImage } from './ui'

/** Biểu tượng nét đơn giản, trang trí (ẩn với trình đọc màn hình). */
function Icon({ d }: { d: string }) {
  return (
    <svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" strokeWidth="1.6"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d={d} /></svg>
  )
}

const BENEFITS = [
  { key: 'stock', d: 'M3 7l9-4 9 4-9 4-9-4zM3 7v10l9 4 9-4V7M12 11v10' },
  { key: 'hold', d: 'M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6l8-3zM9 12l2 2 4-4' },
  { key: 'pay', d: 'M3 6h18v12H3zM3 10h18M7 15h4' },
  { key: 'lang', d: 'M12 21a9 9 0 100-18 9 9 0 000 18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18' },
] as const

/** Dải bốn lợi ích, chỉ nêu những gì hệ thống thật sự có. */
export function BenefitStrip() {
  const { t } = useTranslation()
  return (
    <ul className="benefits">
      {BENEFITS.map((b) => (
        <li key={b.key}>
          <span className="benefit-icon"><Icon d={b.d} /></span>
          <div>
            <strong>{t(`home.benefit.${b.key}.title`)}</strong>
            <span>{t(`home.benefit.${b.key}.text`)}</span>
          </div>
        </li>
      ))}
    </ul>
  )
}

/** Ô danh mục lớn: lấy ảnh của sản phẩm đầu tiên trong danh mục. */
function CategoryTile({ category, onPick }: { category: CategoryView; onPick: (id: string) => void }) {
  const { t } = useTranslation()
  const first = useAsync(() => listProducts({ size: 1, categoryId: category.id }), [category.id])
  const product = first.data?.content[0]
  return (
    <li>
      <button type="button" className="category-tile" onClick={() => onPick(category.id)}>
        <ProductImage src={product?.imageUrl} alt="" />
        <span className="category-label">
          <strong>{category.name}</strong>
          <small>{t('home.shopNow')} →</small>
        </span>
      </button>
    </li>
  )
}

export function CategoryShowcase({ categories, onPick }: { categories: CategoryView[]; onPick: (id: string) => void }) {
  const { t } = useTranslation()
  if (categories.length === 0) return null
  return (
    <section className="stack" aria-labelledby="shop-by-category">
      <h2 id="shop-by-category" className="section-title">{t('home.byCategory')}</h2>
      <ul className="category-grid">
        {categories.map((c) => <CategoryTile key={c.id} category={c} onPick={onPick} />)}
      </ul>
    </section>
  )
}

/** Cụm ảnh sản phẩm xếp chồng bên phải banner. */
export function HeroArt({ images }: { images: (string | null | undefined)[] }) {
  const pics = images.filter(Boolean).slice(0, 3)
  if (pics.length === 0) return null
  return (
    <div className="hero-art" aria-hidden="true">
      {pics.map((src, i) => <div key={i} className={`hero-pic hero-pic-${i + 1}`}><ProductImage src={src} alt="" /></div>)}
    </div>
  )
}

/** Khung thương hiệu bên trái các trang đăng nhập, đăng ký. */
export function AuthArt() {
  const { t } = useTranslation()
  return (
    <aside className="auth-art" aria-hidden="true">
      <p className="eyebrow">{t('home.eyebrow')}</p>
      <h2>{t('home.headline')}</h2>
      <p>{t('home.sub')}</p>
    </aside>
  )
}
