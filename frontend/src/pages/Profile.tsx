import { useCallback, useEffect, useState } from 'react'
import { api, type Profile as ProfileData, type Progress, type RaceResult } from '../api'
import { useApp } from '../context'
import { capital, clock, fullDate, km, minutes, parseClock, shortDate } from '../format'
import { fromProfile, toProfile } from '../profile'
import { Field, Form, Icon, useAction } from '../ui'
import { WatchSection } from './Watch'

const DISTANCES: [string, string][] = [['5000', '5 km'], ['10000', '10 km'], ['21097', 'Semi-marathon'], ['42195', 'Marathon'], ['', 'Autre']]
const NAMES: Record<string, string> = { 5000: '5 km', 10000: '10 km', 21097: 'Semi', 42195: 'Marathon' }

/** Profil sportif : niveau estimé, records, trophées, résultats de courses et données de la montre. */
export function ProfilePage() {
  const { me } = useApp()
  const [progress, setProgress] = useState<Progress | null>(null)
  const [failed, setFailed] = useState(false)
  const load = useCallback(() => api<Progress>('GET', '/progress').then(setProgress, () => setFailed(true)), [])
  useEffect(() => { void load() }, [load])

  return (
    <>
      <header className="page-head">
        <p className="eyebrow">{me.email}</p>
        <h1>Profil</h1>
      </header>
      {failed && <p className="error" role="alert">Impossible de charger ta progression. Recharge la page.</p>}
      {progress && (
        <>
          <Totals progress={progress} />
          <LevelCard progress={progress} />
          <Records progress={progress} />
          <Trophies progress={progress} />
          <Results progress={progress} onChange={load} />
        </>
      )}
      <WatchSection />
    </>
  )
}

function Totals({ progress: { totals } }: { progress: Progress }) {
  return (
    <dl className="facts">
      <div><dt>Séances faites</dt><dd>{totals.doneWorkouts}</dd></div>
      <div><dt>Temps d'entraînement</dt><dd>{minutes(totals.doneMinutes)}</dd></div>
      <div><dt>Courses saisies</dt><dd>{totals.results}</dd></div>
    </dl>
  )
}

