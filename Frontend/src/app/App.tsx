import { useCallback, useEffect, useState } from 'react'
import { Analysis } from '../features/analysis/Analysis'
import { Connect } from '../features/connect/Connect'
import { Findings } from '../features/findings/Findings'
import { Investigate } from '../features/investigate/Investigate'
import { Landing } from '../features/landing/Landing'
import { Overview } from '../features/overview/Overview'
import { Plans } from '../features/plans/Plans'
import { Execution } from '../features/execution/Execution'
import { Reports } from '../features/reports/Reports'
import { History } from '../features/history/History'
import { Settings } from '../features/settings/Settings'
import { SourceViewer } from '../features/source/SourceViewer'
import { UnavailablePanel } from '../design/UnavailablePanel'
import type { Page, RepositoryInfo, RepositoryStatus } from '../lib/types'
import { AppLayout } from './AppLayout'
import { WelcomeModal } from '../design/WelcomeModal'
import { Login } from '../features/auth/Login'
import { PublicChrome } from './PublicChrome'
import { Onboarding } from '../design/Onboarding'

const validPages: Page[] = ['landing', 'login', 'signup', 'connect', 'analysis', 'overview', 'investigate', 'findings', 'plans', 'execution', 'verification', 'reports', 'history', 'settings', 'source']
function readPage(): Page { const candidate = window.location.hash.slice(1) as Page; return validPages.includes(candidate) ? candidate : 'landing' }

