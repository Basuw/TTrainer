import { useState } from 'react'
import { api, type Me } from '../api'
import { Field, Form } from '../ui'

export function Auth({ onDone }: { onDone: (me: Me) => void }) {
  const [creating, setCreating] = useState(false)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [consent, setConsent] = useState(false)

  return (
    <main className="auth">
      <header>
        <svg viewBox="0 0 600 160" preserveAspectRatio="none" aria-hidden="true">
          <path d="M0 160 0 128 60 116 120 100 170 118 230 84 290 62 340 88 400 48 455 22 505 74 550 104 600 120 600 160Z" />
        </svg>
        <h1>TTrainer</h1>
        <p>Choisis ta course. Ton plan se construit jusqu'au jour J, en course à pied comme en triathlon.</p>
      </header>
      <section>
        <h2>{creating ? 'Créer un compte' : 'Se connecter'}</h2>
        <Form
          key={String(creating)}
          submit={creating ? 'Créer mon compte' : 'Se connecter'}
          onSubmit={async () => onDone(await api<Me>('POST', creating ? '/auth/register' : '/auth/login', { email, password, ...(creating ? { consent } : {}) }))}
        >
          <Field label="Adresse e-mail">
            {(id) => <input id={id} type="email" required autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} />}
          </Field>
          <Field label="Mot de passe" help={creating ? '10 caractères minimum.' : undefined}>
            {(id, help) => (
              <input id={id} type="password" required minLength={creating ? 10 : undefined} aria-describedby={help}
                autoComplete={creating ? 'new-password' : 'current-password'} value={password} onChange={(e) => setPassword(e.target.value)} />
            )}
          </Field>
          {creating && (
            <label className="check">
              <input type="checkbox" required checked={consent} onChange={(e) => setConsent(e.target.checked)} />
              <span>
                J'accepte que TTrainer enregistre mes données d'entraînement et de forme (volume, allures, fréquence cardiaque) pour
                construire mon plan. Je peux les exporter ou les supprimer à tout moment.
              </span>
            </label>
          )}
        </Form>
        <button className="link" onClick={() => setCreating(!creating)}>
          {creating ? "J'ai déjà un compte" : 'Créer un compte'}
        </button>
      </section>
    </main>
  )
}
