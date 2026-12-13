import { Link } from 'react-router'
import { useApp } from '../context'
import { addDays, capital, daysBetween, longDate, PHASES, monday, raceLabel } from '../format'
import { WorkoutRow } from '../ui'

export function Today() {
  const { plan } = useApp()
  const { today, races, workouts, weeks } = plan
  const todays = workouts.filter((w) => w.date === today)
  const next = races.filter((r) => r.date >= today)
  const week = weeks.find((w) => w.start === monday(today))
  const upcoming = Array.from({ length: 6 }, (_, i) => addDays(today, i + 1))
    .map((date) => ({ date, list: workouts.filter((w) => w.date === date) }))
    .filter((day) => day.list.length > 0)
  const goal = next.find((r) => r.priority === 'A') ?? next[0]

  return (
    <>
      <h1>{capital(longDate(today))}</h1>
      {goal && (
        <Link to="/courses" className="countdown">
          <span className="countdown-days">{daysBetween(today, goal.date) === 0 ? 'Jour J' : `J-${daysBetween(today, goal.date)}`}</span>
          <span>
            <strong>{goal.name}</strong>
            <span className="meta">{raceLabel(goal)}{week && `, phase ${PHASES[week.phase].name.toLowerCase()}`}</span>
          </span>
        </Link>
      )}

      {!goal && (
        <section className="empty">
          <h2>Aucune course à venir</h2>
          <p>Ajoute la date de ta prochaine course pour recevoir ton plan.</p>
          <Link className="button primary" to="/courses">Ajouter une course</Link>
        </section>
      )}

      {goal && (
        <section>
          <h2>Ta séance du jour</h2>
          {todays.length > 0
            ? <div className="stack">{todays.map((w) => <WorkoutRow key={w.id} workout={w} detailed />)}</div>
            : <p className="rest">Repos aujourd'hui. Dors bien : c'est là que tu progresses.</p>}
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
