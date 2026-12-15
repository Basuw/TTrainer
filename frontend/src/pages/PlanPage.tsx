import { useEffect, useRef, useState, type DragEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { api, type Plan, type Workout } from '../api'
import { useApp } from '../context'
import { addDays, capital, DAY_NAMES, minutes, monday, PHASES, shortDate } from '../format'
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
  // Glisser-déposer à la souris : une séance à faire vers un jour à partir d'aujourd'hui. Au clavier ou au doigt : « Déplacer » sur la séance.
  const movable = (w: Workout) => w.status === 'PLANNED' && w.type !== 'RACE' && w.date >= plan.today
  const accepts = (date: string) => dragged !== null && date >= plan.today && date !== dragged.date
  const drop = (date: string) => (event: DragEvent) => {
    event.preventDefault()
    setOver(null)
    const w = dragged
    setDragged(null)
    if (w && accepts(date)) void run(async () => { await api('PATCH', `/workouts/${w.id}`, { date }); await reload() })
  }
  const total = days.flatMap((d) => d.list).filter((w) => w.type !== 'RACE').reduce((sum, w) => sum + w.durationMin, 0)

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
              <strong>{PHASES[week.phase].name}{week.lighter && ', semaine allégée'}.</strong> {PHASES[week.phase].goal} {minutes(total)} d'entraînement.
            </p>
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
                        <div key={w.id} className="draggable" draggable title="Glisse la séance vers un autre jour"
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
function Elevation({ plan, selected, onSelect }: { plan: Plan; selected: number; onSelect: (start: string) => void }) {
  const { weeks, races, today } = plan
  const scroller = useRef<HTMLDivElement>(null)
  const raceMinutes = (start: string) => plan.workouts
    .filter((w) => w.type === 'RACE' && monday(w.date) === start).reduce((sum, w) => sum + w.durationMin, 0)
  const volumes = weeks.map((w) => Math.max(0, w.plannedMinutes - raceMinutes(w.start)))
  const max = Math.max(...volumes, 1)
  const y = (v: number) => 100 - (v / max) * 82
  const line = volumes.map((v, i) => `${i + 0.5} ${y(v)}`).join(' L')
  const path = `M0 100 L0 ${y(volumes[0])} L${line} L${weeks.length} ${y(volumes.at(-1)!)} L${weeks.length} 100Z`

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
        <div className="elevation-inner" style={{ minWidth: `${weeks.length * 2}rem` }}>
          <div className="elevation-chart">
            <svg viewBox={`0 0 ${weeks.length} 100`} preserveAspectRatio="none" aria-hidden="true"><path d={path} /></svg>
            <div className="elevation-weeks">
              {weeks.map((w, i) => {
                const race = races.find((r) => monday(r.date) === w.start)
                const label = `Semaine du ${shortDate(w.start)} : ${PHASES[w.phase].name}, ${minutes(volumes[i])}${race ? `, course ${race.name}` : ''}`
                return (
                  <button key={w.start} onClick={() => onSelect(w.start)} aria-pressed={i === selected} aria-label={label} title={capital(label)}
                    className={w.start === monday(today) ? 'now' : ''}>
                    {race && <span className={`flag priority-${race.priority}`} aria-hidden="true">⚑</span>}
                  </button>
                )
              })}
            </div>
          </div>
          <div className="elevation-phases" aria-hidden="true">
            {spans.map((s, i) => (
              <span key={i} style={{ flexGrow: s.length }} className={s.phase.toLowerCase()}>
                {s.length >= 3 ? PHASES[s.phase as keyof typeof PHASES].name : ''}
              </span>
            ))}
          </div>
        </div>
      </div>
    </section>
  )
}
