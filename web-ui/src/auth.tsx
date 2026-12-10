import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react'

import type { Role } from './api/types'

/** Phiên đăng nhập: access token JWT RS256 (9.1) lưu ở localStorage; vai trò đọc từ claim roles để ẩn hiện menu. */
const STORAGE_KEY = 'shopflow.token'

export interface Session {
  token: string
  userId: string
  roles: Role[]
  expiresAt: number
}

export function parseToken(token: string): Session | null {
  try {
    const part = token.split('.')[1]
    const binary = atob(part.replace(/-/g, '+').replace(/_/g, '/'))
    const json = new TextDecoder().decode(Uint8Array.from(binary, (c) => c.charCodeAt(0)))
    const claims = JSON.parse(json) as { sub?: string; roles?: Role[]; exp?: number }
    if (!claims.sub || !claims.exp) return null
    return { token, userId: claims.sub, roles: claims.roles ?? [], expiresAt: claims.exp * 1000 }
  } catch {
    return null
  }
}

function loadSession(): Session | null {
  const token = localStorage.getItem(STORAGE_KEY)
  const session = token ? parseToken(token) : null
  if (session && session.expiresAt > Date.now()) return session
  localStorage.removeItem(STORAGE_KEY)
  return null
}

interface AuthValue {
  session: Session | null
  isAdmin: boolean
  signIn: (token: string) => void
  signOut: () => void
}

const AuthContext = createContext<AuthValue | null>(null)

/** Token đọc đồng bộ cho API client (không qua React state). */
export function storedToken(): string | null {
  const session = loadSession()
  return session?.token ?? null
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(loadSession)
  const signIn = useCallback((token: string) => {
    localStorage.setItem(STORAGE_KEY, token)
    setSession(parseToken(token))
  }, [])
  const signOut = useCallback(() => {
    localStorage.removeItem(STORAGE_KEY)
    setSession(null)
  }, [])
  const value = useMemo(
    () => ({ session, isAdmin: session?.roles.includes('ADMIN') ?? false, signIn, signOut }),
    [session, signIn, signOut],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthValue {
  const value = useContext(AuthContext)
  if (!value) throw new Error('useAuth outside AuthProvider')
  return value
}
