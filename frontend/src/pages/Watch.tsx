import { useEffect, useState } from 'react'
import { api, type ActivitySummary, type Analysis, type Profile, type Sport } from '../api'
import { useApp } from '../context'
import { capital, km, longDate, minutes, shortDate, SPORTS } from '../format'
import { fromProfile, toProfile } from '../profile'
import { Icon, sportClass, useAction } from '../ui'
import { AnalysisStats, fromAnalysis, useAnalysis, WatchImport } from '../watch'

const CHART: Sport[] = ['SWIM', 'BIKE', 'RUN', 'STRENGTH', 'OTHER']

export function WatchSection() {
  const { reload } = useApp()
  const [analysis, setAnalysis] = useAnalysis()
  const [list, setList] = useState<ActivitySummary[]>([])
  const [notice, setNotice] = useState<string | null>(null)
  const [confirming, setConfirming] = useState(false)
  const { busy, error, run } = useAction()

  useEffect(() => {
    api<ActivitySummary[]>('GET', '/activities').then(setList, () => setList([]))
  }, [analysis])

  const apply = () => void run(async () => {
    const draft = fromProfile(await api<Profile>('GET', '/profile'))
    await api('PUT', '/profile', toProfile({ ...draft, ...fromAnalysis(analysis!, draft) }))
    await reload()
    setNotice('Profil mis à jour : tes séances à venir utilisent maintenant ces valeurs.')
  })

  const empty = !analysis || list.length === 0
  return (
    <>

      {!empty && (
        <section className="panel">
          <h2>Ta forme actuelle</h2>
          <p className="help">Calculée sur tes {analysis.analysedDays} derniers jours ({analysis.activityCount} activités).</p>
          <AnalysisStats analysis={analysis} />
          <Volume analysis={analysis} />
          {error && <p className="error" role="alert">{error}</p>}
          {notice && <p className="success" role="status">{notice}</p>}
          <div className="actions">
            <button className="primary" disabled={busy} onClick={apply}>Mettre à jour mon profil</button>
          </div>
        </section>
      )}

      <section className="panel">
        <h2>{empty ? 'Importe tes activités' : 'Ajouter des activités'}</h2>
        {empty && <p>Dépose les fichiers de ta montre pour connaître tes allures, ta puissance et ton volume réels.</p>}
        <WatchImport onAnalysis={setAnalysis} />
      </section>

      {list.length > 0 && (
        <section>
          <h2>Dernières activités de la montre</h2>
          <ul className="activities">
            {list.slice(0, 30).map((a) => (
              <li key={a.id} className={sportClass(a.sport)}>
                <span className="sport-badge"><Icon name={a.sport} /></span>
                <span className="workout-text">
                  <strong>{capital(longDate(a.startTime.slice(0, 10)))}</strong>
                  <span className="meta">
                    {SPORTS[a.sport]} · {minutes(Math.round(a.durationSec / 60))}
                    {a.distanceM ? ` · ${km(a.distanceM)}` : ''}{a.avgHr ? ` · ${a.avgHr} bpm` : ''}{a.avgPower ? ` · ${a.avgPower} W` : ''}
                  </span>
                </span>
              </li>
            ))}
          </ul>
          <div className="actions">
            {confirming ? (
              <>
                <span>Supprimer les {list.length} activités importées ? Ton plan ne change pas.</span>
                <button className="danger" onClick={() => void run(async () => {
                  await api('DELETE', '/activities')
                  setConfirming(false)
                  setAnalysis(await api<Analysis>('GET', '/activities/analysis'))
                })}>Supprimer</button>
                <button onClick={() => setConfirming(false)}>Garder</button>
              </>
            ) : <button className="ghost" onClick={() => setConfirming(true)}>Supprimer mes activités importées</button>}
          </div>
        </section>
      )}
    </>
  )
}

/** Volume des 12 dernières semaines, empilé par sport. */
function Volume({ analysis }: { analysis: Analysis }) {
  const totals = analysis.weeks.map((w) => CHART.reduce((sum, s) => sum + (w.minutes[s] ?? 0), 0))
  const max = Math.max(...totals, 60)
  const used = CHART.filter((s) => analysis.weeks.some((w) => (w.minutes[s] ?? 0) > 0))
  return (
    <figure className="volume">
      <figcaption>Volume par semaine</figcaption>
      <div className="volume-bars">
        {analysis.weeks.map((w, i) => (
          <div key={w.start} className="volume-week" title={`Semaine du ${shortDate(w.start)} : ${minutes(totals[i])}`}>
            <div className="volume-stack" style={{ height: `${(totals[i] / max) * 100}%` }}>
              {CHART.map((s) => (w.minutes[s] ?? 0) > 0 && (
                <i key={s} className={sportClass(s)} style={{ flexGrow: w.minutes[s] }} />
              ))}
            </div>
            <span>{shortDate(w.start).replace('.', '')}</span>
          </div>
        ))}
      </div>
      <ul className="legend">
        {used.map((s) => <li key={s} className={sportClass(s)}><i />{SPORTS[s]}</li>)}
      </ul>
      <table className="sr-only">
        <caption>Minutes par semaine</caption>
        <tbody>
          {analysis.weeks.map((w, i) => <tr key={w.start}><th>{shortDate(w.start)}</th><td>{minutes(totals[i])}</td></tr>)}
        </tbody>
      </table>
    </figure>
  )
}
