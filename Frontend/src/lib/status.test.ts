import { describe, expect, it } from 'vitest'
import { filterFindings, workflowStageIndex } from './status'
import type { Finding } from './types'

const findings: Finding[] = [
  { id: 'f1', severity: 'HIGH', title: 'Missing authorization', location: 'PaymentController.java:42', module: 'payments', evidence: [], status: 'Evidence-backed' },
  { id: 'f2', severity: 'MEDIUM', title: 'Transaction boundary unclear', location: 'RefundService.java:88', module: 'refunds', evidence: [], status: 'Investigated' },
]

describe('filterFindings', () => {
  it('combines severity and module filters', () => {
    expect(filterFindings(findings, 'HIGH', 'payments')).toHaveLength(1)
    expect(filterFindings(findings, 'HIGH', 'refunds')).toEqual([])
  })

  it('returns all findings when no filters are applied', () => {
    expect(filterFindings(findings, 'ALL', null)).toHaveLength(findings.length)
  })
})

describe('workflowStageIndex', () => {
  it('marks approved remediation active once the investigation completes', () => {
    // Regression: COMPLETED used to map to stage 2, so the final stage
    // ("Approved remediation") was never done/active.
    expect(workflowStageIndex('COMPLETED', false)).toBe(3)
    expect(workflowStageIndex('COMPLETED', true)).toBe(3)
  })

  it('moves from investigation to falsification once hypotheses exist', () => {
    expect(workflowStageIndex('IN_PROGRESS', false)).toBe(0)
    expect(workflowStageIndex('IN_PROGRESS', true)).toBe(1)
    expect(workflowStageIndex('Investigating', false)).toBe(0)
    expect(workflowStageIndex('Investigating', true)).toBe(1)
  })

  it('activates no stage for terminal failures', () => {
    expect(workflowStageIndex('FAILED_INSUFFICIENT_EVIDENCE', false)).toBe(-1)
    expect(workflowStageIndex('REJECTED_OUT_OF_SCOPE', false)).toBe(-1)
  })

  it('does not activate a workflow stage before a backend status arrives', () => {
    expect(workflowStageIndex('IDLE', false)).toBe(-1)
  })
})
