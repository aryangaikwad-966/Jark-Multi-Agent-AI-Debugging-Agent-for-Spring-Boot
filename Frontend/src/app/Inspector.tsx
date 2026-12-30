import { Execution } from '../features/execution/Execution'
import { Findings } from '../features/findings/Findings'
import { Plans } from '../features/plans/Plans'
import { Reports } from '../features/reports/Reports'
import { SourceViewer } from '../features/source/SourceViewer'
import type { InspectorTab, Page, RepositoryInfo, RepositoryStatus, InvestigationAnalysis, ReproductionTestView } from '../lib/types'

const tabs: Array<{ id: InspectorTab; label: string }> = [
  { id: 'repository', label: 'Repository' },
  { id: 'evidence', label: 'Evidence' },
  { id: 'source', label: 'Source' },
  { id: 'remediation', label: 'Remediation' },
  { id: 'report', label: 'Report' },
]

export function Inspector({
  open,
  tab,
  onTab,
  onClose,
  repository,
  repositoryStatus,
  analysis,
  reproTests,
  sourcePath,
  sourceLine,
  sourceEndLine,
  investigationId,
  onOpenSource,
  navigate,
}: {
  open: boolean
  tab: InspectorTab
  onTab: (tab: InspectorTab) => void
  onClose: () => void
  repository?: RepositoryInfo
  repositoryStatus?: RepositoryStatus
  analysis?: InvestigationAnalysis
  reproTests?: ReproductionTestView[]
  sourcePath?: string
  sourceLine?: number
  sourceEndLine?: number
  investigationId?: number
  onOpenSource: (path: string, lineRange?: string) => void
  navigate: (page: Page) => void
}) {
  if (!open) return null
  const diagnosisText = (diagnosis?: Record<string, unknown>) => {
    const rootCause = diagnosis?.rootCause
    return typeof rootCause === 'string' ? rootCause : 'Diagnosis not recorded'
  }
  return <aside className="inspector" aria-label="Investigation inspector">
    <div className="inspector-head">
      <div className="inspector-tabs" role="tablist">
        {tabs.map((item) => (
          <button key={item.id} role="tab" aria-selected={tab === item.id} className={tab === item.id ? 'is-selected' : ''} onClick={() => onTab(item.id)}>{item.label}</button>
        ))}
      </div>
      <button className="icon-button" type="button" onClick={onClose} aria-label="Close inspector">×</button>
    </div>
    <div className="inspector-body">
      {tab === 'repository' && <section className="inspector-section">
        {!repository ? <p className="muted">Connect a repository to inspect workspace metadata.</p> : <>
          <p className="eyebrow">{repository.status}</p>
          <h2>{repository.name}</h2>
          <p className="mono">{repository.url}</p>
          <p className="mono">Branch {repository.branch}</p>
          {repositoryStatus?.detectedTechnologies?.length ? <p className="muted">{repositoryStatus.detectedTechnologies.join(' · ')}</p> : null}
          {repositoryStatus?.errorMessage && <p className="notice failure" role="alert">{repositoryStatus.errorMessage}</p>}
          <p className="muted">Private repositories only appear here after you register a URL this account is allowed to clone. JARK never lists GitHub repositories it has not been given.</p>
        </>}
      </section>}
      {tab === 'evidence' && <section className="inspector-section">
        {analysis && (analysis.hypotheses.length > 0 || analysis.modelExecutions.length > 0) ? <>
          <h2>Hypotheses</h2>
          {analysis.modelExecutions.length > 0 && (
            <p className="muted">Models: {analysis.modelExecutions.map((model) => `${model.modelId} (${model.success ? 'ok' : 'failed'})`).join(', ')}</p>
          )}
          {analysis.hypotheses.map((hypothesis) => (
            <article className={`hypothesis-card status-${hypothesis.status.toLowerCase()}`} key={hypothesis.id}>
              <div className="hypothesis-head">
                <strong>{diagnosisText(hypothesis.diagnosis)}</strong>
                <span className={`status-chip status-${hypothesis.status.toLowerCase()}`}>{hypothesis.status}</span>
              </div>
              <p className="muted">proposed by {hypothesis.originModelName}{typeof hypothesis.confidence === 'number' ? ` · ${hypothesis.confidence.toFixed(2)}` : ''}</p>
              {(hypothesis.evidence ?? []).map((item) => (
                <p key={item.id}>
                  <span className="muted">[{item.evidenceType}]</span>{' '}
                  {item.filePath
                    ? <button className="evidence-path mono" type="button" onClick={() => item.filePath && onOpenSource(item.filePath, item.lineRange)}>{item.filePath}{item.lineRange ? `:${item.lineRange}` : ''}</button>
                    : <span className="muted">Unverified — awaiting repository location</span>}
                  {item.content ? <span className="muted"> {item.content.slice(0, 220)}</span> : null}
                </p>
              ))}
              {analysis.challenges.filter((challenge) => challenge.hypothesisId === hypothesis.id).map((challenge) => (
                <p className="challenge-line" key={challenge.id}><strong>{challenge.reviewerModelName}</strong> → {challenge.verdict}</p>
              ))}
            </article>
          ))}
        </> : <p className="muted">Hypotheses appear here from live investigation analysis. Nothing is fabricated.</p>}
        {reproTests && reproTests.length > 0 && <>
          <h2>Reproduction tests</h2>
          {reproTests.map((test) => (
            <article className="hypothesis-card" key={test.id}>
              <div className="hypothesis-head">
                <strong>{test.testClassName ?? 'reproduction test'}</strong>
                <span className={`status-chip`}>{test.outcome ?? 'PENDING'}</span>
              </div>
              <p className="muted">{test.testFilePath}{test.expectedBehavior ? ` · ${test.expectedBehavior}` : ''}</p>
            </article>
          ))}
        </>}
        <h2>Validated findings</h2>
        <Findings repositoryId={repository?.id} navigate={navigate} onOpenSource={(path) => onOpenSource(path)} embedded />
      </section>}
      {tab === 'source' && <SourceViewer repositoryId={repository?.id} initialPath={sourcePath} highlightStart={sourceLine} highlightEnd={sourceEndLine} embedded />}
      {tab === 'remediation' && <div className="inspector-stack">
        <Plans repositoryId={repository?.id} embedded />
        <Execution repositoryId={repository?.id} embedded />
      </div>}
      {tab === 'report' && <Reports repositoryId={repository?.id} investigationId={investigationId} embedded />}
    </div>
  </aside>
}
