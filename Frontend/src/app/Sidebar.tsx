import { useEffect, useState } from 'react'
import type { Page } from '../lib/types'
import { JarkAvatar } from '../design/JarkAvatar'
import { investigationApi, repositoryApi } from '../lib/api'
import type { InvestigationSummary, RepositoryInfo } from '../lib/types'

const navigation: Array<{ label: string; page: Page }> = [
  { label: 'Home', page: 'overview' },
  { label: 'Investigation', page: 'investigate' },
  { label: 'Findings', page: 'findings' },
  { label: 'Source', page: 'source' },
  { label: 'Plans', page: 'plans' },
  { label: 'Execution', page: 'execution' },
  { label: 'Verification', page: 'verification' },
  { label: 'Reports', page: 'reports' },
]

const shortLabels: Partial<Record<Page, string>> = {
  overview: 'Home',
  investigate: 'Debug',
  findings: 'Find',
  source: 'Src',
  plans: 'Plan',
  execution: 'Run',
  verification: 'Verify',
  reports: 'Report',
  history: 'Hist',
  settings: 'Config',
}

function historyGroup(startedAt: string) {
  const date = new Date(startedAt)
  const now = new Date()
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
  const day = new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime()
  if (day === today) return 'Today'
  if (day === today - 86400000) return 'Yesterday'
  if (day > today - 7 * 86400000) return 'Previous 7 days'
  return 'Older'
}

export function Sidebar({ page, navigate, repositoryId, onOpenInvestigation, onSelectRepository, onNewInvestigation, username, onSignOut, open, collapsed, onClose }: {
  page: Page
  navigate: (page: Page) => void
  repositoryId?: number
  onOpenInvestigation: (id: number) => void
  onSelectRepository: (repository: RepositoryInfo) => void
  onNewInvestigation: () => void
  username?: string
  onSignOut?: () => void
  open: boolean
  collapsed: boolean
  onClose: () => void
}) {
  const isMobile = typeof window !== 'undefined' && typeof window.matchMedia === 'function' && window.matchMedia('(max-width: 980px)').matches
  const [repositories, setRepositories] = useState<RepositoryInfo[]>([])
  const [investigations, setInvestigations] = useState<InvestigationSummary[]>([])
  const [search, setSearch] = useState('')
  const [loadError, setLoadError] = useState<string>()
  const token = localStorage.getItem('jark.accessToken')
  useEffect(() => {
    if (!token) return
    let active = true
    void repositoryApi.list(token).then((items) => {
      if (active) setRepositories(items)
    }).catch((reason: unknown) => {
      if (active) setLoadError(reason instanceof Error ? reason.message : 'Unable to load repositories.')
    })
    if (repositoryId) {
      void investigationApi.list(repositoryId, token).then((items) => {
        if (active) setInvestigations([...items].sort((a, b) => Date.parse(b.startedAt) - Date.parse(a.startedAt)))
      }).catch((reason: unknown) => {
        if (active) setLoadError(reason instanceof Error ? reason.message : 'Unable to load investigation history.')
      })
    }
    return () => { active = false }
  }, [repositoryId, token])
  const groups = ['Today', 'Yesterday', 'Previous 7 days', 'Older'] as const
  const visibleInvestigations = token && repositoryId
    ? investigations.filter((item) => item.title.toLowerCase().includes(search.toLowerCase()))
    : []
  const visibleRepositories = token ? repositories : []
  const visibleError = token ? loadError : undefined
  return <aside id="workspace-navigation" className={`sidebar ${open ? 'is-open' : ''} ${collapsed ? 'is-collapsed' : ''}`} aria-label="Workspace navigation" aria-hidden={!open && isMobile} inert={!open && isMobile}>
    <div className="drawer-heading">
      <button className="wordmark" onClick={() => navigate('landing')} aria-label="JARK home"><span className="brand-mark"><JarkAvatar state="idle" label="JARK" scale={0.16} /></span><span className="brand-name">JARK</span></button>
      <button className="icon-button drawer-close" onClick={onClose} aria-label="Close workspace navigation">×</button>
    </div>
    <button className="new-investigation" onClick={onNewInvestigation} aria-label="New investigation"><span aria-hidden="true">＋</span><span className="new-investigation-label">New investigation</span></button>
    <label className="history-search">
      <span className="sr-only">Search investigation history</span>
      <input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search history" />
    </label>
    <p className="nav-label">Workspace</p>
    <nav>{navigation.map((item) => <button key={item.page} className="nav-item" aria-label={item.label} data-short={shortLabels[item.page]} aria-current={page === item.page ? 'page' : undefined} onClick={() => navigate(item.page)}>{item.label}</button>)}</nav>
    <section className="sidebar-history" aria-label="Recent investigations">
      <p className="nav-label">History</p>
      {groups.map((group) => {
        const items = visibleInvestigations.filter((item) => historyGroup(item.startedAt) === group)
        if (!items.length) return null
        return <div key={group}>
          <p className="history-group-label">{group}</p>
          {items.slice(0, 12).map((item) => (
            <button key={item.id} className="history-row" title={item.title} onClick={() => onOpenInvestigation(item.id)}>{item.title}</button>
          ))}
        </div>
      })}
      {!visibleInvestigations.length && <p className="sidebar-empty">{visibleError ?? (search ? 'No matching investigations.' : 'No investigations yet.')}</p>}
      {visibleError && visibleInvestigations.length > 0 && <p className="sidebar-error" role="status">{visibleError}</p>}
    </section>
    <section className="sidebar-repositories" aria-label="Repositories">
      <p className="nav-label">Repositories</p>
      {visibleRepositories.map((repository) => (
        <button key={repository.id} className={`repository-row ${repository.id === repositoryId ? 'is-active' : ''}`} title={`${repository.name} · ${repository.status}`} onClick={() => onSelectRepository(repository)}>
          <span className={`health-dot ${repository.status === 'READY' ? 'ready' : repository.status === 'FAILED' || repository.status === 'INDEX_FAILED' ? 'failed' : 'indexing'}`} />
          <span>{repository.name}</span>
        </button>
      ))}
      {!visibleRepositories.length && <p className="sidebar-empty">{visibleError ?? 'No repositories connected'}</p>}
    </section>
    <div className="nav-footer">
      <button className="nav-item" aria-label="History" data-short={shortLabels.history} title="History" onClick={() => navigate('history')}>History</button>
      <button className="nav-item" aria-label="Settings" data-short={shortLabels.settings} title="Settings" onClick={() => navigate('settings')}>Settings</button>
      {username && <div className="sidebar-user">
        <span className="user-avatar" aria-hidden="true">{username.slice(0, 1).toUpperCase()}</span>
        <span className="sidebar-username" title={username}>{username}</span>
        {onSignOut && <button className="icon-button sidebar-sign-out" onClick={onSignOut} aria-label="Sign out">Exit</button>}
      </div>}
    </div>
  </aside>
}
