import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// npm run dev (không có Nginx): /api/v1/... đi thẳng tới từng service trên máy, bỏ tiền tố /api/v1
// như Detail Design 14.7; /api/v1/audit/{service} thành /admin/audit của service đó (6.10).
const SERVICES = { identity: 8081, catalog: 8082, inventory: 8083, order: 8084 } as const
const strip = (path: string) => path.replace(/^\/api\/v1/, '')
const to = (port: number) => ({ target: `http://localhost:${port}`, changeOrigin: false, rewrite: strip })

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      ...Object.fromEntries(
        Object.entries(SERVICES).map(([name, port]) => [
          `^/api/v1/audit/${name}`,
          {
            target: `http://localhost:${port}`,
            changeOrigin: false,
            rewrite: (path: string) => path.replace(/^\/api\/v1\/audit\/[a-z]+/, '/admin/audit'),
          },
        ]),
      ),
      '^/api/v1/(auth|users)': to(SERVICES.identity),
      '^/api/v1/(products|categories|variants|stock)': to(SERVICES.catalog),
      '^/api/v1/(inventory|reservations)': to(SERVICES.inventory),
      '^/api/v1/(orders|admin/orders|admin/reports|admin/jobs)': to(SERVICES.order),
    },
  },
})
