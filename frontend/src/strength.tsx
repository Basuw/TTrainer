import { useEffect, useId, useState } from 'react'
import { api, type Exercise, type Muscle, type SetLog, type WorkoutLog } from './api'
import { BodyMap, MUSCLES } from './body'

let cache: Promise<Exercise[]> | null = null

/** Base d'exercices, chargée une fois par session de l'app. */
export function useExercises() {
  const [list, setList] = useState<Exercise[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => {
    cache ??= api<Exercise[]>('GET', '/exercises')
    cache.then(setList, (e: Error) => { cache = null; setError(e.message) })
  }, [])
  return { list, error }
}

// shortcut: liste écrite à la main des exercices tenus en secondes ; à passer dans exercises.json si la base grandit.
const TIMED = new Set(['plank', 'side_plank', 'wall_sit', 'copenhagen_plank', 'jump_rope', 'mountain_climber', 'plank_shoulder_tap', 'farmer_carry'])

const muscleList = (list: Muscle[]) => list.map((m) => MUSCLES[m]).join(', ')

/** Fiche d'un exercice : muscles, matériel, conseils et erreur fréquente. */
export function ExerciseCard({ exercise }: { exercise: Exercise }) {
  return (
    <div className="exercise-card">
      <BodyMap selected={exercise.muscles} secondary={exercise.secondary} label={`Muscles de « ${exercise.name} »`} />
      <div>
        {exercise.media && (exercise.media.endsWith('.gif')
          ? <img className="exercise-media" src={exercise.media} alt={`Démonstration : ${exercise.name}`} loading="lazy" />
          : <video className="exercise-media" src={exercise.media} autoPlay loop muted playsInline aria-label={`Démonstration : ${exercise.name}`} />)}
        <p><strong>Muscles :</strong> {muscleList(exercise.muscles)}{exercise.secondary.length > 0 && <span className="meta"> (et {muscleList(exercise.secondary).toLowerCase()})</span>}</p>
        <p><strong>Matériel :</strong> {exercise.equipment}</p>
        <ul className="tips">{exercise.tips.map((t) => <li key={t}>{t}</li>)}</ul>
        <p className="mistake"><strong>Erreur fréquente :</strong> {exercise.mistake}</p>
      </div>
    </div>
  )
}

/** Conseils d'un exercice du plan, dépliables sous l'étape. */
export function ExerciseTips({ id }: { id: string }) {
  const { list } = useExercises()
  const exercise = list?.find((e) => e.id === id)
  if (!exercise) return null
  return (
    <details className="exercise-tips">
      <summary>Comment bien le faire</summary>
      <ExerciseCard exercise={exercise} />
    </details>
  )
}

/**
 * Saisie d'une séance de renforcement : muscles sur le schéma, exercices de la base et séries.
 * Le format (muscles + exercices + séries) est celui de {@link WorkoutLog} : il accueillera d'autres champs plus tard.
 */
