import { useEffect, useRef, useState, type DragEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { api, type Plan, type Workout } from '../api'
import { useApp } from '../context'
import { addDays, capital, DAY_NAMES, daysBetween, minutes, monday, PHASES, shortDate } from '../format'
import { Icon, useAction, WorkoutRow } from '../ui'
import { AddActivity } from './AddActivity'

export function PlanPage() {
  const { plan, reload } = useApp()
  const [params, setParams] = useSearchParams()
  const [adding, setAdding] = useState<string | null>(null)
  const [dragged, setDragged] = useState<Workout | null>(null)
  const [over, setOver] = useState<string | null>(null)
  const { error, run } = useAction()
  const current = monday(plan.today)

  if (plan.weeks.length === 0) {
    return (
      <>
        <h1>Plan</h1>
        <section className="empty">
          <h2>Ton plan est vide</h2>
          <p>Ajoute une course : les séances seront calculées jusqu'à cette date.</p>
          <Link className="button primary" to="/courses">Ajouter une course</Link>
        </section>
      </>
    )
  }

  const asked = params.get('semaine')
  const fallback = plan.weeks.some((w) => w.start === current) ? current : plan.weeks.at(-1)!.start
  const start = asked && plan.weeks.some((w) => w.start === asked) ? asked : fallback
  const index = plan.weeks.findIndex((w) => w.start === start)
  const week = plan.weeks[index]
  const select = (value: string) => setParams({ semaine: value }, { replace: true })
  const days = DAY_NAMES.map((name, i) => {
    const date = addDays(start, i)
    return { name, date, list: plan.workouts.filter((w) => w.date === date) }
  })
  // Glisser-déposer (mêmes règles que le serveur) : une séance faite change de jour dans le passé ; à faire ou pas faite, elle va
  // à partir d'aujourd'hui (une pas faite redevient à faire) ; 14 jours au plus. Au clavier : « Déplacer » sur la séance.
  const movable = (w: Workout) => w.type !== 'RACE'
  const accepts = (date: string) => dragged !== null && date !== dragged.date
    && (dragged.status === 'DONE' ? date <= plan.today : date >= plan.today)
    && Math.abs(daysBetween(dragged.date, date)) <= 14
  const drop = (date: string) => (event: DragEvent) => {
    event.preventDefault()
    setOver(null)
    const w = dragged
    setDragged(null)
    if (w && accepts(date)) void run(async () => { await api('PATCH', `/workouts/${w.id}`, { date }); await reload() })
  }
  const total = days.flatMap((d) => d.list).filter((w) => w.type !== 'RACE').reduce((sum, w) => sum + w.durationMin, 0)
  const past = days.flatMap((d) => d.list).filter((w) => w.type !== 'RACE' && w.date <= plan.today)
  const done = past.filter((w) => w.status === 'DONE').length
  const doneMin = past.filter((w) => w.status === 'DONE').reduce((sum, w) => sum + w.durationMin, 0)

  return (
    <>
      <h1>Plan</h1>
      {plan.warnings.length > 0 && (
        <ul className="warnings">{plan.warnings.map((w) => <li key={w}>{w}</li>)}</ul>
      )}
      <Elevation plan={plan} selected={index} onSelect={select} />

      <section aria-live="polite">
        <header className="week-head">
          <div>
            <h2>Semaine du {shortDate(start)}{start === current && ' (en cours)'}</h2>
            <p>
              <strong>{PHASES[week.phase].name}{week.lighter && ', semaine allégée'}.</strong> {PHASES[week.phase].goal} {minutes(total)} prévues{start <= plan.today && `, ${minutes(doneMin)} faites`}.
            </p>
            {past.length > 0 && <p className="week-done"><Icon name="check" /> {done} séance{done > 1 ? 's' : ''} validée{done > 1 ? 's' : ''} sur {past.length} prévue{past.length > 1 ? 's' : ''} à ce jour</p>}
          </div>
          <div className="week-nav">
            <button onClick={() => setAdding(start <= plan.today && addDays(start, 6) >= plan.today ? plan.today : start)} aria-haspopup="dialog">
              <Icon name="plus" /> Activité
            </button>
            <button disabled={index === 0} onClick={() => select(plan.weeks[index - 1].start)} aria-label="Semaine précédente">←</button>
            {start !== current && plan.weeks.some((w) => w.start === current) && <button onClick={() => select(current)}>Cette semaine</button>}
            <button disabled={index === plan.weeks.length - 1} onClick={() => select(plan.weeks[index + 1].start)} aria-label="Semaine suivante">→</button>
          </div>
        </header>
        {adding && <AddActivity date={adding} onClose={() => setAdding(null)} />}
        {error && <p className="error" role="alert">{error}</p>}
        <ol className="week">
          {days.map((day) => (
            <li key={day.date} className={[day.date === plan.today && 'is-today', over === day.date && 'drop-target'].filter(Boolean).join(' ')}
              onDragOver={(e) => { if (accepts(day.date)) { e.preventDefault(); setOver(day.date) } }}
              onDragLeave={() => setOver((o) => (o === day.date ? null : o))}
              onDrop={drop(day.date)}>
              <h3><span>{day.name}</span> {shortDate(day.date)}</h3>
              {day.list.length > 0
                ? (
                  <div className="stack">
                    {day.list.map((w) => movable(w)
                      ? (
                        <div key={w.id} className="draggable" draggable title="Glisse l'activité vers un autre jour"
                          onDragStart={(e) => { e.dataTransfer.effectAllowed = 'move'; setDragged(w) }}
                          onDragEnd={() => { setDragged(null); setOver(null) }}>
                          <WorkoutRow workout={w} />
                        </div>
                      )
                      : <WorkoutRow key={w.id} workout={w} />)}
                  </div>
                )
                : <p className="rest">Repos</p>}
            </li>
          ))}
        </ol>
      </section>
    </>
  )
}

/** Le volume des semaines dessiné comme un profil de parcours, avec un drapeau sur chaque course. */
/** Durée courte pour le graphique : 45' ou 5h15. */
const compact = (min: number) => (min < 60 ? `${min}'` : `${Math.floor(min / 60)}h${String(min % 60).padStart(2, '0')}`)

function Elevation({ plan, selected, onSelect }: { plan: Plan; selected: number; onSelect: (start: string) => void }) {
  const { weeks, races, today } = plan
  const scroller = useRef<HTMLDivElement>(null)
  const raceMinutes = (start: string) => plan.workouts
    .filter((w) => w.type === 'RACE' && monday(w.date) === start).reduce((sum, w) => sum + w.durationMin, 0)
  // Prévu = les séances au calendrier (comme l'en-tête de la semaine) ; volume du moteur seulement si la semaine est vide.
  const volumes = weeks.map((w) => {
    const list = plan.workouts.filter((x) => x.type !== 'RACE' && monday(x.date) === w.start)
    return list.length > 0 ? list.reduce((sum, x) => sum + x.durationMin, 0) : Math.max(0, w.plannedMinutes - raceMinutes(w.start))
  })
  const done = weeks.map((w) => plan.workouts.filter((x) => x.status === 'DONE' && x.type !== 'RACE' && monday(x.date) === w.start)
    .reduce((sum, x) => sum + x.durationMin, 0))
  const max = Math.max(...volumes, ...done, 1)

  useEffect(() => {
    const box = scroller.current
    if (box) box.scrollLeft = ((selected + 0.5) / weeks.length) * box.scrollWidth - box.clientWidth / 2
  }, [selected, weeks.length])

  const spans: { phase: string; length: number }[] = []
  for (const w of weeks) {
    const last = spans.at(-1)
    if (last?.phase === w.phase) last.length++
    else spans.push({ phase: w.phase, length: 1 })
  }

  return (
    <section className="elevation" aria-label="Volume par semaine">
      <div className="elevation-scroll" ref={scroller}>
        <div className="elevation-inner" style={{ minWidth: `${weeks.length * 3}rem` }}>
          <div className="elevation-chart">
            <span className="elevation-max" aria-hidden="true">{minutes(max)}</span>
            <div className="elevation-weeks">
              {weeks.map((w, i) => {
                const race = races.find((r) => monday(r.date) === w.start)
                const label = `Semaine du ${shortDate(w.start)} : ${PHASES[w.phase].name}, ${minutes(volumes[i])}${done[i] ? `, ${minutes(done[i])} faites` : ''}${race ? `, course ${race.name}` : ''}`
                return (
                  <button key={w.start} onClick={() => onSelect(w.start)} aria-pressed={i === selected} aria-label={label} title={capital(label)}
                    className={w.start === monday(today) ? 'now' : ''}>
                    {race && <span className={`flag priority-${race.priority}`} aria-hidden="true">⚑</span>}
                    <span className={`bar phase-${w.phase.toLowerCase()}${w.lighter ? ' lighter' : ''}`} aria-hidden="true"
                      style={{ height: `${(Math.max(volumes[i], done[i]) / max) * 86}%` }}>
                      {done[i] > 0 && <i style={{ height: `${Math.min(100, (done[i] / Math.max(volumes[i], done[i])) * 100)}%` }} />}
                    </span>
                  </button>
                )
              })}
            </div>
          </div>
          <div className="elevation-numbers" aria-hidden="true">
            {weeks.map((w, i) => (
              <span key={w.start} className={i === selected ? 'on' : ''}>
                {w.start <= monday(today) && <b>{compact(done[i])}</b>}
                <span>{compact(volumes[i])}</span>
              </span>
            ))}
          </div>
          <div className="elevation-phases" aria-hidden="true">
            {spans.map((s, i) => (
              <span key={i} style={{ flexGrow: s.length }} className={`phase-${s.phase.toLowerCase()}`}>
                {s.length >= 3 ? PHASES[s.phase as keyof typeof PHASES].name : ''}
              </span>
            ))}
          </div>
        </div>
      </div>
      <p className="elevation-legend meta" aria-hidden="true"><i className="solid" /> Fait <i /> Prévu · chiffres : <b>fait</b> / prévu</p>
    </section>
  )
}
