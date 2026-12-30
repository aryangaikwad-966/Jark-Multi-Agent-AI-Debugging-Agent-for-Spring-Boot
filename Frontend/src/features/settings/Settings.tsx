import { useEffect, useState } from 'react'
import { llmApi, repositoryApi } from '../../lib/api'
import type { LlmConfigResponse, Page, RepositoryInfo } from '../../lib/types'

export function Settings({ repositoryId, navigate, onRepositorySelected, onActiveRepositoryRemoved, onReplayOnboarding }: {
  repositoryId?: number
  navigate: (page: Page) => void
  onRepositorySelected: (repository: RepositoryInfo) => void
  onActiveRepositoryRemoved: () => void
  onReplayOnboarding: () => void
}) {
  const [repositories, setRepositories] = useState<RepositoryInfo[]>([])
  const [message, setMessage] = useState<string>()
  const [loading, setLoading] = useState(false)
  const [llmConfig, setLlmConfig] = useState<LlmConfigResponse>()
  const [llmError, setLlmError] = useState<string>()
  const token = localStorage.getItem('jark.accessToken')
  // Loading is derived: no config and no error yet while signed in.
  const loadingLlm = Boolean(token && !llmConfig && !llmError)

  const load = () => {
    if (!token) return
    void repositoryApi.list(token).then(setRepositories).catch((reason: unknown) => setMessage(reason instanceof Error ? reason.message : 'Unable to load repositories.'))
  }
  useEffect(load, [token])

  useEffect(() => {
    if (!token) return
    let active = true
    void llmApi.config(token)
      .then((config) => { if (active) { setLlmConfig(config); setLlmError(undefined) } })
      .catch((reason: unknown) => { if (active) setLlmError(reason instanceof Error ? reason.message : 'Unable to load model configuration.') })
    return () => { active = false }
  }, [token])

  const remove = async (repo: RepositoryInfo) => {
    if (!token) return
    if (!window.confirm(`Delete repository "${repo.name}"? This removes its investigations, findings, plans and reports.`)) return
    try {
      setLoading(true); setMessage(undefined)
      await repositoryApi.remove(repo.id, token)
      setRepositories((current) => current.filter((item) => item.id !== repo.id))
      if (repo.id === repositoryId) {
        onActiveRepositoryRemoved()
      }
      setMessage(`Deleted ${repo.name}.`)
    } catch (reason) { setMessage(reason instanceof Error ? reason.message : 'Unable to delete repository.') } finally { setLoading(false) }
  }

  return <section className="page">
    <div className="page-heading">
      <div><p className="eyebrow">SETTINGS</p><h1>Repositories & preferences</h1><p>Manage connected repositories and inspect the model configuration reported by the backend.</p></div>
    </div>
    {message && <p className="notice" role="status">{message}</p>}
    {!token ? <div className="empty-state"><h2>Sign in to manage repositories.</h2><button className="button secondary" onClick={() => navigate('connect')}>Go to Connect</button></div> : (
      <div className="panel">
        <h2>Connected repositories</h2>
        {repositories.length ? repositories.map((repo) => (
          <div className="finding-card" key={repo.id}>
            <div>
              <p className="eyebrow">{repo.id === repositoryId ? 'ACTIVE · ' : ''}{repo.status}</p>
              <h2>{repo.name}</h2>
              <p className="mono">{repo.url} · {repo.branch} · added {new Date(repo.createdAt).toLocaleDateString()}</p>
            </div>
            <div className="actions">
              {repo.id !== repositoryId && <button className="button secondary" onClick={() => onRepositorySelected(repo)}>Switch</button>}
              <button className="button secondary" disabled={loading} onClick={() => remove(repo)}>Delete</button>
            </div>
          </div>
        )) : <p className="muted">No repositories connected yet.</p>}
      </div>
    )}
    <div className="panel">
      <h2>Preferences</h2>
      <p className="muted">JARK uses the obsidian and green workspace theme. Repositories belong to your signed-in account.</p>
      <div className="actions"><button className="button secondary" onClick={onReplayOnboarding}>Replay agent introductions</button></div>
    </div>
    <div className="panel">
      <h2>Model configuration</h2>
      <p className="muted">Live server configuration (<code>jark.llm.models</code>). Models are deployment configuration — changing them means editing the server config and restarting; this page only reports what is configured. A model is “available” when the backend can build a client for it right now (a Gemini model without its API key reports unavailable).</p>
      {!token ? <p className="muted">Sign in to view model configuration.</p>
        : loadingLlm ? <p className="muted" role="status">Loading model configuration…</p>
        : llmError ? <p className="notice" role="alert">Unable to load model configuration: {llmError}</p>
        : llmConfig ? <>
          <p className="mono">Multi-model stage: {llmConfig.multiModelActive ? 'active' : llmConfig.multiModelEnabled ? 'enabled, but no models configured — the stage is skipped' : 'disabled'}</p>
          {llmConfig.models.length ? llmConfig.models.map((model) => (
            <div className="finding-card" key={model.id}>
              <div>
                <p className="eyebrow">{model.provider} · {model.available ? 'AVAILABLE' : 'UNAVAILABLE'}</p>
                <h2>{model.id}</h2>
                <p className="mono">{model.model} · roles: {model.roles.join(', ') || 'none'} · timeout {model.timeoutMs}ms</p>
              </div>
            </div>
          )) : <p className="muted">No models are configured, so investigations run the single-agent loop only.</p>}
          <p className="mono muted">Budgets — max {llmConfig.budgets.maxModelCalls} model calls · {llmConfig.budgets.maxChallengeRounds} challenge rounds · {llmConfig.budgets.maxHypotheses} hypotheses · {llmConfig.budgets.maxConcurrentModels} concurrent models</p>
        </> : null}
    </div>
  </section>
}