export function App() {
  const [page, setPage] = useState<Page>(readPage)
  const [repository, setRepository] = useState<RepositoryInfo | undefined>(() => {
    try { return JSON.parse(localStorage.getItem('jark.activeRepository') ?? '') as RepositoryInfo } catch { return undefined }
  })
  const [repositoryStatus, setRepositoryStatus] = useState<RepositoryStatus>()
  const [selectedInvestigationId, setSelectedInvestigationId] = useState<number>()
  const [threadVersion, setThreadVersion] = useState(0)
  const [sourcePath, setSourcePath] = useState<string>()
  const [username, setUsername] = useState(() => localStorage.getItem('jark.username') ?? undefined)
  const [showWelcome, setShowWelcome] = useState(false)
  const [showIntroductions, setShowIntroductions] = useState(false)
  const closeWelcome = () => setShowWelcome(false)
  const navigate = useCallback((next: Page) => { window.location.hash = next; setPage(next) }, [])
  useEffect(() => { const sync = () => setPage(readPage()); window.addEventListener('hashchange', sync); return () => window.removeEventListener('hashchange', sync) }, [])
  useEffect(() => { document.documentElement.dataset.theme = localStorage.getItem('jark.theme') === 'light' ? 'light' : 'dark' }, [])
  useEffect(() => { if (repository) localStorage.setItem('jark.activeRepository', JSON.stringify(repository)); else localStorage.removeItem('jark.activeRepository') }, [repository])
  useEffect(() => {
    if (page !== 'landing' || !username || !repository) return
    window.location.hash = repository.status === 'READY' ? 'investigate' : 'analysis'
  }, [page, username, repository, navigate])
  const selectRepository = useCallback((next: RepositoryInfo) => {
    setRepository(next)
    setRepositoryStatus(undefined)
    setSelectedInvestigationId(undefined)
  }, [])
  const openInvestigation = useCallback((id: number) => {
    setSelectedInvestigationId(id)
    navigate('investigate')
  }, [navigate])
  const captureInvestigationId = useCallback((id: number) => setSelectedInvestigationId(id), [])
  const handleRepositoryReady = useCallback((status: RepositoryStatus) => {
    setRepositoryStatus(status)
    setRepository((current) => current ? { ...current, name: status.name, status: status.status, updatedAt: status.lastUpdatedAt } : current)
    navigate('investigate')
  }, [navigate])
  const startNewInvestigation = useCallback(() => {
    setSelectedInvestigationId(undefined)
    setThreadVersion((version) => version + 1)
    navigate('investigate')
  }, [navigate])
  const signOut = () => {
    for (const key of ['jark.accessToken', 'jark.username', 'jark.userId', 'jark.activeRepository']) localStorage.removeItem(key)
    setUsername(undefined); setRepository(undefined); setRepositoryStatus(undefined); setSelectedInvestigationId(undefined); navigate('landing')
  }
  const screen = (() => {
    if (page === 'landing') return <Landing navigate={navigate} />
    if (page === 'login' || page === 'signup') return <section className="narrow-page auth-page"><Login initialMode={page === 'signup' ? 'register' : 'login'} onAuthenticated={(created) => { setUsername(localStorage.getItem('jark.username') ?? undefined); setShowIntroductions(Boolean(created) && localStorage.getItem('jark.welcomeSeen') !== 'true'); navigate('connect') }} /></section>
    if (page === 'connect') return <Connect navigate={navigate} onConnected={selectRepository} onSessionChange={(created) => { setUsername(localStorage.getItem('jark.username') ?? undefined); setShowIntroductions(Boolean(created) && localStorage.getItem('jark.welcomeSeen') !== 'true') }} />
    if (page === 'analysis') return <Analysis repositoryId={repository?.id} navigate={navigate} onReady={handleRepositoryReady} />
    if (page === 'overview') return <Overview repositoryId={repository?.id} repository={repositoryStatus} navigate={navigate} />
    if (page === 'investigate') return <Investigate
      key={threadVersion}
      repositoryId={repository?.id}
      investigationId={selectedInvestigationId}
      onNewInvestigation={() => setSelectedInvestigationId(undefined)}
      onInvestigationId={captureInvestigationId}
      onAnalysis={() => undefined}
      navigate={navigate}
      onOpenInspector={(tab) => navigate(tab === 'evidence' ? 'findings' : tab === 'remediation' ? 'plans' : tab === 'report' ? 'reports' : tab === 'source' ? 'source' : 'overview')}
    />
    if (page === 'findings') return <Findings repositoryId={repository?.id} navigate={navigate} onOpenSource={(path) => { setSourcePath(path); navigate('source') }} />
    if (page === 'plans') return <Plans repositoryId={repository?.id} />
    if (page === 'execution') return <Execution repositoryId={repository?.id} />
    if (page === 'verification') return <Execution repositoryId={repository?.id} initialTab="verification" />
    if (page === 'reports') return <Reports repositoryId={repository?.id} investigationId={selectedInvestigationId} />
    if (page === 'history') return <History
      repositoryId={repository?.id}
      onOpenInvestigation={openInvestigation}
      onOpenReport={(id) => { setSelectedInvestigationId(id); navigate('reports') }}
    />
    if (page === 'settings') return <Settings
      repositoryId={repository?.id}
      navigate={navigate}
      onRepositorySelected={(next) => { selectRepository(next); navigate('overview') }}
      onActiveRepositoryRemoved={() => { setRepository(undefined); setRepositoryStatus(undefined); navigate('connect') }}
      onReplayOnboarding={() => { localStorage.removeItem('jark.welcomeSeen'); setShowIntroductions(true) }}
    />
    if (page === 'source') return <SourceViewer repositoryId={repository?.id} initialPath={sourcePath} />
    return <UnavailablePanel title="Page" detail="This page is not available yet." />
  })()
  if (page === 'landing' || page === 'login' || page === 'signup' || page === 'connect') return <PublicChrome navigate={navigate} username={username} onSignOut={username ? signOut : undefined} theme={localStorage.getItem('jark.theme') === 'light' ? 'light' : 'dark'} onToggleTheme={() => { const next = localStorage.getItem('jark.theme') === 'light' ? 'dark' : 'light'; localStorage.setItem('jark.theme', next); document.documentElement.dataset.theme = next }}>{screen}</PublicChrome>
  return <>
    <AppLayout page={page} navigate={navigate} repository={repository?.name} branch={repository?.branch} repositoryId={repository?.id} repositoryStatus={repositoryStatus?.status ?? repository?.status} username={username} onOpenInvestigation={openInvestigation} onSelectRepository={(next) => { selectRepository(next); navigate(next.status === 'READY' ? 'investigate' : 'analysis') }} onNewInvestigation={startNewInvestigation} onHelp={() => setShowWelcome(true)} onSignOut={username ? signOut : undefined}>{screen}</AppLayout>
    {showWelcome && <WelcomeModal onClose={closeWelcome} />}
    {showIntroductions && <Onboarding onComplete={() => { localStorage.setItem('jark.welcomeSeen', 'true'); setShowIntroductions(false) }} />}
  </>
}
