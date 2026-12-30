import { useEffect, useState } from 'react'
import { repositoryApi } from '../../lib/api'
import type { Page, RepositoryInfo } from '../../lib/types'
import { Login } from '../auth/Login'

export function Connect({ navigate, onConnected, onSessionChange, authMode = 'login' }: {
  navigate: (page: Page) => void
  onConnected: (repository: RepositoryInfo) => void
  onSessionChange: (created?: boolean) => void
  authMode?: 'login' | 'register'
}) {
  const [url, setUrl] = useState('')
  const [branch, setBranch] = useState('main')
  const [message, setMessage] = useState<string>()
  const [loading, setLoading] = useState(false)
  const [authenticated, setAuthenticated] = useState(() => Boolean(localStorage.getItem('jark.accessToken')))
  const [repositories, setRepositories] = useState<RepositoryInfo[]>([])
  const [repositoryListResult, setRepositoryListResult] = useState<{ token: string; error?: string }>()
  const [resumeAfterLogin, setResumeAfterLogin] = useState(false)
  const token = localStorage.getItem('jark.accessToken')
  const loadingRepositories = Boolean(authenticated && token && repositoryListResult?.token !== token)
  const repositoryListError = repositoryListResult?.token === token ? repositoryListResult.error : undefined

  useEffect(() => {
    if (!token) return
    let active = true
    void repositoryApi.list(token)
      .then((items) => {
        if (active) {
          setRepositories(items)
          setRepositoryListResult({ token })
          if (resumeAfterLogin && items.length > 0) {
            const repository = items[0]
            onConnected(repository)
            navigate(repository.status === 'READY' ? 'investigate' : 'analysis')
            setResumeAfterLogin(false)
          }
        }
      })
      .catch((reason: unknown) => {
        if (active) setRepositoryListResult({ token, error: reason instanceof Error ? reason.message : 'Unable to load your repositories.' })
      })
    return () => { active = false }
  }, [authenticated, token, navigate, onConnected, resumeAfterLogin])

  const submit = async (event: React.FormEvent) => {
    event.preventDefault(); setMessage(undefined)
    const access = localStorage.getItem('jark.accessToken')
    if (!access) { setMessage('Sign in is required before connecting a real repository.'); return }
    try {
      setLoading(true)
      const repository = await repositoryApi.register(url, branch, access)
      onConnected(repository)
      navigate('analysis')
    } catch (error) { setMessage(error instanceof Error ? error.message : 'Repository connection failed.') } finally { setLoading(false) }
  }

  return <section className="narrow-page">
    <p className="eyebrow">GITHUB REPOSITORY</p>
    <h1>Connect a GitHub repository</h1>
    <p>Connect a repository URL you are authorised to use. JARK clones the selected branch into an isolated workspace and indexes it. This deployment supports public HTTPS GitHub URLs; GitHub OAuth and private repository credentials are not configured by the API.</p>
    {authenticated ? <>
      {loadingRepositories && <p className="muted" role="status">Loading your repositories…</p>}
      {repositoryListError && <p className="notice" role="alert">Unable to load your repositories: {repositoryListError}</p>}
      {repositories.length > 0 && (
        <div className="panel">
          <h2>Authorised repositories</h2>
          {repositories.map((repo) => (
            <div className="finding-card" key={repo.id}>
              <div>
                <p className="eyebrow">{repo.status}</p>
                <h2>{repo.name}</h2>
                <p className="mono">{repo.url} · {repo.branch}</p>
              </div>
              <button className="button secondary" onClick={() => { onConnected(repo); navigate(repo.status === 'READY' ? 'investigate' : 'analysis') }}>Open</button>
            </div>
          ))}
        </div>
      )}
      <form className="form-card" onSubmit={submit}>
        <label>GitHub repository URL<input required value={url} onChange={(event) => setUrl(event.target.value)} placeholder="https://github.com/org/repository.git" /></label>
        <label>Branch<input required value={branch} onChange={(event) => setBranch(event.target.value)} /></label>
        <button className="button primary" disabled={loading}>{loading ? 'Connecting…' : 'Authorise and index'}</button>
      </form>
      <p className="muted">Public HTTPS URLs clone without extra credentials. Private repositories require a URL this JARK deployment can clone. There is no silent GitHub account scrape.</p>
    </> : <Login initialMode={authMode} onAuthenticated={(created) => { setResumeAfterLogin(true); setAuthenticated(true); onSessionChange(created) }} />}
    {message && <p className="notice" role="status">{message}</p>}
  </section>
}