function LevelCard({ progress: { level } }: { progress: Progress }) {
  const { reload } = useApp()
  const { busy, error, run } = useAction()
  const [done, setDone] = useState(false)
  if (!level) {
    return (
      <section className="panel">
        <h2>Ton niveau</h2>
        <p>Ajoute une course récente ci-dessous ou importe les fichiers de ta montre : ton niveau et tes temps possibles s'afficheront ici.</p>
      </section>
    )
  }
  const use = () => void run(async () => {
    const draft = fromProfile(await api<ProfileData>('GET', '/profile'))
    await api('PUT', '/profile', toProfile({ ...draft, refDistance: String(level.distanceM), refTime: clock(level.timeSec) }))
    await reload()
    setDone(true)
  })
  return (
    <section className="panel level">
      <h2>Ton niveau</h2>
      <p className="help">
        D'après ton meilleur effort des 12 derniers mois : {km(level.distanceM)} en {clock(level.timeSec)}{' '}
        ({shortDate(level.date)}{level.source === 'WATCH' ? ', montre' : ''}) · VDOT {level.vdot.toLocaleString('fr-FR')}
      </p>
      <dl className="facts">
        {Object.entries(level.predictions).map(([d, sec]) => (
          <div key={d}><dt>{NAMES[d]}</dt><dd>{clock(sec)}</dd></div>
        ))}
      </dl>
      {error && <p className="error" role="alert">{error}</p>}
      {done && <p className="success" role="status">Tes allures d'entraînement sont recalculées avec ce niveau.</p>}
      <div className="actions">
        <button className="primary" disabled={busy || done} onClick={use}>Utiliser ce niveau pour mes allures</button>
      </div>
    </section>
  )
}

function Records({ progress: { records } }: { progress: Progress }) {
  if (records.length === 0) return null
  const value = (r: Progress['records'][number]) =>
    r.kind === 'TIME' ? clock(r.value) : r.kind === 'DISTANCE' ? km(r.value) : `${r.value} W`
  return (
    <section>
      <h2>Meilleures performances</h2>
      <ul className="records">
        {records.map((r) => (
          <li key={r.label}>
            <span className="meta">{r.label}</span>
            <strong>{value(r)}</strong>
            <span className="meta">{shortDate(r.date)}{r.source === 'WATCH' ? ' · montre' : ''}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}

function Trophies({ progress: { trophies } }: { progress: Progress }) {
  const earned = trophies.filter((t) => t.earned).length
  return (
    <section>
      <h2>Trophées <span className="count">{earned}/{trophies.length}</span></h2>
      <ul className="trophies">
        {trophies.map((t) => (
          <li key={t.id} className={t.earned ? 'earned' : ''}>
            <Icon name="trophy" />
            <span>
              <strong>{t.title}</strong>
              <span className="meta">{t.description}</span>
              <span className="meta">
                {t.earned && t.date ? `Obtenu le ${shortDate(t.date)}` : t.earned ? 'Obtenu' : t.goal ? `${t.progress ?? 0} sur ${t.goal}` : 'À débloquer'}
              </span>
            </span>
            {!t.earned && t.goal != null && <progress max={t.goal} value={t.progress ?? 0} aria-label={`${t.title} : ${t.progress ?? 0} sur ${t.goal}`} />}
          </li>
        ))}
      </ul>
    </section>
  )
}

function Results({ progress, onChange }: { progress: Progress; onChange: () => Promise<void> }) {
  const { plan } = useApp()
  const [adding, setAdding] = useState(false)
  const [name, setName] = useState('')
  const [date, setDate] = useState('')
  const [preset, setPreset] = useState('10000')
  const [distance, setDistance] = useState('')
  const [time, setTime] = useState('')
  const { busy, error, run } = useAction()

  const submit = async () => {
    const seconds = parseClock(time)
    if (seconds === null) throw new Error('Temps : écris-le comme 49:30 ou 1:45:00.')
    const meters = preset ? Number(preset) : Math.round(Number(distance.replace(',', '.')) * 1000)
    if (!meters) throw new Error('Indique la distance en kilomètres.')
    await api<RaceResult>('POST', '/performances', { name: name.trim(), date, distanceM: meters, timeSec: seconds })
    setAdding(false)
    setName('')
    setTime('')
    await onChange()
  }

  return (
    <section className="panel">
      <h2>Mes courses</h2>
      <p className="help">Tes résultats en course à pied affinent l'estimation de ton niveau. Inutile si ta montre a déjà ces courses.</p>
      {progress.results.length > 0 && (
        <ul className="results">
          {progress.results.map((r) => (
            <li key={r.id}>
              <span>
                <strong>{r.name}</strong>
                <span className="meta">{capital(fullDate(r.date))} · {km(r.distanceM)}</span>
              </span>
              <strong className="time">{clock(r.timeSec)}</strong>
              <button className="ghost icon-button" disabled={busy} aria-label={`Supprimer ${r.name}`}
                onClick={() => void run(async () => { await api('DELETE', `/performances/${r.id}`); await onChange() })}>
                <Icon name="close" />
              </button>
            </li>
          ))}
        </ul>
      )}
      {error && <p className="error" role="alert">{error}</p>}
      {adding ? (
        <Form submit="Ajouter le résultat" label="Ajouter un résultat" onSubmit={submit}
          extra={<button type="button" onClick={() => setAdding(false)}>Annuler</button>}>
          <Field label="Nom de la course">
            {(id) => <input id={id} required maxLength={100} value={name} onChange={(e) => setName(e.target.value)} placeholder="10 km de Lyon" />}
          </Field>
          <Field label="Date">
            {(id) => <input id={id} type="date" required max={plan.today} value={date} onChange={(e) => setDate(e.target.value)} />}
          </Field>
          <Field label="Distance">
            {(id) => (
              <select id={id} value={preset} onChange={(e) => setPreset(e.target.value)}>
                {DISTANCES.map(([v, label]) => <option key={label} value={v}>{label}</option>)}
              </select>
            )}
          </Field>
          {!preset && (
            <Field label="Distance en km">
              {(id) => <input id={id} inputMode="decimal" required value={distance} onChange={(e) => setDistance(e.target.value)} placeholder="15" />}
            </Field>
          )}
          <Field label="Temps" help="Par exemple 49:30 ou 1:45:00.">
            {(id, help) => <input id={id} required aria-describedby={help} inputMode="numeric" value={time} onChange={(e) => setTime(e.target.value)} />}
          </Field>
        </Form>
      ) : (
        <div className="actions">
          <button onClick={() => setAdding(true)}><Icon name="plus" /> Ajouter une course passée</button>
        </div>
      )}
    </section>
  )
}
