import type { AgentProfile } from './agentProfiles'
import { JarkAvatar } from './JarkAvatar'

export function AgentMark({ agent, active, size = 'md' }: { agent: AgentProfile; active?: boolean; size?: 'sm' | 'md' | 'lg' }) {
  return <span
    className={`agent-mark size-${size} ${active ? 'is-active' : ''}`}
    style={{ '--agent-color': agent.color } as React.CSSProperties}
  ><JarkAvatar state={active ? agent.state : 'idle'} label={`${agent.name}${active ? ', active' : ''}`} tint={agent.tint} scale={size === 'lg' ? 0.55 : size === 'md' ? 0.32 : 0.22} /></span>
}
