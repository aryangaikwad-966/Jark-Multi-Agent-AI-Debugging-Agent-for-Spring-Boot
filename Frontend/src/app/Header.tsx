import { JarkAvatar } from '../design/JarkAvatar'
import { useEffect, useState } from 'react'
import { llmApi } from '../lib/api'

export function Header({ repository, branch, repositoryStatus, username, onHelp, onSignOut, navigationOpen, onToggleNavigation }: { repository?: string; branch?: string; repositoryStatus?: string; username?: string; onHelp?: () => void; onSignOut?: () => void; navigationOpen: boolean; onToggleNavigation: () => void }) {
  const status = repository ? (repositoryStatus ?? 'Connecting') : 'Sleeping'
  const [modelName, setModelName] = useState<string>()
  const [modelError, setModelError] = useState<string>()
  const [theme, setTheme] = useState<'dark' | 'light'>(() => localStorage.getItem('jark.theme') === 'light' ? 'light' : 'dark')
  useEffect(() => {
    const token = localStorage.getItem('jark.accessToken')
    if (!token) return
    let active = true
    void llmApi.config(token).then((config) => {
      if (!active) return
      const available = config.models.find((model) => model.available)
      setModelName(available ? `${available.provider} / ${available.model}` : undefined)
      setModelError(available ? undefined : 'No configured model is currently available.')
    }).catch((reason: unknown) => {
      if (active) setModelError(reason instanceof Error ? reason.message : 'Unable to load model configuration.')
    })
    return () => { active = false }
  }, [username])
  const toggleTheme = () => {
    const next = theme === 'dark' ? 'light' : 'dark'
    setTheme(next)
    document.documentElement.dataset.theme = next
    localStorage.setItem('jark.theme', next)
  }
  return <header className="topbar">
    <button className="icon-button nav-toggle" onClick={onToggleNavigation} aria-label="Toggle workspace navigation" aria-expanded={navigationOpen} aria-controls="workspace-navigation"><span aria-hidden="true">=</span></button>
    <div className="topbar-title">
      <span className="topbar-avatar"><JarkAvatar state={!repository || status === 'READY' ? 'idle' : 'thinking'} label="JARK avatar" scale={0.14} /></span>
      <span className="repository-pill" title={repository}>{repository ?? 'No repository connected'}</span>
      {branch && <span className="branch-name">{branch}</span>}
    </div>
    <span className="topbar-spacer" />
    <span className="model-indicator" title={modelError ?? modelName ?? 'Sign in to load model status'}>{modelName ?? (modelError ? 'Models unavailable' : '')}</span>
    <button className="icon-button theme-toggle" onClick={toggleTheme} aria-label={`Switch to ${theme === 'dark' ? 'light' : 'dark'} theme`}>{theme === 'dark' ? 'Light' : 'Dark'}</button>
    {onHelp && <button className="icon-button help-toggle" onClick={onHelp} aria-label="Open JARK guide">?</button>}
    {username && <span className="user-avatar" title={username} aria-label={username}>{username.slice(0, 1).toUpperCase()}</span>}
    {onSignOut && <button className="icon-button sign-out" onClick={onSignOut} aria-label="Sign out">Exit</button>}
  </header>
}
