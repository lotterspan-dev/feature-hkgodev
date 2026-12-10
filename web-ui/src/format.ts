import type { Language } from './api/types'

const LOCALES: Record<Language, string> = { vi: 'vi-VN', en: 'en-US' }
/** Hiển thị và gộp theo giờ Việt Nam (quy ước thời gian, CLAUDE.md). */
export const DISPLAY_TIME_ZONE = 'Asia/Ho_Chi_Minh'

export function formatVnd(amount: number, lang: Language): string {
  return new Intl.NumberFormat(LOCALES[lang], { style: 'currency', currency: 'VND', maximumFractionDigits: 0 }).format(amount)
}

export function formatDateTime(iso: string, lang: Language): string {
  return new Intl.DateTimeFormat(LOCALES[lang], {
    dateStyle: 'medium', timeStyle: 'medium', timeZone: DISPLAY_TIME_ZONE,
  }).format(new Date(iso))
}

/** Ngày hôm nay theo giờ Việt Nam, dạng yyyy-MM-dd cho tham số API. */
export function todayVn(offsetDays = 0): string {
  const date = new Date(Date.now() + offsetDays * 86_400_000)
  return new Intl.DateTimeFormat('en-CA', { timeZone: DISPLAY_TIME_ZONE }).format(date)
}
