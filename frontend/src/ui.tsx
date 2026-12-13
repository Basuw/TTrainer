import { useId, useState, type FormEvent, type ReactNode } from 'react'
import { Link } from 'react-router'
import type { Sport, Workout, Zone } from './api'
import { minutes, parseClock, SPORTS } from './format'

const PATHS = {
  today: 'M5 4h14v16H5zM5 9h14M9 2v4M15 2v4',
  plan: 'M2 19 8 10l4 4 5-9 5 14z',
  flag: 'M6 22V3M6 4h12l-3 4 3 4H6',
  settings: 'M4 7h9M17 7h3M4 17h3M11 17h9M15 5v4M9 15v4',
  RUN: 'M13 4.5a1.5 1.5 0 1 0 3 0 1.5 1.5 0 1 0-3 0M6 10l4-3 4 1-2 6 4 3v5M12 14l-3 3H4M14 8l2 3h3',
  BIKE: 'M2 16a4 4 0 1 0 8 0 4 4 0 1 0-8 0M14 16a4 4 0 1 0 8 0 4 4 0 1 0-8 0M6 16l4-8h6l2 8M10 8l4 8M14 4h3l-1 4',
  SWIM: 'M2 18c2 0 2-1.500 4-1.500S8 18 10 18s2-1.500 4-1.500S16 18 18 18s2-1.500 4-1.500M5 13l5-3-2-3 5-2 4 7M17 8a1.500 1.500 0 1 0 3 0 1.500 1.500 0 1 0-3 0',
  TRIATHLON: 'M6 22V3M6 4h12l-3 4 3 4H6',
}
export type IconName = keyof typeof PATHS

export function Icon({ name }: { name: IconName }) {
  return (
    <svg className="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d={PATHS[name]} />
    </svg>
  )
}

export const sportClass = (sport: Sport) => `sport-${sport.toLowerCase()}`

const LEVEL: Record<Zone, number> = { Z1: 20, Z2: 38, Z3: 58, Z4: 78, Z5: 100, RACE: 72 }

/** Le profil d'intensité d'une séance : largeur = durée, hauteur = effort. */
export function Intensity({ workout }: { workout: Workout }) {
  const steps = workout.blocks.flatMap((block) => Array.from({ length: block.repeat }, () => block.steps).flat())
  if (steps.length < 2) return null
  return (
    <div className="intensity" aria-hidden="true">
      {steps.map((step, i) => <i key={i} style={{ flexGrow: step.durationSec, height: `${LEVEL[step.zone]}%` }} />)}
    </div>
  )
}

export function WorkoutRow({ workout, detailed = false }: { workout: Workout; detailed?: boolean }) {
  const race = workout.type === 'RACE'
  return (
    <Link to={`/seance/${workout.id}`} className={`workout ${sportClass(workout.sport)} ${workout.status.toLowerCase()} ${race ? 'race' : ''}`}>
      <span className="workout-head">
        <Icon name={workout.sport} />
        <span className="workout-text">
          <strong>{workout.title}</strong>
          <span className="meta">
            {race ? 'Jour de course' : SPORTS[workout.sport]}, {race ? 'environ ' : ''}{minutes(workout.durationMin)}
            {workout.status === 'DONE' && <span className="state"> · Faite</span>}
            {workout.status === 'SKIPPED' && <span className="state"> · Pas faite</span>}
          </span>
        </span>
      </span>
      {detailed && <Intensity workout={workout} />}
    </Link>
  )
}

export function Field({ label, help, children }: { label: string; help?: ReactNode; children: (id: string, helpId?: string) => ReactNode }) {
  const id = useId()
  const helpId = help ? `${id}-help` : undefined
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {children(id, helpId)}
      {help && <p className="help" id={helpId}>{help}</p>}
    </div>
  )
}

/** Formulaire avec état d'envoi et message d'erreur. */
export function Form({ submit, label, onSubmit, children, extra }: {
  submit: string
  label?: string
  onSubmit: () => Promise<void>
  children: ReactNode
  extra?: ReactNode
}) {
  const { busy, error, run } = useAction()
  return (
    <form
      aria-label={label}
      onSubmit={(event: FormEvent) => {
        event.preventDefault()
        void run(onSubmit)
      }}
    >
      {children}
      {error && <p className="error" role="alert">{error}</p>}
      <div className="actions">
        <button className="primary" disabled={busy}>{submit}</button>
        {extra}
      </div>
    </form>
  )
}

export function useAction() {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  async function run(action: () => Promise<unknown>) {
    setBusy(true)
    setError(null)
    try {
      await action()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }
  return { busy, error, run }
}

/** Convertit un champ de temps facultatif, ou lève une erreur lisible. */
export function readClock(text: string, name: string, example: string): number | null {
  if (!text.trim()) return null
  const value = parseClock(text)
  if (value === null) throw new Error(`${name} : écris le temps comme ${example}.`)
  return value
}
