// 화면 모드(라이트·다크) 관리 — 앱(app/src/theme/ThemeContext.tsx)과 같은 세 가지 선택
// - system: 기기(브라우저) 설정을 따름 / light / dark
// - 고른 값은 localStorage에 저장, <html>에 dark 클래스를 붙여 index.css의 다크 색이 적용되게 함
// - 새로고침 때 밝게 번쩍이지 않도록 index.html의 인라인 스크립트가 같은 규칙으로 먼저 클래스를 붙임

export type ThemePreference = 'system' | 'light' | 'dark'

const STORAGE_KEY = 'donkimi_theme'
const media = () => window.matchMedia('(prefers-color-scheme: dark)')

export function getThemePreference(): ThemePreference {
  const v = localStorage.getItem(STORAGE_KEY)
  return v === 'light' || v === 'dark' ? v : 'system'
}

export function isDarkFor(pref: ThemePreference): boolean {
  return pref === 'dark' || (pref === 'system' && media().matches)
}

export function applyTheme(pref: ThemePreference = getThemePreference()) {
  const dark = isDarkFor(pref)
  document.documentElement.classList.toggle('dark', dark)
  // 모바일 브라우저 주소창 색도 맞춤
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', dark ? '#111318' : '#3182F6')
}

export function setThemePreference(pref: ThemePreference) {
  if (pref === 'system') localStorage.removeItem(STORAGE_KEY)
  else localStorage.setItem(STORAGE_KEY, pref)
  applyTheme(pref)
}

// 앱 시작 시 한 번: 현재 값 적용 + 시스템 모드일 때 기기 설정이 바뀌면 따라감
export function initTheme() {
  applyTheme()
  media().addEventListener('change', () => {
    if (getThemePreference() === 'system') applyTheme('system')
  })
}
