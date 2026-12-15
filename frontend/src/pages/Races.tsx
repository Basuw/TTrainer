import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { api, type Feasibility, type Format, type Priority, type Race, type Verdict } from '../api'
import { useApp } from '../context'
import { capital, clock, daysBetween, FORMATS, fullDate, PRIORITIES, raceLabel } from '../format'
import { Field, Form, readClock, useAction } from '../ui'

export function Races() {
  const { plan, reload } = useApp()
  const upcoming = plan.races.filter((r) => r.date >= plan.today)
  const past = plan.races.filter((r) => r.date < plan.today).reverse()
  const [editing, setEditing] = useState<number | 'new' | null>(upcoming.length === 0 ? 'new' : null)
  const [saved, setSaved] = useState(false)

  const done = async () => {
    await reload()
    setEditing(null)
    setSaved(true)
  }

  return (
    <>
      <header className="page-head">
        <p className="eyebrow">Tes objectifs</p>
        <h1>Courses</h1>
      </header>
      {saved && <p className="success" role="status">Ton plan est à jour. <Link to="/plan">Voir le plan</Link></p>}
      <ul className="races">
        {upcoming.map((race) => (
          <li key={race.id}>
            {editing === race.id
              ? <RaceForm race={race} today={plan.today} onSaved={done} onCancel={() => setEditing(null)} />
              : <RaceCard race={race} check={plan.feasibility?.[race.id]} days={daysBetween(plan.today, race.date)} onEdit={() => { setEditing(race.id); setSaved(false) }} onDeleted={done} />}
          </li>
        ))}
      </ul>
      {editing === 'new'
        ? <RaceForm today={plan.today} onSaved={done} onCancel={upcoming.length > 0 ? () => setEditing(null) : undefined} />
        : <button className="primary" onClick={() => { setEditing('new'); setSaved(false) }}>Ajouter une course</button>}
      {past.length > 0 && (
        <section>
          <h2>Courses passées</h2>
          <ul className="past">{past.map((r) => <li key={r.id}><strong>{r.name}</strong> {raceLabel(r)}, {fullDate(r.date)}</li>)}</ul>
        </section>
      )}
    </>
  )
}

function RaceCard({ race, check, days, onEdit, onDeleted }: {
  race: Race
  check?: Feasibility
  days: number
  onEdit: () => void
  onDeleted: () => Promise<void>
}) {
  const { busy, error, run } = useAction()
  const [confirming, setConfirming] = useState(false)
  return (
    <article className={`race-card priority-${race.priority}`}>
      <p className="countdown-days">{days === 0 ? 'Jour J' : `J-${days}`}</p>
      <div>
        <p className="eyebrow">{PRIORITIES[race.priority].name}</p>
        <h2>{race.name}</h2>
        <p>{capital(fullDate(race.date))}</p>
        <p className="meta">{raceLabel(race)}{race.targetSec && ` · objectif ${clock(race.targetSec)}`}</p>
        {check && <FeasibilityNote check={check} />}
        {error && <p className="error" role="alert">{error}</p>}
        <div className="actions">
          {confirming ? (
            <>
              <p>Supprimer cette course et recalculer le plan ?</p>
              <button className="danger" disabled={busy} onClick={() => void run(async () => {
                await api('DELETE', `/races/${race.id}`)
                await onDeleted()
              })}>Supprimer la course</button>
              <button onClick={() => setConfirming(false)}>Garder</button>
            </>
          ) : (
            <>
              <button onClick={onEdit}>Modifier</button>
              <button className="ghost" onClick={() => setConfirming(true)}>Supprimer</button>
            </>
          )}
        </div>
      </div>
    </article>
  )
}