export function StrengthLog({ log, onChange }: { log: WorkoutLog; onChange: (log: WorkoutLog) => void }) {
  const { list, error } = useExercises()
  const [search, setSearch] = useState('')
  const [open, setOpen] = useState<string | null>(null)
  const searchId = useId()
  const toggle = (m: Muscle) => onChange({ ...log, muscles: log.muscles.includes(m) ? log.muscles.filter((x) => x !== m) : [...log.muscles, m] })
  const add = (e: Exercise) => onChange({
    muscles: [...log.muscles, ...e.muscles.filter((m) => !log.muscles.includes(m))],
    exercises: [...log.exercises, { exercise: e.id, sets: [TIMED.has(e.id) ? { seconds: 30 } : { reps: 10 }] }],
  })
  const update = (i: number, sets: SetLog[]) => onChange({ ...log, exercises: log.exercises.map((x, j) => (j === i ? { ...x, sets } : x)) })
  const remove = (i: number) => onChange({ ...log, exercises: log.exercises.filter((_, j) => j !== i) })
  const byId = new Map(list?.map((e) => [e.id, e]))

  const words = search.trim().toLowerCase()
  const score = (e: Exercise) => e.muscles.filter((m) => log.muscles.includes(m)).length * 2 + e.secondary.filter((m) => log.muscles.includes(m)).length
  const shown = (list ?? [])
    .filter((e) => !log.exercises.some((x) => x.exercise === e.id))
    .filter((e) => !words || e.name.toLowerCase().includes(words) || muscleList(e.muscles).toLowerCase().includes(words))
    .filter((e) => words || log.muscles.length === 0 || score(e) > 0)
    .sort((a, b) => score(b) - score(a) || a.name.localeCompare(b.name))

  return (
    <div className="strength-log">
      <BodyMap selected={log.muscles} onToggle={toggle} />

      {log.exercises.length > 0 && (
        <section aria-label="Exercices de ta séance" className="log-exercises">
          <h3>Ta séance</h3>
          {log.exercises.map((x, i) => {
            const e = byId.get(x.exercise)
            const timed = TIMED.has(x.exercise)
            return (
              <div key={x.exercise} className="log-exercise">
                <div className="log-exercise-head">
                  <strong>{e?.name ?? x.exercise}</strong>
                  <button type="button" className="ghost small" onClick={() => remove(i)} aria-label={`Retirer ${e?.name ?? 'cet exercice'}`}>Retirer</button>
                </div>
                <ol className="sets">
                  {x.sets.map((set, k) => (
                    <li key={k}>
                      <span className="set-number">Série {k + 1}</span>
                      {timed
                        ? <SetInput label="Secondes" value={set.seconds} max={3600} onChange={(seconds) => update(i, x.sets.map((s, j) => (j === k ? { ...s, seconds } : s)))} />
                        : <SetInput label="Répétitions" value={set.reps} max={1000} onChange={(reps) => update(i, x.sets.map((s, j) => (j === k ? { ...s, reps } : s)))} />}
                      <SetInput label="Charge (kg)" value={set.weightKg} max={500} step={0.5}
                        onChange={(weightKg) => update(i, x.sets.map((s, j) => (j === k ? { ...s, weightKg } : s)))} />
                      {x.sets.length > 1 && (
                        <button type="button" className="ghost small" aria-label={`Retirer la série ${k + 1}`}
                          onClick={() => update(i, x.sets.filter((_, j) => j !== k))}>×</button>
                      )}
                    </li>
                  ))}
                </ol>
                {x.sets.length < 20 && (
                  <button type="button" className="small" onClick={() => update(i, [...x.sets, { ...x.sets.at(-1) }])}>+ Série</button>
                )}
              </div>
            )
          })}
        </section>
      )}

      <section aria-label="Base d'exercices" className="exercise-picker">
        <h3>Ajouter un exercice</h3>
        <div className="field">
          <label htmlFor={searchId}>Chercher un exercice ou un muscle</label>
          <input id={searchId} type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Squat, gainage, mollets…" />
        </div>
        {error && <p className="error" role="alert">{error}</p>}
        {!list && !error && <p className="meta">Chargement des exercices…</p>}
        {list && (
          <p className="meta">
            {log.muscles.length > 0 && !words ? `Exercices pour : ${muscleList(log.muscles).toLowerCase()}.` : `${shown.length} exercices.`}
          </p>
        )}
        <ul className="exercise-list">
          {shown.map((e) => (
            <li key={e.id}>
              <div className="exercise-row">
                <div>
                  <strong>{e.name}</strong>
                  <span className="meta">{muscleList(e.muscles)} · {e.equipment}</span>
                </div>
                <button type="button" className="ghost small" aria-expanded={open === e.id} onClick={() => setOpen(open === e.id ? null : e.id)}>Conseils</button>
                <button type="button" className="small" onClick={() => add(e)} aria-label={`Ajouter ${e.name}`}>+ Ajouter</button>
              </div>
              {open === e.id && <ExerciseCard exercise={e} />}
            </li>
          ))}
        </ul>
      </section>
    </div>
  )
}

function SetInput({ label, value, max, step = 1, onChange }: {
  label: string
  value: number | null | undefined
  max: number
  step?: number
  onChange: (value: number | null) => void
}) {
  const id = useId()
  return (
    <span className="set-input">
      <label htmlFor={id}>{label}</label>
      <input id={id} type="number" inputMode="decimal" min={0} max={max} step={step} value={value ?? ''}
        onChange={(e) => onChange(e.target.value === '' ? null : Number(e.target.value))} />
    </span>
  )
}

/** Résumé d'une série : « 12 × 20 kg », « 45 s ». */
export function describeSet(set: SetLog) {
  const parts = [set.reps && `${set.reps}`, set.seconds && `${set.seconds} s`].filter(Boolean)
  const weight = set.weightKg ? `${set.weightKg.toLocaleString('fr-FR')} kg` : ''
  return [parts.join(' '), weight].filter(Boolean).join(' × ') || '—'
}
