import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router'

import { configureClient } from '../api/client'
import { useAuth } from '../auth'
import { useCart } from '../cart'
import { LANGUAGES, changeLanguage, currentLanguage } from '../i18n'

/** Thanh đầu trang có menu theo vai trò và bộ chuyển VI | EN (17.12); nối API client với phiên và ngôn ngữ. */
export function Layout() {
  const { t, i18n } = useTranslation()
  const { session, isAdmin, signOut } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const lines = useCart()

  useEffect(() => {
    configureClient({
      onUnauthorized: () => {
        signOut()
        const back = window.location.pathname + window.location.search
        navigate(`/login?next=${encodeURIComponent(back)}&expired=1`, { replace: true })
      },
    })
  }, [navigate, signOut])

  useEffect(() => {
    document.title = t('app.title')
  }, [t, i18n.language])

  const count = lines.reduce((sum, l) => sum + l.quantity, 0)
  const lang = currentLanguage()

  return (
    <>
      <a href="#main" className="sr-only">{t('app.skip')}</a>
      <header className="header">
        <Link to="/products" className="brand">Shop<span>Flow</span></Link>
        <nav className="nav" aria-label={t('nav.label')}>
          <NavLink to="/products">{t('nav.products')}</NavLink>
          <NavLink to="/cart">{t('nav.cart')}{count > 0 ? ` (${count})` : ''}</NavLink>
          {session ? <NavLink to="/orders">{t('nav.orders')}</NavLink> : null}
          {isAdmin ? (
            <>
              <NavLink to="/admin/products">{t('nav.adminProducts')}</NavLink>
              <NavLink to="/admin/inventory">{t('nav.adminInventory')}</NavLink>
              <NavLink to="/admin/orders">{t('nav.adminOrders')}</NavLink>
              <NavLink to="/admin/reports">{t('nav.adminReports')}</NavLink>
              <NavLink to="/admin/audit">{t('nav.adminAudit')}</NavLink>
            </>
          ) : null}
        </nav>
        <div className="header-right">
          <div className="lang-switch" role="group" aria-label={t('nav.language')}>
            {LANGUAGES.map((l) => (
              <button key={l} type="button" aria-pressed={lang === l} onClick={() => changeLanguage(l)}>
                {l.toUpperCase()}
              </button>
            ))}
          </div>
          {session ? (
            <button className="btn btn-sm" onClick={() => { signOut(); navigate('/products') }}>{t('nav.logout')}</button>
          ) : (
            <Link className="btn btn-sm" to={`/login?next=${encodeURIComponent(location.pathname)}`}>{t('nav.login')}</Link>
          )}
        </div>
      </header>
      <main id="main" className="main">
        <Outlet />
      </main>
      <footer className="footer">
        <div className="footer-grid">
          <div>
            <strong>ShopFlow</strong>
            <p className="tagline">{t('app.tagline')}</p>
          </div>
          <nav aria-label={t('footer.shop')}>
            <h3>{t('footer.shop')}</h3>
            <Link to="/products">{t('nav.products')}</Link>
            <Link to="/cart">{t('nav.cart')}</Link>
          </nav>
          <nav aria-label={t('footer.account')}>
            <h3>{t('footer.account')}</h3>
            {session ? <Link to="/orders">{t('nav.orders')}</Link> : <Link to="/login">{t('nav.login')}</Link>}
            {session ? null : <Link to="/register">{t('auth.register')}</Link>}
          </nav>
        </div>
      </footer>
    </>
  )
}

/** Chặn route theo vai trò: chưa đăng nhập → /login rồi quay lại; thiếu quyền → thông báo 403 (17.2). */
export function RequireAuth({ admin = false, children }: { admin?: boolean; children: React.ReactNode }) {
  const { session, isAdmin } = useAuth()
  const location = useLocation()
  const { t } = useTranslation()
  const navigate = useNavigate()
  useEffect(() => {
    if (!session) navigate(`/login?next=${encodeURIComponent(location.pathname + location.search)}`, { replace: true })
  }, [session, navigate, location])
  if (!session) return null
  if (admin && !isAdmin) return <div className="alert alert-warn" role="alert">{t('error.FORBIDDEN')}</div>
  return <>{children}</>
}
