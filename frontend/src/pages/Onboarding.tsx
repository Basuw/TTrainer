import { useEffect, useState } from 'react'
import { api, type Analysis } from '../api'
import { check, FixedSection, fromProfile, ReferencesSection, type Section, SessionsSection, SportsSection, TimeSection, toProfile } from '../profile'
import { RaceForm } from './Races'
import { useAction } from '../ui'
import { AnalysisStats, fromAnalysis, WatchImport } from '../watch'

const STEPS: { title: string; lead: string; section?: Section }[] = [
  { title: 'Tes sports', lead: "Choisis ce que tu pratiques. Tu pourras tout changer plus tard dans les réglages.", section: 'sports' },
  { title: 'Ta montre', lead: 'Importe tes activités pour mesurer ta forme actuelle. Cette étape est facultative.' },
  { title: 'Ton temps', lead: "Le plan part de ton volume actuel et ne dépasse jamais ton maximum.", section: 'time' },
  { title: 'Tes séances', lead: 'Le nombre de séances par semaine, discipline par discipline.', section: 'sessions' },
  { title: 'Tes activités fixes', lead: 'Ce qui revient chaque semaine le même jour.', section: 'fixed' },
  { title: 'Tes repères', lead: 'Pour des allures et des puissances à ta mesure.', section: 'references' },
  { title: 'Ta course', lead: 'Ajoute ta prochaine course : le plan se construit jusqu’à ce jour.' },
]

export function Onboarding({ onDone, onLogout }: { onDone: () => void; onLogout: () => void }) {
  const [step, setStep] = useState(0)
  const [draft, setDraft] = useState(fromProfile)
  const [analysis, setAnalysis] = useState<Analysis | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const { busy, error, run } = useAction()
  const set = (patch: Partial<typeof draft>) => setDraft((d) => ({ ...d, ...patch }))
  const today = new Date().toLocaleDateString('sv')
  const current = STEPS[step]

  useEffect(() => {
    window.scrollTo(0, 0)
  }, [step])

  const next = () => {
    const problem = current.section ? check(draft, current.section) : null
    setMessage(problem)
    if (problem) return
    if (step === 5) {
      void run(async () => {
        await api('PUT', '/profile', toProfile(draft))
        setStep(6)
      })
    } else {
      setStep(step + 1)
    }
  }

  return (
    <main className="onboarding">
      <header className="stepper">
        <span className="brand">T<span>Trainer</span></span>
        <p className="eyebrow">Étape {step + 1} sur {STEPS.length}</p>
        <ol aria-label="Étapes">
          {STEPS.map((s, i) => (
            <li key={s.title} className={i < step ? 'done' : i === step ? 'current' : ''} aria-current={i === step ? 'step' : undefined}>
              <span>{s.title}</span>
            </li>
          ))}
        </ol>
      </header>

      <section className="step" aria-labelledby="step-title">
        <h1 id="step-title">{current.title}</h1>
        <p className="lead">{current.lead}</p>

        {step === 0 && <SportsSection draft={draft} set={set} />}
        {step === 1 && (
          <>
            <WatchImport onAnalysis={setAnalysis} />
            {analysis && analysis.activityCount > 0 && (
              <div className="panel">
                <AnalysisStats analysis={analysis} />
                <button type="button" className="primary" onClick={() => { set(fromAnalysis(analysis, draft)); setStep(2) }}>
                  Utiliser ces valeurs
                </button>
              </div>
            )}
          </>
        )}
        {step === 2 && <TimeSection draft={draft} set={set} />}
        {step === 3 && <SessionsSection draft={draft} set={set} />}
        {step === 4 && <FixedSection draft={draft} set={set} />}
        {step === 5 && <ReferencesSection draft={draft} set={set} />}
        {step === 6 && <RaceForm today={today} onSaved={async () => onDone()} onCancel={onDone} cancelLabel="Plus tard" />}

        {(message || error) && <p className="error" role="alert">{message ?? error}</p>}
        {step < 6 && (
          <div className="actions step-actions">
            {step > 0 && <button type="button" onClick={() => { setMessage(null); setStep(step - 1) }}>Retour</button>}
            <button type="button" className="primary" disabled={busy} onClick={next}>
              {step === 1 && !analysis?.activityCount ? 'Passer cette étape' : step === 5 ? 'Enregistrer mon profil' : 'Continuer'}
            </button>
          </div>
        )}
      </section>
      <button className="link logout" onClick={() => void api('POST', '/auth/logout').finally(onLogout)}>Se déconnecter</button>
    </main>
  )
}
