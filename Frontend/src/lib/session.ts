const TOKEN = 'jark.accessToken'
const USERNAME = 'jark.username'
const USER_ID = 'jark.userId'
const THEME = 'jark.theme'
const WELCOME = 'jark.welcomeSeen'
const SIDEBAR = 'jark.sidebarCollapsed'
const REPOSITORY = 'jark.activeRepository'

export const session = {
  token: () => localStorage.getItem(TOKEN) ?? undefined,
  username: () => localStorage.getItem(USERNAME) ?? undefined,
  userId: () => localStorage.getItem(USER_ID) ?? undefined,
  setAuth: (accessToken: string, username: string, userId: number) => {
    localStorage.setItem(TOKEN, accessToken)
    localStorage.setItem(USERNAME, username)
    localStorage.setItem(USER_ID, String(userId))
  },
  clearAuth: () => {
    localStorage.removeItem(TOKEN)
    localStorage.removeItem(USERNAME)
    localStorage.removeItem(USER_ID)
    localStorage.removeItem(REPOSITORY)
  },
  welcomeSeen: () => localStorage.getItem(WELCOME) === 'true',
  markWelcomeSeen: () => {
    localStorage.setItem(WELCOME, 'true')
    localStorage.removeItem('jark.introStep')
  },
  clearWelcome: () => localStorage.removeItem(WELCOME),
  theme: (): 'dark' | 'light' => (localStorage.getItem(THEME) === 'light' ? 'light' : 'dark'),
  setTheme: (theme: 'dark' | 'light') => localStorage.setItem(THEME, theme),
  sidebarCollapsed: () => localStorage.getItem(SIDEBAR) === 'true',
  setSidebarCollapsed: (collapsed: boolean) => localStorage.setItem(SIDEBAR, String(collapsed)),
}
