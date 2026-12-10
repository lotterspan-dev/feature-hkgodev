import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { createBrowserRouter, Navigate, RouterProvider } from 'react-router'

import { currentLanguage } from './i18n'
import './styles.css'
import { configureClient } from './api/client'
import { AuthProvider, storedToken } from './auth'
import { Layout, RequireAuth } from './components/Layout'
import { AdminAudit } from './pages/admin/audit/AdminAudit'
import { AdminInventory } from './pages/admin/inventory/AdminInventory'
import { AdminOrders } from './pages/admin/orders/AdminOrders'
import { AdminProducts } from './pages/admin/products/AdminProducts'
import { AdminReports } from './pages/admin/reports/AdminReports'
import { Login } from './pages/auth/Login'
import { Register } from './pages/auth/Register'
import { Cart } from './pages/cart/Cart'
import { OrderDetail } from './pages/orders/OrderDetail'
import { OrderList } from './pages/orders/OrderList'
import { ProductDetailPage } from './pages/products/ProductDetail'
import { ProductList } from './pages/products/ProductList'

const admin = (element: React.ReactNode) => <RequireAuth admin>{element}</RequireAuth>
const customer = (element: React.ReactNode) => <RequireAuth>{element}</RequireAuth>

/** Danh sách màn hình theo Detail Design 17.1. */
const router = createBrowserRouter([
  {
    element: <Layout />,
    children: [
      { path: '/', element: <Navigate to="/products" replace /> },
      { path: '/login', element: <Login /> },
      { path: '/register', element: <Register /> },
      { path: '/products', element: <ProductList /> },
      { path: '/products/:id', element: <ProductDetailPage /> },
      { path: '/cart', element: <Cart /> },
      { path: '/orders', element: customer(<OrderList />) },
      { path: '/orders/:id', element: customer(<OrderDetail />) },
      { path: '/admin/products', element: admin(<AdminProducts />) },
      { path: '/admin/inventory', element: admin(<AdminInventory />) },
      { path: '/admin/orders', element: admin(<AdminOrders />) },
      { path: '/admin/reports', element: admin(<AdminReports />) },
      { path: '/admin/audit', element: admin(<AdminAudit />) },
      { path: '*', element: <Navigate to="/products" replace /> },
    ],
  },
])

configureClient({ language: currentLanguage, token: storedToken })
document.documentElement.lang = localStorage.getItem('shopflow.lang') === 'en' ? 'en' : 'vi'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <AuthProvider>
      <RouterProvider router={router} />
    </AuthProvider>
  </StrictMode>,
)
