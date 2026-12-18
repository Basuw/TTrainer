import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { api, type NewWorkout, type Sport, type WorkoutLog, type ZoneName } from '../api'
import { useApp } from '../context'
import { addDays, clock, shortDate, SPORTS } from '../format'
import { StrengthLog } from '../strength'
import { type DraftBlock, preset, toBlocks, WorkoutBuilder } from '../builder'
import { Field, Form, Icon, Segmented } from '../ui'

const KINDS: Sport[] = ['RUN', 'BIKE', 'SWIM', 'STRENGTH', 'OTHER']
const EFFORTS: [ZoneName, string][] = [['Z2', 'Facile'], ['Z3', 'Modérée'], ['Z4', 'Intense']]
/** Unité de distance de chaque sport ; le renforcement n'en a pas. */
const UNITS: Partial<Record<Sport, { label: string; meters: number; step: number; max: number }>> = {
  RUN: { label: 'Distance (km)', meters: 1000, step: 0.01, max: 400 },
  BIKE: { label: 'Distance (km)', meters: 1000, step: 0.1, max: 1000 },
  SWIM: { label: 'Distance (m)', meters: 1, step: 25, max: 50000 },
  OTHER: { label: 'Distance (km, facultatif)', meters: 1000, step: 0.1, max: 1000 },
}

/**
 * Popup d'ajout : une activité déjà faite (sport, durée, distance, et pour le renforcement les muscles et les exercices)
 * ou une séance à prévoir dans le plan.
 */
