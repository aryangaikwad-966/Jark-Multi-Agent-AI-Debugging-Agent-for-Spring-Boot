import type { AgentProfile } from './agentProfiles'

export function AgentMark({ agent, active, size = 'md' }: { agent: AgentProfile; active?: boolean; size?: 'sm' | 'md' | 'lg' }) {
  return <span
    className={`agent-mark size-${size} ${active ? 'is-active' : ''}`}
    style={{ '--agent-color': agent.color } as React.CSSProperties}
    aria-hidden="true"
  >{agent.mark}</span>
}
