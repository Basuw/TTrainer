import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, useLocation } from 'react-router'
import { api, type CoachAction, type CoachMessage, type CoachStatus } from '../api'
import { useApp } from '../context'
import { shortDate } from '../format'
import { Icon, useAction } from '../ui'

const SUGGESTIONS = [
  'Je suis fatigué cette semaine, tu peux alléger ?',
  'Ajoute une séance de renforcement de 30 min jeudi.',
  'Je ne peux pas courir samedi, déplace la sortie longue.',
  'Comment se passe ma préparation ?',
]

const VERBS: Record<CoachAction['type'], string> = { MOVE: 'Déplacée', ADD: 'Ajoutée', UPDATE: 'Modifiée', REMOVE: 'Retirée' }

/** Le chat avec le coach IA : il répond et peut modifier les séances à venir. */
export function Coach() {
  const { reload } = useApp()
  const location = useLocation()
  const [status, setStatus] = useState<Omit<CoachStatus, 'messages'> | null>(null)
  const [messages, setMessages] = useState<CoachMessage[]>([])
  const [text, setText] = useState((location.state as { draft?: string } | null)?.draft ?? '')
  const [confirming, setConfirming] = useState(false)
  const { busy, error, run } = useAction()
  const end = useRef<HTMLDivElement>(null)

  useEffect(() => {
    api<CoachStatus>('GET', '/coach').then(({ messages: list, ...s }) => {
      setStatus(s)
      setMessages(list)
    }, () => setStatus({ enabled: false, subscribed: false, remainingToday: 0 }))
  }, [])
  useEffect(() => {
    void end.current?.scrollIntoView({ block: 'end' }) // accolades : scrollIntoView peut renvoyer une promesse, que React prendrait pour un nettoyage
  }, [messages, busy])

  const send = (message: string) => void run(async () => {
    const exchange = await api<CoachMessage[]>('POST', '/coach/messages', { text: message })
    setMessages((m) => [...m, ...exchange])
    setStatus((s) => s && s.remainingToday !== null ? { ...s, remainingToday: Math.max(0, s.remainingToday - 1) } : s)
    setText('')
    if (exchange.some((m) => m.actions.length > 0)) await reload()
  })

  if (status === null) return <p className="loading">Chargement…</p>
  return (
    <div className="coach">
      <header className="page-head">
        <p className="eyebrow">Assistant IA</p>
        <h1>Coach</h1>
      </header>
      {!status.subscribed ? (
        <section className="empty">
          <h2>Le coach fait partie de l'abonnement</h2>
          <p>Avec l'abonnement, le coach IA lit ton plan, tes séances et tes ressentis, répond à tes questions et ajuste tes séances. Le plan, le calendrier et le suivi restent ouverts à tous.</p>
        </section>
      ) : !status.enabled ? (
        <section className="empty">
          <h2>Le coach n'est pas activé</h2>
          <p>L'administrateur du serveur doit ajouter une clé d'API Claude (ANTHROPIC_API_KEY). Le reste de l'app fonctionne sans.</p>
        </section>
      ) : (
        <>
          <ol className="chat" aria-live="polite">
            {messages.length === 0 && (
              <li className="bubble assistant">
                Salut ! Je connais ton plan, tes courses et tes ressentis. Dis-moi comment tu te sens ou ce que tu veux changer :
                je peux déplacer, alléger, ajouter ou remplacer des séances.
              </li>
            )}
            {messages.map((m) => (
              <li key={m.id} className={`bubble ${m.role}`}>
                <p>{m.content}</p>
                {m.actions.length > 0 && (
                  <ul className="coach-actions">
                    {m.actions.map((a, i) => (
                      <li key={i}>
                        <Icon name="check" />
                        {a.type === 'REMOVE' ? <span>{VERBS[a.type]} : {a.title} ({shortDate(a.date)})</span>
                          : <Link to={`/seance/${a.workoutId}`}>{VERBS[a.type]} : {a.title} ({shortDate(a.date)})</Link>}
                      </li>
                    ))}
                  </ul>
                )}
              </li>
            ))}
            {busy && <li className="bubble assistant typing">Le coach réfléchit…</li>}
          </ol>
          <div ref={end} />
          {error && <p className="error" role="alert">{error}</p>}
          {messages.length === 0 && (
            <div className="chips">
              {SUGGESTIONS.map((s) => <button key={s} disabled={busy} onClick={() => send(s)}>{s}</button>)}
            </div>
          )}
          <form className="composer" onSubmit={(e: FormEvent) => { e.preventDefault(); if (text.trim()) send(text.trim()) }}>
            <label className="sr-only" htmlFor="coach-text">Ton message</label>
            <textarea id="coach-text" rows={2} maxLength={2000} value={text} disabled={busy} placeholder="Écris au coach…"
              onChange={(e) => setText(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey && text.trim()) {
                  e.preventDefault()
                  send(text.trim())
                }
              }} />
            <button className="primary" disabled={busy || !text.trim() || status.remainingToday === 0}>Envoyer</button>
          </form>
          {status.remainingToday !== null && (
            <p className="help" aria-live="polite">
              {status.remainingToday === 0 ? 'Tu as utilisé tous tes messages du jour. Reviens demain.'
                : `${status.remainingToday} message${status.remainingToday > 1 ? 's' : ''} possible${status.remainingToday > 1 ? 's' : ''} aujourd'hui.`}
            </p>
          )}
          <p className="help">
            Le coach peut se tromper : vérifie les séances qu'il modifie. Pour une douleur qui dure, consulte un professionnel de santé.
          </p>
          {messages.length > 0 && (
            <div className="actions">
              {confirming ? (
                <>
                  <span>Effacer la conversation ? Les séances modifiées restent.</span>
                  <button className="danger" onClick={() => void run(async () => {
                    await api('DELETE', '/coach')
                    setMessages([])
                    setConfirming(false)
                  })}>Effacer</button>
                  <button onClick={() => setConfirming(false)}>Garder</button>
                </>
              ) : <button className="ghost" onClick={() => setConfirming(true)}>Effacer la conversation</button>}
            </div>
          )}
        </>
      )}
    </div>
  )
}
