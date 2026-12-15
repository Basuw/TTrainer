export type Theme = 'system' | 'light' | 'dark'

export const THEMES: Record<Theme, string> = { system: 'Auto', light: 'Clair', dark: 'Sombre' }

export function currentTheme(): Theme {
  const saved = localStorage.getItem('theme')
  return saved === 'light' || saved === 'dark' ? saved : 'system'
}

export function applyTheme(theme: Theme) {
  if (theme === 'system') delete document.documentElement.dataset.theme
  else document.documentElement.dataset.theme = theme
  localStorage.setItem('theme', theme)
}
