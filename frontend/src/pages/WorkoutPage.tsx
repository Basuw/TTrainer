import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { api, type Status, type Step, type Workout, type WorkoutLog } from '../api'
import { BodyMap } from '../body'
import { useApp } from '../context'
import { addDays, capital, clock, fullDate, km, minutes, monday, parseClock, seconds, shortDate, SPORTS, target } from '../format'
import { describeSet, ExerciseTips, useExercises } from '../strength'
import { Field, Form, Icon, Intensity, Segmented, sportClass, useAction } from '../ui'

const ORIGINS = { PLAN: null, USER: 'Ajoutée par toi', COACH: 'Ajoutée par le coach' }

export function WorkoutPage() {
  const { plan, reload } = useApp()
  const { id } = useParams()
  const navigate = useNavigate()
  const { busy, error, run } = useAction()
  const [moving, setMoving] = useState(false)
  const [date, setDate] = useState('')
  const workout = plan.workouts.find((w) => w.id === Number(id))

  if (!workout) {
    return (
      <section className="empty">
        <h1>Séance introuvable</h1>
        <p>Le plan a peut-être été recalculé, ou la séance a été retirée.</p>
        <Link className="button primary" to="/plan">Voir le plan</Link>
      </section>
    )
  }

  const race = workout.type === 'RACE'
  const future = workout.date > plan.today
  const added = workout.origin !== 'PLAN'
  const patch = async (body: { status?: Status; date?: string }) => {
    await api('PATCH', `/workouts/${workout.id}`, body)
    await reload()
  }
  const remove = () => void run(async () => {
    await api('DELETE', `/workouts/${workout.id}`)
    await reload()
    navigate(`/plan?semaine=${monday(workout.date)}`)
  })
  const origin = ORIGINS[workout.origin]
  // Une activité ajoutée et faite porte la distance réelle ; ailleurs, la distance est estimée.
  const measured = added && workout.status === 'DONE'
  const pace = measured && workout.sport === 'RUN' && workout.distanceM ? clock(Math.round((workout.durationMin * 60000) / workout.distanceM)) : null

  return (
    <article className={`detail ${sportClass(workout.sport)}`}>
      <Link className="back" to={`/plan?semaine=${monday(workout.date)}`}>← Semaine</Link>
      <header>
        <Icon name={workout.sport} />
        <div>
          <h1>{workout.title}</h1>
          <p className="meta">
            {capital(fullDate(workout.date))}
            {origin && ` · ${origin}`}{!added && workout.locked && workout.status === 'PLANNED' && ' · déplacée'}
          </p>
        </div>
      </header>
      <dl className="facts">
        <div><dt>Sport</dt><dd>{SPORTS[workout.sport]}</dd></div>
        <div><dt>Durée</dt><dd>{race && '≈ '}{minutes(workout.durationMin)}</dd></div>
        {workout.distanceM && <div><dt>Distance</dt><dd>{!race && !measured && '≈ '}{workout.sport === 'SWIM' && measured ? `${workout.distanceM} m` : km(workout.distanceM)}</dd></div>}
        {pace && <div><dt>Allure</dt><dd>{pace} /km</dd></div>}
      </dl>
      <p className="purpose">{workout.purpose}</p>
      <Intensity workout={workout} />

      {workout.blocks.length > 0 && (
        <ol className="blocks">
          {workout.blocks.map((block, i) => (
            <li key={i}>
              {block.repeat > 1 && <p className="repeat">{block.repeat} fois</p>}
              <ul>{block.steps.map((step, j) => <StepRow key={j} step={step} />)}</ul>
            </li>
          ))}
        </ol>
      )}

      {workout.log && <LogView log={workout.log} />}

      {error && <p className="error" role="alert">{error}</p>}
      <div className="actions">
        {workout.status === 'PLANNED' ? (
          <>
            {!future && <button className="primary" disabled={busy} onClick={() => void run(() => patch({ status: 'DONE' }))}>Marquer comme faite</button>}
            {added
              ? <button disabled={busy} onClick={remove}>Supprimer la séance</button>
              : <button disabled={busy} onClick={() => void run(() => patch({ status: 'SKIPPED' }))}>Je ne la ferai pas</button>}
            {!race && (
              <button disabled={busy} aria-expanded={moving} onClick={() => {
                setDate(workout.date > plan.today ? workout.date : plan.today)
                setMoving(!moving)
              }}>Déplacer</button>
            )}
            {!race && (
              <button className="ghost" onClick={() => navigate('/coach', {
                state: { draft: `À propos de la séance « ${workout.title} » du ${shortDate(workout.date)} (#${workout.id}) : ` },
              })}><Icon name="coach" /> Adapter avec le coach</button>
            )}
          </>
        ) : (
          <>
            <p className="status">{workout.status === 'DONE' ? 'Séance faite' : 'Séance pas faite'}</p>
            <button disabled={busy} onClick={() => void run(() => patch({ status: 'PLANNED' }))}>Annuler</button>
          </>
        )}
      </div>
      {moving && workout.status === 'PLANNED' && (
        <Form submit="Déplacer la séance" label="Déplacer la séance" onSubmit={async () => {
          await patch({ date })
          setMoving(false)
        }}>
          <Field label="Nouvelle date" help="La séance garde cette date, même si le plan est recalculé ensuite. Sur ordinateur, tu peux aussi la glisser dans la semaine.">
            {(fieldId, help) => (
              <input id={fieldId} type="date" required aria-describedby={help} min={plan.today} max={addDays(workout.date, 14)}
                value={date} onChange={(e) => setDate(e.target.value)} />
            )}
          </Field>
        </Form>
      )}
      {workout.status === 'DONE' && !race && <Feedback workout={workout} />}
      {workout.status === 'DONE' && race && workout.sport === 'RUN' && workout.distanceM && <RaceResult workout={workout} />}
    </article>
  )
}

