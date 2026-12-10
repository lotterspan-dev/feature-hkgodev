import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router'

import { listCategories, listProducts } from '../../api/endpoints'
import { BenefitStrip, CategoryShowcase, HeroArt } from '../../components/home'
import { AsyncView, Pager, ProductImage, SearchBar } from '../../components/ui'
import { formatVnd } from '../../format'
import { currentLanguage } from '../../i18n'
import { useAsync } from '../../useAsync'

const PAGE_SIZE = 12

/** /products (17.3): sản phẩm đang bán, lọc theo danh mục; nhãn "Hết hàng" khi available = 0 (BR-17). */
export function ProductList() {
  const { t, i18n } = useTranslation()
  const [params, setParams] = useSearchParams()
  const page = Number(params.get('page') ?? 0)
  const categoryId = params.get('category') ?? ''
  const q = params.get('q') ?? ''
  const lang = currentLanguage()

  const categories = useAsync(() => listCategories(), [i18n.language])
  const products = useAsync(
    () => listProducts({ page, size: PAGE_SIZE, categoryId: categoryId || undefined, q: q || undefined }),
    [page, categoryId, q, i18n.language],
  )

  const heroImages = useAsync(() => listProducts({ size: 3 }), []).data?.content.map((p) => p.imageUrl)
  const categoryName = new Map((categories.data ?? []).map((c) => [c.id, c.name]))

  const go = (next: { page?: number; category?: string; q?: string }) => {
    const p = new URLSearchParams(params)
    if (next.category !== undefined) {
      if (next.category) p.set('category', next.category)
      else p.delete('category')
      p.delete('page')
    }
    if (next.q !== undefined) {
      if (next.q) p.set('q', next.q)
      else p.delete('q')
      p.delete('page')
    }
    if (next.page !== undefined) p.set('page', String(next.page))
    setParams(p)
  }

  return (
    <section className="stack">
      {page === 0 && !categoryId && !q ? (
        <>
          <div className="hero">
            <div className="hero-copy">
              <p className="eyebrow">{t('home.eyebrow')}</p>
              <h1>{t('home.headline')}</h1>
              <p className="sub">{t('home.sub')}</p>
              <div className="btn-group">
                <a className="btn btn-gold" href="#catalog">{t('home.cta')}</a>
                <Link className="btn btn-ghost" to="/cart">{t('nav.cart')}</Link>
              </div>
            </div>
            <HeroArt images={heroImages ?? []} />
          </div>
          <BenefitStrip />
          <CategoryShowcase categories={categories.data ?? []} onPick={(id) => go({ category: id })} />
        </>
      ) : null}
      <SearchBar value={q} onSearch={(next) => go({ q: next })} />
      <div className="page-head" id="catalog">
        <h2 className="section-title" style={{ margin: 0 }}>{t('product.title')}</h2>
        <div className="chips" role="group" aria-label={t('product.category')}>
          <button type="button" className="chip" aria-pressed={categoryId === ''} onClick={() => go({ category: '' })}>
            {t('product.allCategories')}
          </button>
          {categories.data?.map((c) => (
            <button key={c.id} type="button" className="chip" aria-pressed={categoryId === c.id} onClick={() => go({ category: c.id })}>
              {c.name}
            </button>
          ))}
        </div>
      </div>
      <AsyncView {...products} isEmpty={(d) => d.content.length === 0} empty={q ? t('product.noResults', { q }) : t('product.empty')}>
        {(data) => (
          <>
            <p className="muted">{q ? t('product.resultsFor', { count: data.totalElements, q }) : t('product.items', { count: data.totalElements })}</p>
            <ul className="grid">
              {data.content.map((p) => (
                <li key={p.id} className={`product-card${p.available <= 0 ? ' sold-out' : ''}`}>
                  {p.available <= 0 ? <span className="badge badge-bad">{t('product.outOfStock')}</span> : null}
                  <ProductImage src={p.imageUrl} alt={t('product.photoAlt', { name: p.name })} />
                  <div className="info">
                    <span className="cat">{categoryName.get(p.categoryId) ?? ''}</span>
                    <Link to={`/products/${p.id}`} className="name">{p.name}</Link>
                    <span className="price">
                      {p.priceFromVnd === null ? '—' : t('product.priceFrom', { price: formatVnd(p.priceFromVnd, lang) })}
                    </span>
                  </div>
                </li>
              ))}
            </ul>
            <Pager page={data.page} size={data.size} total={data.totalElements} onPage={(p) => go({ page: p })} />
          </>
        )}
      </AsyncView>
    </section>
  )
}