export function AddActivity({ date: initial, onClose }: { date: string; onClose: () => void }) {
  const { plan, reload } = useApp()
  const navigate = useNavigate()
  const dialog = useRef<HTMLDialogElement>(null)
  const [done, setDone] = useState(initial <= plan.today)
  const [date, setDate] = useState(initial)
  const [sport, setSport] = useState<Sport>('RUN')
  const [title, setTitle] = useState('')
  const [duration, setDuration] = useState('45')
  const [distance, setDistance] = useState('')
  const [elevation, setElevation] = useState('')
  const [zone, setZone] = useState<ZoneName>('Z2')
  const [log, setLog] = useState<WorkoutLog>({ muscles: [], exercises: [] })
  // Séance en boucles (fractionné) pour la course, le vélo et la natation ; sinon une durée et une intensité.
  const [blocks, setBlocks] = useState<DraftBlock[] | null>(null)
  const structured = blocks !== null && (sport === 'RUN' || sport === 'BIKE' || sport === 'SWIM')

  useEffect(() => {
    const d = dialog.current
    if (d && !d.open) d.showModal()
  }, [])

  const unit = done ? UNITS[sport] : undefined
  const min = Number(duration), dist = Number(distance.replace(',', '.'))
  const pace = sport === 'RUN' && unit && dist > 0 && min > 0 ? `${clock(Math.round((min * 60) / dist))} /km` : null
  const speed = sport === 'BIKE' && unit && dist > 0 && min > 0 ? `${(dist / (min / 60)).toLocaleString('fr-FR', { maximumFractionDigits: 1 })} km/h` : null
  const kind = sport === 'OTHER' ? title.trim() || 'sport' : SPORTS[sport].toLowerCase()

  const switchMode = (value: 'done' | 'planned') => {
    const next = value === 'done'
    setDone(next)
    if (next && date > plan.today) setDate(plan.today)
    if (!next && date < plan.today) setDate(plan.today)
  }

  const submit = async () => {
    if (!structured && (!Number.isInteger(min) || min < 5 || min > 480)) throw new Error('Indique une durée entre 5 et 480 minutes.')
    if (sport === 'OTHER' && !title.trim()) throw new Error('Indique le sport pratiqué, par exemple « Escalade ».')
    let distanceM: number | null = null
    if (unit && distance.trim()) {
      if (!(dist > 0 && dist <= unit.max)) throw new Error(`Indique une distance entre 0 et ${unit.max.toLocaleString('fr-FR')}.`)
      distanceM = Math.round(dist * unit.meters)
    }
    const climb = sport === 'RUN' || sport === 'BIKE' ? elevation.trim() : ''
    if (climb && !(/^\d+$/.test(climb) && Number(climb) <= 20000)) throw new Error('Indique un D+ en mètres, entre 0 et 20 000.')
    const name = title.trim() || SPORTS[sport]
    // Une valeur vide ou nulle dans une série n'est pas envoyée.
    const clean = (v: number | null | undefined) => (v && v > 0 ? v : null)
    const body: NewWorkout = {
      date, sport, title: name, done, distanceM, elevationM: climb ? Number(climb) : null,
      ...(structured ? { blocks: toBlocks(blocks, sport) } : { steps: [{ label: name, minutes: min, zone }] }),
      log: sport === 'STRENGTH' && (log.muscles.length > 0 || log.exercises.length > 0)
        ? { muscles: log.muscles, exercises: log.exercises.map((x) => ({ exercise: x.exercise, sets: x.sets.map((s) => ({ reps: clean(s.reps), weightKg: clean(s.weightKg), seconds: clean(s.seconds) })) })) }
        : null,
    }
    await api('POST', '/workouts', body)
    await reload()
    dialog.current?.close()
  }

  return (
    <dialog ref={dialog} className="modal" aria-labelledby="add-activity-title" onClose={onClose}
      onClick={(e) => { if (e.target === dialog.current) dialog.current?.close() }}>
      <div className="modal-body">
        <header className="modal-head">
          <h2 id="add-activity-title">{done ? 'Ajouter une activité faite' : 'Prévoir une séance'}</h2>
          <button type="button" className="ghost icon-button" aria-label="Fermer" onClick={() => dialog.current?.close()}><Icon name="close" /></button>
        </header>
        <Form submit={done ? "Enregistrer l'activité" : 'Ajouter au plan'} label={done ? 'Ajouter une activité faite' : 'Prévoir une séance'} onSubmit={submit}
          extra={(
            <>
              {!done && (
                <button type="button" onClick={() => navigate('/coach', {
                  state: { draft: `Crée-moi une séance de ${kind} le ${shortDate(date)}, d'environ ${duration} min.` },
                })}>Demander au coach</button>
              )}
              <button type="button" className="ghost" onClick={() => dialog.current?.close()}>Annuler</button>
            </>
          )}>
          <Segmented label="Quand ?" value={done ? 'done' : 'planned'} onChange={switchMode}
            options={[['done', 'Je l\'ai faite'], ['planned', 'À prévoir']]} />

          <fieldset>
            <legend>Sport</legend>
            <div className="choice-grid sport-choices">
              {KINDS.map((k) => (
                <label key={k} className={`choice sport-${k.toLowerCase()}`}>
                  <input type="radio" name="activity-sport" checked={sport === k} onChange={() => { setSport(k); if (blocks) setBlocks(preset(k)) }} />
                  <span className="sport-badge"><Icon name={k} /></span>
                  <span>{SPORTS[k]}</span>
                </label>
              ))}
            </div>
          </fieldset>

          <div className="field-row">
            <Field label="Date">
              {(id) => <input id={id} type="date" required value={date} onChange={(e) => setDate(e.target.value)}
                min={done ? addDays(plan.today, -365) : plan.today} max={done ? plan.today : addDays(plan.today, 183)} />}
            </Field>
            {!structured && (
              <Field label="Durée (minutes)">
                {(id) => <input id={id} type="number" inputMode="numeric" required min={5} max={480} step={1} value={duration} onChange={(e) => setDuration(e.target.value)} />}
              </Field>
            )}
            {unit && (
              <Field label={unit.label} help={pace ?? speed ?? undefined}>
                {(id, helpId) => <input id={id} type="number" inputMode="decimal" min={0} max={unit.max} step={unit.step} value={distance}
                  aria-describedby={helpId} onChange={(e) => setDistance(e.target.value)} />}
              </Field>
            )}
            {(sport === 'RUN' || sport === 'BIKE') && (
              <Field label="D+ (m, facultatif)">
                {(id) => <input id={id} type="number" inputMode="numeric" min={0} max={20000} step={10} value={elevation}
                  placeholder="0" onChange={(e) => setElevation(e.target.value)} />}
              </Field>
            )}
          </div>

          <Field label={sport === 'OTHER' ? 'Quel sport ?' : 'Titre (facultatif)'}>
            {(id) => <input id={id} required={sport === 'OTHER'} maxLength={80} value={title} onChange={(e) => setTitle(e.target.value)}
              placeholder={sport === 'OTHER' ? 'Escalade, foot, yoga…' : sport === 'STRENGTH' ? 'Haut du corps, jambes…' : SPORTS[sport]} />}
          </Field>
          {(sport === 'RUN' || sport === 'BIKE' || sport === 'SWIM') && (
            <Segmented label="Contenu" value={structured ? 'blocks' : 'simple'}
              options={[['simple', 'Une seule allure'], ['blocks', 'Fractionné / blocs']]}
              onChange={(v) => setBlocks(v === 'blocks' ? preset(sport) : null)} />
          )}
          {structured
            ? <WorkoutBuilder sport={sport} blocks={blocks} onChange={setBlocks} />
            : <Segmented label="Intensité" value={zone} options={EFFORTS} onChange={setZone} />}

          {sport === 'STRENGTH' && <StrengthLog log={log} onChange={setLog} />}
        </Form>
      </div>
    </dialog>
  )
}