const FEELS: [string, string][] = [['1', 'Très mal'], ['2', 'Mal'], ['3', 'Correct'], ['4', 'Bien'], ['5', 'Très bien']]

/** Le ressenti après la séance : le coach s'en sert pour adapter la suite. */
function Feedback({ workout }: { workout: Workout }) {
  const { reload } = useApp()
  const navigate = useNavigate()
  const [rpe, setRpe] = useState(workout.feedbackRpe ? String(workout.feedbackRpe) : '')
  const [feel, setFeel] = useState(workout.feedbackFeel ? String(workout.feedbackFeel) : '')
  const [note, setNote] = useState(workout.feedbackNote ?? '')
  const [saved, setSaved] = useState(false)
  const summary = [rpe && `effort ${rpe}/10`, feel && `forme : ${FEELS[Number(feel) - 1][1].toLowerCase()}`, note.trim()].filter(Boolean).join(', ')
  return (
    <section className="panel feedback">
      <h2>Ton ressenti</h2>
      <Form submit="Enregistrer" label="Ton ressenti" onSubmit={async () => {
        if (!rpe && !feel && !note.trim()) throw new Error("Indique au moins l'effort, la forme ou une note.")
        await api('PATCH', `/workouts/${workout.id}`, {
          feedbackRpe: rpe ? Number(rpe) : null, feedbackFeel: feel ? Number(feel) : null, feedbackNote: note,
        })
        await reload()
        setSaved(true)
      }} extra={(
        <button type="button" className="ghost" onClick={() => navigate('/coach', {
          state: { draft: `Séance « ${workout.title} » du ${shortDate(workout.date)} faite${summary ? ` : ${summary}` : ''}. ` },
        })}><Icon name="coach" /> En parler au coach</button>
      )}>
        <Field label="Effort ressenti" help="1 : très facile, 10 : effort maximal.">
          {(id, help) => (
            <select id={id} aria-describedby={help} value={rpe} onChange={(e) => { setRpe(e.target.value); setSaved(false) }}>
              <option value="">Choisir</option>
              {Array.from({ length: 10 }, (_, i) => <option key={i} value={i + 1}>{i + 1}</option>)}
            </select>
          )}
        </Field>
        <Segmented label="Forme du jour" value={feel} options={FEELS} onChange={(v) => { setFeel(v); setSaved(false) }} />
        <Field label="Note (facultatif)">
          {(id) => <textarea id={id} rows={3} maxLength={1000} value={note} placeholder="Jambes lourdes, chaleur, douleur au mollet…"
            onChange={(e) => { setNote(e.target.value); setSaved(false) }} />}
        </Field>
        {saved && <p className="success" role="status">Ressenti enregistré.</p>}
      </Form>
    </section>
  )
}

/** Le temps réalisé le jour de la course : il compte pour les records et le niveau. */
function RaceResult({ workout }: { workout: Workout }) {
  const [time, setTime] = useState('')
  const [saved, setSaved] = useState(false)
  if (saved) return <p className="success" role="status">Résultat ajouté à ton profil. Bravo !</p>
  return (
    <section className="panel">
      <h2>Ton résultat</h2>
      <Form submit="Ajouter à mon profil" label="Ton résultat" onSubmit={async () => {
        const sec = parseClock(time)
        if (sec === null) throw new Error('Temps : écris-le comme 49:30 ou 1:45:00.')
        await api('POST', '/performances', {
          name: workout.title.replace(/^Jour de course : /, ''), date: workout.date, distanceM: workout.distanceM, timeSec: sec, raceId: workout.raceId,
        })
        setSaved(true)
      }}>
        <Field label={`Ton temps sur ${km(workout.distanceM!)}`} help={`Par exemple ${clock(Math.round(workout.durationMin * 60))}.`}>
          {(id, help) => <input id={id} required aria-describedby={help} inputMode="numeric" value={time} onChange={(e) => setTime(e.target.value)} />}
        </Field>
      </Form>
    </section>
  )
}

function StepRow({ step }: { step: Step }) {
  const aim = target(step)
  return (
    <li className={`step zone-${step.zone.toLowerCase()}`}>
      <span className="amount">{step.byDistance ? `${step.distanceM} m` : seconds(step.durationSec)}</span>
      <span>
        <strong>{step.label}</strong>
        {(aim || step.hrLow) && (
          <span className="meta">{[aim, step.hrLow && `${step.hrLow} à ${step.hrHigh} bpm`].filter(Boolean).join(' · ')}</span>
        )}
      </span>
      <span className="zone">{step.zone === 'RACE' ? 'Course' : step.zone}</span>
      {step.exercise && <ExerciseTips id={step.exercise} />}
    </li>
  )
}

/** Détail saisi pour une activité : muscles travaillés et exercices avec leurs séries. */
function LogView({ log }: { log: WorkoutLog }) {
  const { list } = useExercises()
  const name = (id: string) => list?.find((e) => e.id === id)?.name ?? id
  return (
    <section className="panel log-view">
      <h2>Détail de la séance</h2>
      {log.muscles.length > 0 && <BodyMap selected={log.muscles} />}
      {log.exercises.length > 0 && (
        <ul className="log-lines">
          {log.exercises.map((x) => (
            <li key={x.exercise}>
              <strong>{name(x.exercise)}</strong>
              <span className="meta">{x.sets.length} série{x.sets.length > 1 ? 's' : ''} : {x.sets.map(describeSet).join(', ')}</span>
              <ExerciseTips id={x.exercise} />
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
