import type { Page } from '../../lib/types'
import { agentTeam } from '../../design/agentProfiles'
import { AgentMark } from '../../design/AgentMark'

const stages = [
  { n: '01', title: 'Investigate', copy: 'Specialised agents inspect the connected Spring Boot repository and gather the context a diagnosis actually needs.' },
  { n: '02', title: 'Diagnose', copy: 'Independent models propose competing root-cause hypotheses. Disagreement is kept, not collapsed.' },
  { n: '03', title: 'Verify', copy: 'A critic challenges every claim. An evidence agent confirms, rejects, or marks it inconclusive against source.' },
  { n: '04', title: 'Remediate', copy: 'Fixes are planned, approved by you, executed in a Docker sandbox, and verified with real tests.' },
]

export function Landing({ navigate }: { navigate: (page: Page) => void }) {
  return <div className="landing">
    <section className="landing-hero">
      <p className="eyebrow">Multi-agent debugging for Spring Boot</p>
      <h1>Investigate accurately.<br />Verify with evidence.<br />Remediate safely.</h1>
      <p className="landing-lede">JARK investigates real Spring Boot repositories using specialised AI agents, challenges competing diagnoses, validates findings against source-code evidence, and executes developer-approved fixes in an isolated Docker sandbox.</p>
      <div className="landing-cta">
        <button className="button primary" type="button" onClick={() => navigate('connect')}>Connect GitHub</button>
        <button className="button secondary" type="button" onClick={() => navigate('login')}>Sign in</button>
        <button className="button secondary" type="button" onClick={() => navigate('signup')}>Sign up</button>
      </div>
      <p className="muted landing-note">Private repositories are never listed unless you register a URL this account is allowed to clone.</p>
    </section>

    <section className="landing-stages" aria-label="Four-stage workflow">
      <p className="eyebrow">Workflow</p>
      <h2>One conversation. Four engineering stages.</h2>
      <ol className="stage-grid">
        {stages.map((stage) => (
          <li key={stage.n}>
            <span className="mono">{stage.n}</span>
            <h3>{stage.title}</h3>
            <p>{stage.copy}</p>
          </li>
        ))}
      </ol>
    </section>

    <section className="landing-agents" aria-label="Specialised agents">
      <p className="eyebrow">Agents</p>
      <h2>Five specialised roles. No decorative AI.</h2>
      <ul className="agent-grid">
        {agentTeam.map((agent) => (
          <li key={agent.id}>
            <AgentMark agent={agent} size="md" />
            <h3>{agent.name}</h3>
            <p>{agent.description}</p>
            <p className="muted">{agent.responsibility}</p>
          </li>
        ))}
      </ul>
    </section>

    <section className="landing-prompts" aria-label="Typical investigations">
      <p className="eyebrow">Start from a real failure</p>
      <div className="prompt-grid">
        {[
          ['Trace a runtime failure', 'Find the failing path and explain the root cause with evidence.'],
          ['Review a Spring change', 'Inspect configuration, annotations, dependencies, and regressions.'],
          ['Prepare a safe fix', 'Create an approved plan and verify changes in an isolated workspace.'],
        ].map(([title, detail]) => (
          <button key={title} className="prompt-card" type="button" onClick={() => navigate('connect')}>
            <strong>{title}</strong>
            <span>{detail}</span>
          </button>
        ))}
      </div>
    </section>

    <footer className="landing-foot">
      <p>Investigate accurately. Verify with evidence. Remediate safely.</p>
      <button className="button primary" type="button" onClick={() => navigate('connect')}>Connect GitHub</button>
    </footer>
  </div>
}
