import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { api, type Status, type Step } from '../api'
import { useApp } from '../context'
import { addDays, capital, fullDate, km, minutes, monday, seconds, SPORTS, target } from '../format'
import { Field, Form, Icon, Intensity, sportClass, useAction } from '../ui'

export function WorkoutPage() {
  const { plan, reload } = useApp()
  const { id } = useParams()
  const { busy, error, run } = useAction()
  const [moving, setMoving] = useState(false)
  const [date, setDate] = useState('')
  const workout = plan.workouts.find((w) => w.id === Number(id))

  if (!workout) {
    return (
      <section className="empty">
        <h1>Séance introuvable</h1>
        <p>Le plan a peut-être été recalculé depuis.</p>
        <Link className="button primary" to="/plan">Voir le plan</Link>
      </section>
    )
  }

  const race = workout.type === 'RACE'
  const future = workout.date > plan.today
  const patch = async (body: { status?: Status; date?: string }) => {
    await api('PATCH', `/workouts/${workout.id}`, body)
    await reload()
  }

  return (
    <article className={`detail ${sportClass(workout.sport)}`}>
      <Link className="back" to={`/plan?semaine=${monday(workout.date)}`}>← Semaine</Link>
      <header>
        <Icon name={workout.sport} />
        <div>
          <h1>{workout.title}</h1>
          <p className="meta">{capital(fullDate(workout.date))}</p>
        </div>
      </header>
      <dl className="facts">
        <div><dt>Sport</dt><dd>{SPORTS[workout.sport]}</dd></div>
        <div><dt>Durée</dt><dd>{race && '≈ '}{minutes(workout.durationMin)}</dd></div>
        {workout.distanceM && <div><dt>Distance</dt><dd>{!race && '≈ '}{km(workout.distanceM)}</dd></div>}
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

      {error && <p className="error" role="alert">{error}</p>}
      <div className="actions">
        {workout.status === 'PLANNED' ? (
          <>
            {!future && <button className="primary" disabled={busy} onClick={() => void run(() => patch({ status: 'DONE' }))}>Marquer comme faite</button>}
            <button disabled={busy} onClick={() => void run(() => patch({ status: 'SKIPPED' }))}>Je ne la ferai pas</button>
            {!race && (
              <button disabled={busy} aria-expanded={moving} onClick={() => {
                setDate(workout.date > plan.today ? workout.date : plan.today)
                setMoving(!moving)
              }}>Déplacer</button>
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
          <Field label="Nouvelle date" help="Si tu modifies ensuite tes courses ou ton profil, le plan est recalculé et la séance reprend sa place d'origine.">
            {(fieldId, help) => (
              <input id={fieldId} type="date" required aria-describedby={help} min={plan.today} max={addDays(workout.date, 14)}
                value={date} onChange={(e) => setDate(e.target.value)} />
            )}
          </Field>
        </Form>
      )}
    </article>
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
    </li>
  )
}
