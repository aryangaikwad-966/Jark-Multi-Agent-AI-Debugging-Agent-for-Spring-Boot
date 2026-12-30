import { useEffect, useState } from 'react'
import { AgentMark } from './AgentMark'
import { agentTeam } from './agentProfiles'
import { session } from '../lib/session'

const HOLD_MS = 2400

export function Onboarding({ onComplete }: { onComplete: () => void }) {
  const [index, setIndex] = useState(0)
  const [visible, setVisible] = useState(false)
  const reduced = typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
  const agent = agentTeam[Math.min(index, agentTeam.length - 1)]
  const done = index >= agentTeam.length

  useEffect(() => {
    const show = window.setTimeout(() => setVisible(true), reduced ? 0 : 40)
    if (done) {
      session.markWelcomeSeen()
      const finish = window.setTimeout(onComplete, reduced ? 0 : 700)
      return () => { window.clearTimeout(show); window.clearTimeout(finish) }
    }
    const hold = window.setTimeout(() => setIndex((current) => current + 1), reduced ? 400 : HOLD_MS)
    return () => { window.clearTimeout(show); window.clearTimeout(hold) }
  }, [index, done, onComplete, reduced])

  const skip = () => {
    session.markWelcomeSeen()
    onComplete()
  }

  return <div className="onboarding" role="dialog" aria-modal="true" aria-labelledby="onboarding-title">
    <div className="onboarding-bar">
      <p className="eyebrow">The five specialised agents</p>
      <div className="onboarding-actions">
        <button className="text-button" type="button" onClick={() => setIndex(0)}>Replay</button>
        <button className="text-button" type="button" onClick={skip}>Skip</button>
      </div>
    </div>
    <div className={`onboarding-stage ${visible ? 'is-visible' : ''}`} key={done ? 'done' : agent.id}>
      {!done ? <>
        <AgentMark agent={agent} active size="lg" />
        <p className="onboarding-index">{String(index + 1).padStart(2, '0')} / 05</p>
        <h2 id="onboarding-title">{agent.name}</h2>
        <p className="onboarding-intro">{agent.introduction}</p>
        <p className="onboarding-duty">{agent.responsibility}</p>
      </> : <>
        <p className="eyebrow">JARK</p>
        <h2 id="onboarding-title">Investigate accurately. Verify with evidence. Remediate safely.</h2>
        <p>Ask about a failure, a stack trace, or a Spring Boot behaviour in the connected repository.</p>
      </>}
    </div>
    <ol className="onboarding-dots" aria-label="Agent sequence">
      {agentTeam.map((item, step) => (
        <li key={item.id}>
          <button
            type="button"
            className={step === index && !done ? 'is-current' : step < index || done ? 'is-done' : ''}
            aria-label={item.name}
            onClick={() => setIndex(step)}
          />
        </li>
      ))}
    </ol>
  </div>
}
