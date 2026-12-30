import { useEffect, useState } from 'react'
import type { Page, RepositoryStatus } from '../../lib/types'
import { repositoryApi } from '../../lib/api'
import { JarkAvatar } from '../../design/JarkAvatar'

export function Analysis({ repositoryId, navigate, onReady }: { repositoryId?: number; navigate: (page: Page) => void; onReady: (status: RepositoryStatus) => void }) {
  const [status, setStatus] = useState<RepositoryStatus>()
  const [error, setError] = useState<string>()
  const token = localStorage.getItem('jark.accessToken')
  useEffect(() => {
    if (!repositoryId || !token) return
    let active = true
    let timer: number | undefined
    const poll = async () => {
      try {
        const next = await repositoryApi.status(repositoryId, token)
        if (!active) return
        setStatus(next)
        if (next.status === 'READY') {
          onReady(next)
          return
        }
        if (next.status === 'FAILED' || next.status === 'INDEX_FAILED') {
          // INDEX_FAILED: the clone is usable but live RAG indexing failed, so
          // retrieval returns nothing — a terminal state, not a retry loop.
          setError(next.errorMessage ?? (next.status === 'INDEX_FAILED'
            ? 'Repository indexing failed, so retrieval has nothing to search. Re-connect the repository to retry.'
            : 'Repository analysis failed.'))
          return
        }
        timer = window.setTimeout(poll, 2500)
      } catch (reason) {
        if (active) setError(reason instanceof Error ? reason.message : 'Unable to read analysis status.')
      }
    }
    void poll()
    return () => {
      active = false
      if (timer !== undefined) window.clearTimeout(timer)
    }
  }, [onReady, repositoryId, token])

  const statusLabel = status?.status ?? 'Checking status'
  const visibleError = error ?? (repositoryId && !token ? 'Sign in to check repository analysis status.' : undefined)
  const isPending = status && ['PENDING', 'CLONING', 'VALIDATING'].includes(status.status)
  const isTerminalFailure = status?.status === 'FAILED' || status?.status === 'INDEX_FAILED'
  return <section className="analysis">
    <JarkAvatar state={isPending || !status ? 'working' : 'idle'} label={isPending ? 'Repository analysis in progress' : 'Repository status'} />
    <div>
      <p className="eyebrow">REPOSITORY ANALYSIS</p>
      <h1>{status?.status === 'READY' ? 'Repository ready' : isTerminalFailure ? 'Analysis stopped' : 'Preparing repository'}</h1>
      {!repositoryId ? <>
        <p className="notice" role="alert">No repository is connected yet.</p>
        <button className="button primary" onClick={() => navigate('connect')}>Connect a repository</button>
      </> : <>
        <div className="panel repository-analysis-status">
          <span className="status-pill"><i className={status?.status === 'READY' ? '' : 'is-pending'} />{statusLabel}</span>
          <p>{status?.status === 'READY'
            ? 'The repository workspace is ready for investigation.'
            : isTerminalFailure
              ? status.errorMessage ?? (status?.status === 'INDEX_FAILED'
                ? 'Repository indexing failed, so retrieval has nothing to search.'
                : 'Repository analysis failed.')
              : 'JARK is preparing the repository. This view reports the backend status; detailed indexing progress is not currently exposed.'}</p>
          {status?.detectedTechnologies?.length ? <p className="mono">{status.detectedTechnologies.join(' · ')}</p> : null}
        </div>
          {visibleError && <p className={`notice ${isTerminalFailure ? 'failure' : ''}`} role="alert">{visibleError}</p>}
        {isTerminalFailure && <button className="button secondary" onClick={() => navigate('connect')}>Return to repositories</button>}
      </>}
    </div>
  </section>
}
