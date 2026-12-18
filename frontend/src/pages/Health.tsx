import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { api, type Health as HealthData, type PainArea } from '../api'
import { useApp } from '../context'
import { shortDate } from '../format'
import { FormCard, PAIN_AREAS, PAINS } from '../health'

/** Santé : la forme du moment et le suivi des douleurs notées après les séances. */
export function Health() {
  const { plan } = useApp()
  const [health, setHealth] = useState<HealthData | null>(null)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => {
    api<HealthData>('GET', '/health').then(setHealth, (e: Error) => setError(e.message))
  }, [plan])
  if (error) return <p className="error" role="alert">{error}</p>
  if (!health) return <p className="meta">Chargement…</p>
  const areas = Object.entries(health.pains.reduce<Record<string, number>>((count, p) => {
    count[p.area] = (count[p.area] ?? 0) + 1
    return count
  }, {})).sort((a, b) => b[1] - a[1]) as [PainArea, number][]
  return (
    <>
      <header className="page-head">
        <h1>Santé</h1>
        <p className="meta">Calculée sans IA depuis tes séances faites et ton ressenti.</p>
      </header>

      <FormCard form={health.form} />

      {health.pain !== null && health.pain > 0 && health.painArea && (
        <p className={`advice ${health.pain >= 4 ? 'warn' : ''}`} role="note">
          <strong>Douleur récente</strong> {PAIN_AREAS[health.painArea]}, {health.pain}/10 ({PAINS(health.pain).toLowerCase()}).
          {health.pain >= 7 ? ' Repos tant qu\'elle dure ; si elle persiste plus de 3 jours, consulte un professionnel de santé.'
            : health.pain >= 4 ? ' Séances faciles seulement en attendant qu\'elle passe.' : ' Surveille-la.'}
        </p>
      )}

      <section className="panel">
        <h2>Tes douleurs (90 derniers jours)</h2>
        {health.pains.length === 0 ? (
          <p className="meta">Aucune douleur notée. Après chaque séance, ton ressenti te demande si quelque chose fait mal.</p>
        ) : (
          <>
            <ul className="chips-row" aria-label="Zones touchées">
              {areas.map(([area, n]) => <li key={area} className="chip">{PAIN_AREAS[area]} × {n}</li>)}
            </ul>
            {areas[0][1] >= 3 && (
              <p className="advice warn" role="note">
                <strong>À surveiller</strong> {PAIN_AREAS[areas[0][0]]} : {areas[0][1]} fois en 90 jours. Une douleur qui revient mérite l'avis d'un professionnel de santé.
              </p>
            )}
            <ol className="pain-list">
              {health.pains.map((p) => (
                <li key={p.workoutId}>
                  <span className={`pain-level pain-${p.pain >= 7 ? 'high' : p.pain >= 4 ? 'mid' : 'low'}`}>{p.pain}</span>
                  <div>
                    <strong>{PAIN_AREAS[p.area]}</strong> · {shortDate(p.date)}
                    <Link to={`/seance/${p.workoutId}`} className="meta"> {p.title}</Link>
                    {p.note && <p className="meta">{p.note}</p>}
                  </div>
                </li>
              ))}
            </ol>
          </>
        )}
      </section>

      <section className="panel">
        <h2>Comment c'est calculé</h2>
        <ul className="meta">
          <li>Charge d'une séance = minutes × effort ressenti (1 à 10). Sans note, l'effort est estimé d'après le type de séance ou ta fréquence cardiaque.</li>
          <li>Ta forme compare ta charge des 7 derniers jours à ton habitude des 6 dernières semaines : au-delà de +30 %, le risque de blessure grimpe.</li>
          <li>La récupération dépend de la charge de tes dernières séances. Une douleur passe avant tout : le conseil du jour s'adapte.</li>
        </ul>
      </section>
    </>
  )
}
