import { useCallback, useEffect, useRef, useState } from 'react'

import { ApiError } from './api/client'

export interface AsyncState<T> {
  data: T | undefined
  error: ApiError | undefined
  loading: boolean
  reload: () => void
}

/**
 * Tải dữ liệu theo deps; hủy kết quả cũ khi deps đổi (kể cả đổi ngôn ngữ, vì tên sản phẩm theo Accept-Language).
 * Giữ dữ liệu cũ trong lúc tải lại để màn hình không nháy.
 */
export function useAsync<T>(load: () => Promise<T>, deps: unknown[]): AsyncState<T> {
  const [data, setData] = useState<T>()
  const [error, setError] = useState<ApiError>()
  const [loading, setLoading] = useState(true)
  const [tick, setTick] = useState(0)
  const loadRef = useRef(load)
  useEffect(() => {
    loadRef.current = load
  })

  useEffect(() => {
    let active = true
    setLoading(true)
    loadRef.current()
      .then((value) => {
        if (!active) return
        setData(value)
        setError(undefined)
      })
      .catch((e: unknown) => {
        if (active) setError(e instanceof ApiError ? e : new ApiError(0, 'UNEXPECTED', String(e)))
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => {
      active = false
    }
  }, [...deps, tick]) // deps do nơi gọi khai báo; load đọc qua ref

  const reload = useCallback(() => setTick((t) => t + 1), [])
  return { data, error, loading, reload }
}

/** Trạng thái của một thao tác ghi: nút tự khóa khi đang gửi (17.2). */
export function useAction() {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<ApiError>()
  const run = useCallback(async <T,>(action: () => Promise<T>): Promise<T | undefined> => {
    setBusy(true)
    setError(undefined)
    try {
      return await action()
    } catch (e) {
      setError(e instanceof ApiError ? e : new ApiError(0, 'UNEXPECTED', String(e)))
      return undefined
    } finally {
      setBusy(false)
    }
  }, [])
  return { busy, error, run, clearError: () => setError(undefined) }
}
