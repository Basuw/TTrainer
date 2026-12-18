import { useState } from 'react'
import { Link } from 'react-router'
import { useApp } from '../context'
import { addDays, capital, DAY_NAMES, daysBetween, longDate, minutes, monday, PHASES, raceLabel } from '../format'
import { Icon, sportClass, WorkoutRow } from '../ui'
import { AddActivity } from './AddActivity'
import { adviceClass, FormCard } from '../health'

export function Today() {
  const { plan, review } = useApp()
  const [adding, setAdding] = useState(false)
  const { today, races, workouts, weeks } = plan
  const todays = workouts.filter((w) => w.date === today)
  const next = races.filter((r) => r.date >= today)
  const start = monday(today)
  const week = weeks.find((w) => w.start === start)
  const thisWeek = workouts.filter((w) => w.date >= start && w.date <= addDays(start, 6) && w.type !== 'RACE')
  const planned = thisWeek.filter((w) => w.status !== 'SKIPPED').reduce((s, w) => s + w.durationMin, 0)
  const done = thisWeek.filter((w) => w.status === 'DONE').reduce((s, w) => s + w.durationMin, 0)
  const upcoming = Array.from({ length: 6 }, (_, i) => addDays(today, i + 1))
    .map((date) => ({ date, list: workouts.filter((w) => w.date === date) }))
    .filter((day) => day.list.length > 0)
  const goal = next.find((r) => r.priority === 'A') ?? next[0]

  return (
    <>
      <header className="page-head">
        <p className="eyebrow">{capital(longDate(today))}</p>
        <h1>Aujourd'hui</h1>
        <button className="page-action" onClick={() => setAdding(true)} aria-haspopup="dialog"><Icon name="plus" /> Activité</button>
      </header>
      {adding && <AddActivity date={today} onClose={() => setAdding(false)} />}

      {goal ? (
        <section className="hero">
          <Link to="/courses" className="countdown">
            <span className="countdown-days">{daysBetween(today, goal.date) === 0 ? 'Jour J' : `J-${daysBetween(today, goal.date)}`}</span>
            <span>
              <strong>{goal.name}</strong>
              <span className="meta">{raceLabel(goal)}{week && ` · phase ${PHASES[week.phase].name.toLowerCase()}`}</span>
            </span>
          </Link>
          {planned > 0 && (
            <div className="week-progress">
              <div className="week-progress-head">
                <span className="eyebrow">Cette semaine</span>
                <span><strong>{minutes(done)}</strong> <span className="meta">sur {minutes(planned)}</span></span>
              </div>
              <div className="bar" role="progressbar" aria-label="Entraînement de la semaine fait" aria-valuemin={0} aria-valuemax={planned} aria-valuenow={done}>
                <i style={{ width: `${Math.min(100, (done / planned) * 100)}%` }} />
              </div>
              <ol className="week-dots" aria-hidden="true">
                {DAY_NAMES.map((name, i) => {
                  const date = addDays(start, i)
                  const list = workouts.filter((w) => w.date === date)
                  return (
                    <li key={date} className={date === today ? 'is-today' : ''}>
                      <span>{name.charAt(0)}</span>
                      <span className="dots">
                        {list.map((w) => <i key={w.id} className={`${sportClass(w.sport)} ${w.status.toLowerCase()}`} />)}
                      </span>
                    </li>
                  )
                })}
              </ol>
            </div>
          )}
        </section>
      ) : (
        <section className="empty">
          <h2>Aucune course à venir</h2>
          <p>Ajoute la date de ta prochaine course pour recevoir ton plan.</p>
          <Link className="button primary" to="/courses">Ajouter une course</Link>
        </section>
      )}

      {review?.review.message && (
        <section className="week-review" aria-labelledby="week-review-title">
          <h2 id="week-review-title" className="eyebrow">Bilan de la semaine passée</h2>
          <p>{review.review.message}</p>
          {review.coach && (
            <p className="coach-note">
              <Icon name="coach" /> <span>{review.coach.content}</span> <Link to="/coach">Ouvrir le chat</Link>
            </p>
          )}
        </section>
      )}

      {plan.form && (
        <Link to="/sante" className="form-link" aria-label="Ta forme : voir la rubrique Santé">
          <FormCard form={plan.form} compact />
        </Link>
      )}

      {goal && (
        <section>
          <h2>Ta séance du jour</h2>
          {todays.length > 0
            ? (
              <div className="stack">
                {todays.map((w) => (
                  <div key={w.id} className="stack">
                    <WorkoutRow workout={w} detailed />
                    {plan.advice[w.id] && <p className={adviceClass(plan.form, plan.advice[w.id])} role="note"><strong>Selon ta forme</strong> {plan.advice[w.id]}</p>}
                  </div>
                ))}
              </div>
            )
            : <p className="rest-day">Repos aujourd'hui. C'est pendant la récupération que tu progresses.</p>}
        </section>
      )}

      {upcoming.length > 0 && (
        <section>
          <h2>Les prochains jours</h2>
          <ol className="days">
            {upcoming.map((day) => (
              <li key={day.date}>
                <h3>{capital(longDate(day.date))}</h3>
                <div className="stack">{day.list.map((w) => <WorkoutRow key={w.id} workout={w} />)}</div>
              </li>
            ))}
          </ol>
        </section>
      )}
    </>
  )
}
