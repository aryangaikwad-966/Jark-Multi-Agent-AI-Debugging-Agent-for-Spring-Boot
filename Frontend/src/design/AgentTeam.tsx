import { AgentMark } from './AgentMark'
import { agentTeam } from './agentProfiles'

export function AgentTeam({ activeAgent, statusLine }: { activeAgent?: string; statusLine?: string }) {
  return <div className="agent-strip" role="list" aria-label="Specialised agents">
    {agentTeam.map((agent) => {
      const active = activeAgent === agent.id
      return <div className={`agent-chip ${active ? 'is-active' : ''}`} style={{ '--agent-color': agent.color } as React.CSSProperties} role="listitem" key={agent.id} title={agent.description} aria-current={active ? 'step' : undefined}>
        <AgentMark agent={agent} active={active} size="sm" />
        <span className="agent-chip-copy">
          <strong>{agent.name.replace(' Agent', '').replace(' Agents', '')}</strong>
          <span>{active ? statusLine || 'Working from live trace' : 'Idle'}</span>
        </span>
      </div>
    })}
  </div>
}
