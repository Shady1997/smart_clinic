import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import ar from './ar.json';
import en from './en.json';

export type Language = 'ar' | 'en';
const KEY = 'sc.language';

function initialLanguage(): Language {
  const saved = localStorage.getItem(KEY);
  if (saved === 'ar' || saved === 'en') return saved;
  return navigator.language?.startsWith('ar') ? 'ar' : 'en';
}

i18n.use(initReactI18next).init({
  resources: { ar: { translation: ar }, en: { translation: en } },
  lng: initialLanguage(),
  fallbackLng: 'en',
  interpolation: { escapeValue: false },
});

export function setLanguage(lang: Language) {
  localStorage.setItem(KEY, lang);
  void i18n.changeLanguage(lang);
}

export function applyDocumentDirection(lang: string) {
  document.documentElement.lang = lang;
  document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
}

export default i18n;
