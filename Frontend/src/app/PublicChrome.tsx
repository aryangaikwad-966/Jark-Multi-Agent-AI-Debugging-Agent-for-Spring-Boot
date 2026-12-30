import type { Page } from '../lib/types'
import { JarkAvatar } from '../design/JarkAvatar'

export function PublicChrome({
  children,
  navigate,
  username,
  onSignOut,
  theme,
  onToggleTheme,
}: {
  children: React.ReactNode
  navigate: (page: Page) => void
  username?: string
  onSignOut?: () => void
  theme: 'dark' | 'light'
  onToggleTheme: () => void
}) {
  return <div className="public-shell">
    <header className="public-nav">
      <button className="wordmark" type="button" onClick={() => navigate('landing')} aria-label="JARK home">
        <span className="brand-glyph"><JarkAvatar state="idle" label="JARK" scale={0.16} /></span>
        <span className="brand-name">JARK</span>
      </button>
      <nav className="public-nav-links" aria-label="Account">
        <button className="icon-button theme-toggle" onClick={onToggleTheme} aria-label={`Switch to ${theme === 'dark' ? 'light' : 'dark'} theme`}>{theme === 'dark' ? 'Light' : 'Dark'}</button>
        {username ? <>
          <span className="user-avatar" title={username}>{username.slice(0, 1).toUpperCase()}</span>
          <button className="button secondary" type="button" onClick={() => navigate('investigate')}>Open workspace</button>
          {onSignOut && <button className="text-button" type="button" onClick={onSignOut}>Sign out</button>}
        </> : <>
          <button className="text-button" type="button" onClick={() => navigate('login')}>Sign in</button>
          <button className="button secondary" type="button" onClick={() => navigate('signup')}>Sign up</button>
          <button className="button primary" type="button" onClick={() => navigate('connect')}>Connect GitHub</button>
        </>}
      </nav>
    </header>
    {children}
  </div>
}
