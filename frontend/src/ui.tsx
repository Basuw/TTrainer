import { useId, useState, type FormEvent, type ReactNode } from 'react'
import { Link } from 'react-router'
import type { Sport, Workout } from './api'
import { minutes, parseClock, SPORTS } from './format'

const PATHS = {
  today: 'M5 4h14v16H5zM5 9h14M9 2v4M15 2v4',
  plan: 'M2 19 8 10l4 4 5-9 5 14z',
  flag: 'M6 22V3M6 4h12l-3 4 3 4H6',
  settings: 'M4 7h9M17 7h3M4 17h3M11 17h9M15 5v4M9 15v4',
  pulse: 'M2 12h4l3-7 4 14 3-7h6',
  heart: 'M12 20s-7-4.5-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.5-7 10-7 10z',
  upload: 'M12 16V4M7 9l5-5 5 5M4 15v5h16v-5',
  watch: 'M8 2h8l1 4H7zM8 22h8l1-4H7zM6 6h12v12H6zM12 9v3l2 1',
  check: 'M4 12l5 5L20 6',
  plus: 'M12 5v14M5 12h14',
  close: 'M6 6l12 12M18 6 6 18',
  trophy: 'M7 4h10v5a5 5 0 0 1-10 0zM7 6H4v2a3 3 0 0 0 3 3M17 6h3v2a3 3 0 0 1-3 3M12 14v4M8 21h8M9 18h6',
  coach: 'M4 5h16v11H9l-5 4zM8 9h8M8 12h5',
  user: 'M8 7a4 4 0 1 0 8 0 4 4 0 1 0-8 0M4 21c0-4 4-6 8-6s8 2 8 6',
  drag: 'M9 5h.01M15 5h.01M9 12h.01M15 12h.01M9 19h.01M15 19h.01',
  RUN: 'M13 4.5a1.5 1.5 0 1 0 3 0 1.5 1.5 0 1 0-3 0M6 10l4-3 4 1-2 6 4 3v5M12 14l-3 3H4M14 8l2 3h3',
  BIKE: 'M2 16a4 4 0 1 0 8 0 4 4 0 1 0-8 0M14 16a4 4 0 1 0 8 0 4 4 0 1 0-8 0M6 16l4-8h6l2 8M10 8l4 8M14 4h3l-1 4',
  SWIM: 'M2 18c2 0 2-1.5 4-1.5S8 18 10 18s2-1.5 4-1.5S16 18 18 18s2-1.5 4-1.5M5 13l5-3-2-3 5-2 4 7M17 8a1.5 1.5 0 1 0 3 0 1.5 1.5 0 1 0-3 0',
  STRENGTH: 'M6.5 6v12M3 9v6M17.5 6v12M21 9v6M6.5 12h11',
  OTHER: 'M12 3a9 9 0 1 0 0 18 9 9 0 1 0 0-18M12 3l3 6-3 4-3-4zM3.5 10 9 9M20.5 10 15 9M9 13l-2 6M15 13l2 6',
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

const HEIGHT = { Z1: 22, Z2: 40, Z3: 60, Z4: 80, Z5: 100, RACE: 72 }

/** Le profil d'intensité d'une séance : largeur = durée, hauteur et couleur = zone d'effort. */
export function Intensity({ workout }: { workout: Workout }) {
  const steps = workout.blocks.flatMap((block) => Array.from({ length: block.repeat }, () => block.steps).flat())
  if (steps.length < 2) return null
  return (
    <div className="intensity" aria-hidden="true">
      {steps.map((step, i) => (
        <i key={i} className={`zone-${step.zone.toLowerCase()}`} style={{ flexGrow: step.durationSec, height: `${HEIGHT[step.zone]}%` }} />
      ))}
    </div>
  )
}

export function WorkoutRow({ workout, detailed = false }: { workout: Workout; detailed?: boolean }) {
  const race = workout.type === 'RACE'
  const fixed = workout.type === 'FIXED'
  return (
    <Link to={`/seance/${workout.id}`} className={`workout ${sportClass(workout.sport)} ${workout.status.toLowerCase()} ${race ? 'race' : ''}`}>
      <span className="workout-head">
        <span className="sport-badge"><Icon name={workout.sport} /></span>
        <span className="workout-text">
          <strong>{workout.title}</strong>
          <span className="meta">
            {race ? 'Jour de course' : SPORTS[workout.sport]} · {race ? 'environ ' : ''}{minutes(workout.durationMin)}
            {workout.elevationM !== null && workout.elevationM > 0 && ` · D+ ${workout.elevationM} m`}
            {fixed && workout.origin === 'PLAN' && ' · fixe'}
            {workout.origin === 'COACH' && ' · coach'}{workout.origin === 'USER' && ' · ajoutée'}
          </span>
        </span>
        {workout.status === 'DONE' && (
          <span className="state done"><Icon name="check" /><span>Faite{workout.feedbackRpe ? ` · ${workout.feedbackRpe}/10` : ''}</span></span>
        )}
        {workout.status === 'SKIPPED' && <span className="state skipped"><Icon name="close" /><span className="sr-only">Pas faite</span></span>}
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

/** Choix exclusif sous forme de boutons côte à côte. */
export function Segmented<T extends string>({ label, value, options, onChange }: {
  label: string
  value: T
  options: [T, string][]
  onChange: (value: T) => void
}) {
  const name = useId()
  return (
    <fieldset className="segmented">
      <legend>{label}</legend>
      <div>
        {options.map(([v, text]) => (
          <label key={v}>
            <input type="radio" name={name} checked={value === v} onChange={() => onChange(v)} />
            <span>{text}</span>
          </label>
        ))}
      </div>
    </fieldset>
  )
}

/** Nombre entier avec boutons − et +. */
export function Counter({ label, value, min, max, onChange, children }: {
  label: string
  value: number
  min: number
  max: number
  onChange: (value: number) => void
  children?: ReactNode
}) {
  return (
    <div className="counter" role="group" aria-label={label}>
      <span className="counter-label">{children ?? label}</span>
      <button type="button" aria-label={`${label} : une de moins`} disabled={value <= min} onClick={() => onChange(value - 1)}>−</button>
      <output aria-live="polite">{value}</output>
      <button type="button" aria-label={`${label} : une de plus`} disabled={value >= max} onClick={() => onChange(value + 1)}>+</button>
    </div>
  )
}

/** Convertit un champ de temps facultatif, ou lève une erreur lisible. */
export function readClock(text: string, name: string, example: string): number | null {
  if (!text.trim()) return null
  const value = parseClock(text)
  if (value === null) throw new Error(`${name} : écris le temps comme ${example}.`)
  return value
}
