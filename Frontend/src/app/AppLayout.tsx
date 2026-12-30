import { useEffect, useState, type ReactNode } from 'react'
import type { Page } from '../lib/types'
import { Header } from './Header'
import { Sidebar } from './Sidebar'
import type { RepositoryInfo } from '../lib/types'

export function AppLayout({ children, page, navigate, repository, branch, repositoryId, repositoryStatus, username, onOpenInvestigation, onSelectRepository, onNewInvestigation, onHelp, onSignOut }: { children: ReactNode; page: Page; navigate: (page: Page) => void; repository?: string; branch?: string; repositoryId?: number; repositoryStatus?: string; username?: string; onOpenInvestigation: (id: number) => void; onSelectRepository: (repository: RepositoryInfo) => void; onNewInvestigation: () => void; onHelp?: () => void; onSignOut?: () => void }) {
  const [navigationOpen, setNavigationOpen] = useState(false)
  const [collapsed, setCollapsed] = useState(false)
  useEffect(() => {
    if (!navigationOpen) return
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setNavigationOpen(false)
    }
    window.addEventListener('keydown', closeOnEscape)
    return () => window.removeEventListener('keydown', closeOnEscape)
  }, [navigationOpen])
  const navigateFromDrawer = (next: Page) => {
    navigate(next)
    setNavigationOpen(false)
  }
  return <div className="app-shell">
    <div className={`nav-backdrop ${navigationOpen ? 'is-visible' : ''}`} onClick={() => setNavigationOpen(false)} aria-hidden="true" />
    <Sidebar page={page} navigate={navigateFromDrawer} repositoryId={repositoryId} onOpenInvestigation={onOpenInvestigation} onSelectRepository={onSelectRepository} onNewInvestigation={onNewInvestigation} username={username} onSignOut={onSignOut} open={navigationOpen} collapsed={collapsed} onClose={() => setNavigationOpen(false)} />
    <div className={`workspace ${collapsed ? 'sidebar-collapsed' : ''}`}>
      <Header repository={repository} branch={branch} repositoryStatus={repositoryStatus} username={username} onHelp={onHelp} onSignOut={onSignOut} navigationOpen={navigationOpen} onToggleNavigation={() => {
        if (window.matchMedia('(max-width: 980px)').matches) setNavigationOpen((open) => !open)
        else setCollapsed((value) => !value)
      }} />
      <main><div className="page-transition" key={page}>{children}</div></main>
    </div>
  </div>
}
