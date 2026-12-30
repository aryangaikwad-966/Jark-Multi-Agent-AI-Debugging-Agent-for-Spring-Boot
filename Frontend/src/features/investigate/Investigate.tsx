import { useEffect, useRef, useState } from 'react'
import { AgentTeam } from '../../design/AgentTeam'
import { agentFromTrace } from '../../design/agentProfiles'
import { investigationApi, llmApi, subscribeToInvestigationEvents } from '../../lib/api'
import { workflowStageIndex } from '../../lib/status'
import type { AgentTrace, InvestigationAnalysis, Page, ReproductionTestView } from '../../lib/types'

const TERMINAL_STATUSES = new Set(['COMPLETED', 'FAILED_INSUFFICIENT_EVIDENCE', 'REJECTED_OUT_OF_SCOPE'])
const STAGES = [
  { label: 'Investigate', key: 'investigation' },
  { label: 'Diagnose', key: 'falsification' },
  { label: 'Verify', key: 'verification' },
  { label: 'Remediate', key: 'remediation' },
]

export function Investigate({
  repositoryId,
  investigationId,
  repositoryName,
  branch,
  onNewInvestigation,
  onInvestigationId,
  onAnalysis,
  navigate,
  onOpenInspector,
}: {
  repositoryId?: number
  investigationId?: number
  repositoryName?: string
  branch?: string
  onNewInvestigation: () => void
  onInvestigationId: (id: number) => void
  onAnalysis: (analysis?: InvestigationAnalysis, tests?: ReproductionTestView[]) => void
  navigate: (page: Page) => void
  onOpenInspector: (tab: 'evidence' | 'source' | 'remediation' | 'report' | 'repository') => void
}) {
  const [message, setMessage] = useState('')
  const [sent, setSent] = useState<string>()
  const [traces, setTraces] = useState<AgentTrace[]>([])
  const [status, setStatus] = useState('IDLE')
  const [error, setError] = useState<string>()
  const [analysis, setAnalysis] = useState<InvestigationAnalysis>()
  const [reproTests, setReproTests] = useState<ReproductionTestView[]>([])
  const [models, setModels] = useState<Array<{ id: string; provider: string; model: string; available: boolean }>>([])
  const [selectedModel, setSelectedModel] = useState('')
  const [modelError, setModelError] = useState<string>()
  const [streamNotice, setStreamNotice] = useState<string>()
  const composerRef = useRef<HTMLTextAreaElement>(null)
  const formRef = useRef<HTMLFormElement>(null)
  const logRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const token = localStorage.getItem('jark.accessToken')
    if (!token) return
    let active = true
    void llmApi.config(token).then((config) => {
      if (!active) return
      setModels(config.models)
      const available = config.models.find((model) => model.available)
      if (available) setSelectedModel(available.id)
      else setModelError('No configured model is currently available.')
    }).catch((reason: unknown) => {
      if (active) setModelError(reason instanceof Error ? reason.message : 'Unable to load model configuration.')
    })
    return () => { active = false }
  }, [])

  useEffect(() => {
    const textarea = composerRef.current
    if (!textarea) return
    textarea.style.height = 'auto'
    textarea.style.height = `${Math.min(textarea.scrollHeight, 200)}px`
  }, [message])

  useEffect(() => {
    const token = localStorage.getItem('jark.accessToken')
    if (!repositoryId || !token) return
    return subscribeToInvestigationEvents(repositoryId, token, (trace) => {
      setStreamNotice(undefined)
      setTraces((current) => current.some((item) => item.id === trace.id) ? current : [...current, trace])
    }, (next) => {
      setStreamNotice(undefined)
      setStatus(next)
    }, setStreamNotice, investigationId, onInvestigationId)
  }, [repositoryId, investigationId, onInvestigationId])

  useEffect(() => {
    const token = localStorage.getItem('jark.accessToken')
    if (!repositoryId || !token || (!investigationId && !TERMINAL_STATUSES.has(status))) return
    let active = true
    const loadInvestigation = async () => {
      try {
        const investigations = await investigationApi.list(repositoryId, token)
        const target = investigationId
          ? investigations.find((item) => item.id === investigationId)
          : [...investigations].sort((a, b) => Date.parse(b.startedAt) - Date.parse(a.startedAt))[0]
        if (!active) return
        if (!target) {
          setError('That investigation is no longer available for this repository.')
          return
        }
        if (investigationId) setStatus(target.status)
        setSent(target.title)
        const [traceResult, analysisResult, reproductionResult] = await Promise.allSettled([
          investigationApi.traces(repositoryId, target.id, token),
          investigationApi.analysis(repositoryId, target.id, token),
          investigationApi.reproductionTests(repositoryId, target.id, token),
        ])
        if (!active) return
        if (traceResult.status === 'fulfilled' && traceResult.value.length > 0) setTraces(traceResult.value)
        const nextAnalysis = analysisResult.status === 'fulfilled' ? analysisResult.value : undefined
        const nextTests = reproductionResult.status === 'fulfilled' ? reproductionResult.value : []
        if (nextAnalysis) setAnalysis(nextAnalysis)
        setReproTests(nextTests)
        onAnalysis(nextAnalysis, nextTests)
        const failures = [traceResult, analysisResult, reproductionResult].filter((result) => result.status === 'rejected')
        if (failures.length) setError('Some saved investigation details could not be loaded.')
      } catch (reason) {
        if (active) setError(reason instanceof Error ? reason.message : 'Unable to load saved investigation.')
      }
    }
    void loadInvestigation()
    return () => { active = false }
  }, [repositoryId, status, investigationId, onAnalysis])

  useEffect(() => {
    logRef.current?.scrollTo({ top: logRef.current.scrollHeight })
  }, [traces, sent, status])

  const submit = async (event: React.FormEvent) => {
    event.preventDefault(); if (!message.trim()) return
    const request = message.trim()
    onNewInvestigation()
    setSent(request); setMessage(''); setStatus('IDLE'); setError(undefined); setAnalysis(undefined); setTraces([]); setReproTests([]); onAnalysis(undefined, [])
    const token = localStorage.getItem('jark.accessToken')
    if (!repositoryId || !token) { setError('Connect an authenticated repository to run a real investigation.'); return }
    try { await investigationApi.start(repositoryId, request, token) } catch (reason) { setError(reason instanceof Error ? reason.message : 'Unable to start investigation.') }
  }
  const hasRepository = Boolean(repositoryId)
  const activeStage = workflowStageIndex(status, Boolean(analysis?.hypotheses.length))
  const lastTrace = traces.at(-1)
  const activeAgent = !lastTrace || TERMINAL_STATUSES.has(status.toUpperCase())
    ? undefined
    : agentFromTrace(lastTrace.stepType, lastTrace.description)
  const submitOnEnter = (event: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault()
      formRef.current?.requestSubmit()
    }
  }

  return <section className="investigate">
    <div className="workflow-rail" aria-label="JARK workflow">
      {STAGES.map((stage, index) => (
        <div className={`workflow-step ${index === activeStage ? 'active' : ''} ${index < activeStage ? 'done' : ''}`} key={stage.key}>
          <b>{index < activeStage ? '✓' : index + 1}</b>
          <span>{stage.label}</span>
        </div>
      ))}
    </div>
    <AgentTeam activeAgent={activeAgent} statusLine={lastTrace?.description} />
    <div className="chat-log" role="log" aria-live="polite" ref={logRef}>
      {!repositoryId && <div className="empty-copy">
        <p>Connect a GitHub repository to investigate its code and evidence.</p>
        <button className="button secondary" type="button" onClick={() => navigate('connect')}>Connect GitHub</button>
      </div>}
      {sent && <p className="message user">{sent}</p>}
      {traces.length > 0 && <div className="trace-thread">
        <p className="message agent">Investigation activity <span className="status-chip">{status}</span></p>
        {traces.map((trace, index) => {
          const agentId = agentFromTrace(trace.stepType, trace.description)
          return <details className={`trace-line ${index === traces.length - 1 ? 'is-current' : ''} ${index >= traces.length - 12 ? 'trace-enter' : ''}`} key={trace.id} open={index === traces.length - 1}>
            <summary>
              <span className={`agent-tag agent-tag-${agentId}`}>{agentId}</span>
              <span className="trace-type">{trace.stepType}</span>
              <span>{trace.description}</span>
            </summary>
            <div className="trace-details">
              <time dateTime={trace.timestamp}>{new Date(trace.timestamp).toLocaleTimeString()}</time>
              {trace.observation && <p>{trace.observation}</p>}
            </div>
          </details>
        })}
      </div>}
      {!sent && !traces.length && repositoryId && <p className="empty-copy">Ask about a failure, paste a stack trace, or describe a Spring Boot behaviour. Agents only work from this repository.</p>}
      {status === 'REJECTED_OUT_OF_SCOPE' && <p className="chat-result">That request is outside this repository investigation. Rephrase it as a question about the connected codebase.</p>}
      {status === 'FAILED_INSUFFICIENT_EVIDENCE' && <p className="chat-result">A root cause could not be verified from the evidence available. Try a narrower question or include more context.</p>}
      {TERMINAL_STATUSES.has(status) && <div className="chat-next-actions">
        <button className="button secondary" type="button" onClick={() => onOpenInspector('evidence')}>Open evidence</button>
        <button className="button secondary" type="button" onClick={() => onOpenInspector('remediation')}>Review remediation</button>
        {investigationId && <button className="button secondary" type="button" onClick={() => onOpenInspector('report')}>Open report</button>}
      </div>}
      {reproTests.length > 0 && <section className="reproduction-results" aria-label="Reproduction test results"><p className="eyebrow">Reproduction evidence</p>{reproTests.map((test) => <div className="finding-card" key={test.id}><strong>{test.outcome ?? 'Outcome unavailable'}</strong><p>{test.testClassName ?? test.testFilePath ?? `Test ${test.id}`}</p>{test.failureAnalysis && <p className="muted">{test.failureAnalysis}</p>}</div>)}</section>}
      {analysis?.hypotheses.slice(0, 3).map((hypothesis) => {
        const root = typeof hypothesis.diagnosis?.rootCause === 'string' ? hypothesis.diagnosis.rootCause : hypothesis.status
        return <button type="button" className="inline-finding" key={hypothesis.id} onClick={() => onOpenInspector('evidence')}>
          <span className={`status-chip status-${hypothesis.status.toLowerCase()}`}>{hypothesis.status}</span>
          <span>{root}</span>
        </button>
      })}
      {error && <p className="notice failure" role="alert">{error}</p>}
      {streamNotice && <p className="notice" role="status">{streamNotice}</p>}
    </div>
    {hasRepository && !sent && <div className="prompt-chips">{['Understand this repository', 'Investigate an issue', 'Explain verification'].map((prompt) => <button key={prompt} type="button" onClick={() => { setMessage(prompt); composerRef.current?.focus() }}>{prompt}</button>)}</div>}
    {modelError && <p className="composer-error" role="status">{modelError}</p>}
    <form className="composer" ref={formRef} onSubmit={submit}>
      <div className="composer-context">
        <span className="mono">{repositoryName ?? 'No repository'}</span>
        {branch && <span className="mono">{branch}</span>}
      </div>
      <label className="sr-only" htmlFor="investigation-message">Ask JARK</label>
      <textarea ref={composerRef} id="investigation-message" value={message} disabled={!hasRepository} onKeyDown={submitOnEnter} onChange={(event) => setMessage(event.target.value)} placeholder={hasRepository ? 'Ask JARK about this repository, or paste a log / stack trace…' : 'Connect a repository to start'} rows={1} />
      <div className="composer-actions">
        {models.length > 0 && <select className="model-picker" value={selectedModel} disabled aria-label="Configured model" title="Model selection is controlled by the backend">
          {models.map((model) => <option key={model.id} value={model.id} disabled={!model.available}>{model.provider} / {model.model}{model.available ? '' : ' (unavailable)'}</option>)}
        </select>}
        <button className="send-button" disabled={!hasRepository || !message.trim()} aria-label="Send investigation">↑</button>
      </div>
    </form>
    <p className="composer-helper">Enter to send · Shift+Enter for a new line. Agents act only on live backend events.</p>
  </section>
}
