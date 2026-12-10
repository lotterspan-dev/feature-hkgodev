import { readdirSync, readFileSync, statSync } from 'node:fs'
import { join } from 'node:path'

import { describe, expect, it } from 'vitest'

import en from './locales/en.json'
import vi from './locales/vi.json'
import { safeNext } from './paths'

function keys(obj: object, prefix = ''): string[] {
  return Object.entries(obj).flatMap(([k, v]) =>
    typeof v === 'object' && v !== null ? keys(v, `${prefix}${k}.`) : [`${prefix}${k}`])
}

function sources(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name)
    if (statSync(path).isDirectory()) return sources(path)
    return /\.tsx?$/.test(name) && !name.endsWith('.test.ts') ? [path] : []
  })
}

describe('i18n (6.9, 17.2)', () => {
  it('vi and en have exactly the same keys', () => {
    expect(keys(en).sort()).toEqual(keys(vi).sort())
  })

  it('every literal t("...") key used in the code exists', () => {
    const known = new Set(keys(vi))
    const used = sources(import.meta.dirname).flatMap((file) =>
      [...readFileSync(file, 'utf8').matchAll(/\bt\('([a-zA-Z0-9_.]+)'/g)].map((m) => m[1]))
    expect(used.filter((k) => !known.has(k))).toEqual([])
  })

  it('every order status and cancel reason has a label', () => {
    for (const s of ['PENDING', 'RESERVED', 'PAID', 'SHIPPED', 'CANCELLED']) expect(keys(vi)).toContain(`order.status.${s}`)
    for (const r of ['OUT_OF_STOCK', 'RESERVATION_EXPIRED', 'CUSTOMER_CANCELLED', 'ADMIN_CANCELLED', 'COMMIT_FAILED']) {
      expect(keys(vi)).toContain(`order.cancelReason.${r}`)
    }
  })
})

describe('login redirect', () => {
  it('only follows same-origin paths (no open redirect via ?next=)', () => {
    expect(safeNext('/orders/1')).toBe('/orders/1')
    expect(safeNext('//evil.example')).toBe('/products')
    expect(safeNext('https://evil.example')).toBe('/products')
    expect(safeNext(null)).toBe('/products')
  })
})
