import type { Finding, FindingSeverity } from './types'

export function filterFindings(findings: Finding[], severity: FindingSeverity | 'ALL', module: string | null) {
  return findings.filter((finding) =>
    (severity === 'ALL' || finding.severity === severity) && (!module || finding.module === module),
  )
}

/**
 * Workflow-rail stage for an investigation status. Stages are
 * 0 Investigation, 1 Cross-model falsification, 2 Evidence verification,
 * 3 Approved remediation. A COMPLETED investigation has finished stages 0–2,
 * so remediation (3) is the active next stage — it must never sit at 2.
 * Terminal failures activate no stage (-1): nothing completed cleanly.
 */
export function workflowStageIndex(status: string, hasHypotheses: boolean): number {
  if (status === 'COMPLETED') return 3
  if (status === 'FAILED_INSUFFICIENT_EVIDENCE' || status === 'REJECTED_OUT_OF_SCOPE') return -1
  if (status === 'Investigating' || status === 'IN_PROGRESS') return hasHypotheses ? 1 : 0
  return -1
}
