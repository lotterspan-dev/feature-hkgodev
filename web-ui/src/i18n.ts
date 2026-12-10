import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'

import en from './locales/en.json'
import vi from './locales/vi.json'
import type { Language } from './api/types'

/** vi mặc định (6.9); lựa chọn lưu ở localStorage và gửi qua Accept-Language ở mọi request (17.12). */
export const LANGUAGES: Language[] = ['vi', 'en']
const STORAGE_KEY = 'shopflow.lang'

function initialLanguage(): Language {
  const saved = typeof localStorage === 'undefined' ? null : localStorage.getItem(STORAGE_KEY)
  return saved === 'en' ? 'en' : 'vi'
}

void i18n.use(initReactI18next).init({
  resources: { vi: { translation: vi }, en: { translation: en } },
  lng: initialLanguage(),
  fallbackLng: 'vi',
  interpolation: { escapeValue: false },
})

export function currentLanguage(): Language {
  return i18n.language === 'en' ? 'en' : 'vi'
}

export function changeLanguage(lang: Language): void {
  localStorage.setItem(STORAGE_KEY, lang)
  document.documentElement.lang = lang
  void i18n.changeLanguage(lang)
}

export default i18n
