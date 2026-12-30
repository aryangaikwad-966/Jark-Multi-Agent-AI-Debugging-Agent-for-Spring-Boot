import type { AvatarState } from '../lib/types'
import type { AvatarTint } from './JarkAvatar'

export interface AgentProfile {
  id: 'investigator' | 'diagnosis' | 'critic' | 'evidence' | 'remediation'
  name: string
  mark: string
  role: string
  description: string
  introduction: string
  responsibility: string
  state: AvatarState
  tint: AvatarTint
  color: string
}

export const agentTeam: AgentProfile[] = [
  {
    id: 'investigator',
    name: 'Investigation Agent',
    mark: 'INV',
    role: 'Repository context',
    description: 'Inspects the repository and gathers the context an investigation needs.',
    introduction: 'I inspect the connected repository, retrieve relevant files, and frame the failure before anyone diagnoses it.',
    responsibility: 'Gather context. Do not invent a root cause.',
    state: 'searching',
    tint: { body: '#12161c', eyes: '#7aa2c4' },
    color: '#7aa2c4',
  },
  {
    id: 'diagnosis',
    name: 'Diagnosis Agents',
    mark: 'DX',
    role: 'Independent hypotheses',
    description: 'Configured models independently generate competing root-cause hypotheses.',
    introduction: 'We generate independent root-cause hypotheses from the same evidence. Disagreement is expected.',
    responsibility: 'Propose competing diagnoses with provenance.',
    state: 'thinking',
    tint: { body: '#17141c', eyes: '#a18ad4' },
    color: '#a18ad4',
  },
  {
    id: 'critic',
    name: 'Critic / Reviewer',
    mark: 'CR',
    role: 'Challenge and demand',
    description: 'Challenges diagnoses, rejects weak claims, and requests missing evidence.',
    introduction: 'I challenge every diagnosis. If a claim cannot be evidenced, it does not survive.',
    responsibility: 'Falsify weak hypotheses. Request evidence.',
    state: 'curious',
    tint: { body: '#1c1712', eyes: '#c4a06a' },
    color: '#c4a06a',
  },
  {
    id: 'evidence',
    name: 'Evidence Agent',
    mark: 'EV',
    role: 'Source-backed validation',
    description: 'Validates remaining claims against actual files, symbols, and line ranges.',
    introduction: 'I check every surviving claim against real paths and line numbers in this repository.',
    responsibility: 'Confirm, reject, or mark inconclusive from source.',
    state: 'working',
    tint: { body: '#121a16', eyes: '#6fad86' },
    color: '#6fad86',
  },
  {
    id: 'remediation',
    name: 'Remediation Agent',
    mark: 'RM',
    role: 'Approved, sandboxed fixes',
    description: 'Prepares bounded fixes only after approval and verifies them in isolation.',
    introduction: 'I prepare a bounded fix, wait for your approval, then execute it in a Docker sandbox.',
    responsibility: 'Never modify code before explicit developer approval.',
    state: 'excited',
    tint: { body: '#1a1418', eyes: '#c4899e' },
    color: '#c4899e',
  },
]

export function agentFromTrace(stepType: string, description: string): AgentProfile['id'] | undefined {
  const hint = `${stepType} ${description}`.toLowerCase()
  if (hint.includes('critic') || hint.includes('review') || hint.includes('challenge')) return 'critic'
  if (hint.includes('evidence') || hint.includes('verify') || hint.includes('finding') || hint.includes('synthes')) return 'evidence'
  if (hint.includes('remediat') || hint.includes('plan') || hint.includes('patch') || hint.includes('sandbox')) return 'remediation'
  if (hint.includes('diagnos') || hint.includes('hypothes') || hint.includes('model')) return 'diagnosis'
  if (hint.includes('investig') || hint.includes('retriev') || hint.includes('context') || hint.includes('tool')) return 'investigator'
  return 'investigator'
}