export function RaceForm({ race, today, onSaved, onCancel, cancelLabel = 'Annuler' }: {
  race?: Race
  today: string
  onSaved: () => Promise<void>
  onCancel?: () => void
  cancelLabel?: string
}) {
  const [name, setName] = useState(race?.name ?? '')
  const [date, setDate] = useState(race?.date ?? '')
  const [format, setFormat] = useState<Format>(race?.format ?? 'RUN_10K')
  const [distance, setDistance] = useState(race?.customDistanceM ? String(race.customDistanceM / 1000) : '')
  const [priority, setPriority] = useState<Priority>(race?.priority ?? 'A')
  const [goal, setGoal] = useState(race?.targetSec ? clock(race.targetSec) : '')
  const [check, setCheck] = useState<Feasibility | null>(null)

  const body = () => ({
    name, date, format, priority,
    customDistanceM: format === 'RUN_OTHER' ? Math.round(Number(distance) * 1000) : null,
    targetSec: readClock(goal, 'Temps visé', '49:30 ou 3:45:00'),
  })

  // Faisabilité recalculée pendant la saisie, une fois la date choisie.
  useEffect(() => {
    let request: ReturnType<typeof body>
    try {
      request = { ...body(), name: name.trim() || 'Course' }
    } catch {
      return undefined
    }
    if (!date || (format === 'RUN_OTHER' && !(Number(distance) >= 3))) {
      setCheck(null)
      return undefined
    }
    let live = true
    const timer = setTimeout(() => {
      api<Feasibility>('POST', '/races/check', request).then((c) => { if (live) setCheck(c) }, () => { if (live) setCheck(null) })
    }, 400)
    return () => { live = false; clearTimeout(timer) }
  }, [date, format, distance, priority, goal]) // eslint-disable-line react-hooks/exhaustive-deps

  async function save() {
    if (check?.verdict === 'IMPOSSIBLE') throw new Error(check.message)
    await (race ? api('PUT', `/races/${race.id}`, body()) : api('POST', '/races', body()))
    await onSaved()
  }

  return (
    <section className="panel">
      <h2>{race ? 'Modifier la course' : 'Nouvelle course'}</h2>
      <Form submit={race ? 'Enregistrer et recalculer' : 'Créer mon plan'} onSubmit={save}
        extra={onCancel && <button type="button" onClick={onCancel}>{cancelLabel}</button>}>
        <Field label="Nom de la course">
          {(id) => <input id={id} required maxLength={100} value={name} onChange={(e) => setName(e.target.value)} />}
        </Field>
        <div className="row">
          <Field label="Date">
            {(id) => <input id={id} type="date" required min={today} value={date} onChange={(e) => setDate(e.target.value)} />}
          </Field>
          <Field label="Format">
            {(id) => (
              <select id={id} value={format} onChange={(e) => setFormat(e.target.value as Format)}>
                {FORMATS.map((g) => (
                  <optgroup key={g.group} label={g.group}>{g.options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</optgroup>
                ))}
              </select>
            )}
          </Field>
          {format === 'RUN_OTHER' && (
            <Field label="Distance (km)">
              {(id) => <input id={id} type="number" required min={3} max={50} step={0.1} value={distance} onChange={(e) => setDistance(e.target.value)} />}
            </Field>
          )}
        </div>
        <fieldset>
          <legend>Importance</legend>
          <div className="choice-list">
            {(Object.keys(PRIORITIES) as Priority[]).map((p) => (
              <label key={p} className="choice">
                <input type="radio" name="priority" checked={priority === p} onChange={() => setPriority(p)} />
                <span><strong>{PRIORITIES[p].name}</strong><span className="meta">{PRIORITIES[p].help}</span></span>
              </label>
            ))}
          </div>
        </fieldset>
        <Field label="Temps visé (facultatif)" help="Par exemple 49:30 ou 3:45:00.">
          {(id, help) => <input id={id} className="short" autoComplete="off" aria-describedby={help} value={goal} onChange={(e) => setGoal(e.target.value)} />}
        </Field>
        {check && <FeasibilityNote check={check} />}
      </Form>
    </section>
  )
}

const VERDICTS: Record<Verdict, string> = { EASY: 'Facile', REALISTIC: 'Réalisable', AMBITIOUS: 'Ambitieux', IMPOSSIBLE: 'Impossible' }

/** Verdict de faisabilité d'un objectif, avec son explication. */
function FeasibilityNote({ check }: { check: Feasibility }) {
  return (
    <p className={`verdict verdict-${(check.verdict ?? 'unknown').toLowerCase()}`} role="status">
      <strong>{check.verdict ? VERDICTS[check.verdict] : 'À vérifier'}</strong>
      <span>{check.message}</span>
    </p>
  )
}
