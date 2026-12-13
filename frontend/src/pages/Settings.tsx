import { useEffect, useState } from 'react'
import { api, type Level, type Profile } from '../api'
import { useApp } from '../context'
import { clock, DAY_NAMES, DAYS, LEVELS } from '../format'
import { Field, Form, readClock, useAction } from '../ui'

export function Welcome({ onDone, onLogout }: { onDone: () => void; onLogout: () => void }) {
  const { run } = useAction()
  return (
    <main className="page narrow">
      <h1>Parle-nous de ton entraînement</h1>
      <p>Ces réponses fixent ton point de départ. Tu pourras les changer dans les réglages.</p>
      <ProfileForm submit="Continuer" onSaved={async () => onDone()} />
      <button className="link" onClick={() => void run(async () => {
        await api('POST', '/auth/logout')
        onLogout()
      })}>Se déconnecter</button>
    </main>
  )
}

export function Settings() {
  const { reload } = useApp()
  const [profile, setProfile] = useState<Profile | null>(null)
  const [saved, setSaved] = useState(false)
  const { error, run } = useAction()
  useEffect(() => void run(async () => setProfile(await api<Profile>('GET', '/profile'))), [])

  return (
    <>
      <h1>Réglages</h1>
      <CalendarSection />
      <section className="panel">
        <h2>Profil sportif</h2>
        <p>Enregistrer recalcule tes séances à venir. Celles déjà faites ne changent pas.</p>
        {error && <p className="error" role="alert">{error}</p>}
        {profile && <ProfileForm profile={profile} submit="Enregistrer et recalculer" onSaved={async () => {
          await reload()
          setSaved(true)
        }} />}
        {saved && <p className="success" role="status">Profil enregistré, ton plan est à jour.</p>}
      </section>
      <AccountSection />
    </>
  )
}

function ProfileForm({ profile, submit, onSaved }: { profile?: Profile; submit: string; onSaved: () => Promise<void> }) {
  const [level, setLevel] = useState<Level>(profile?.level ?? 'BEGINNER')
  const [weekly, setWeekly] = useState(profile ? String(profile.weeklyMinutes / 60) : '')
  const [max, setMax] = useState(profile ? String(profile.maxWeeklyMinutes / 60) : '')
  const [days, setDays] = useState<string[]>(profile?.days ?? ['TUESDAY', 'THURSDAY', 'SUNDAY'])
  const [longDay, setLongDay] = useState(profile?.longDay ?? 'SUNDAY')
  const [refDistance, setRefDistance] = useState(profile?.refDistanceM ? String(profile.refDistanceM) : '')
  const [refTime, setRefTime] = useState(profile?.refTimeSec ? clock(profile.refTimeSec) : '')
  const [ftp, setFtp] = useState(profile?.ftp ? String(profile.ftp) : '')
  const [css, setCss] = useState(profile?.cssSec ? clock(profile.cssSec) : '')
  const [maxHr, setMaxHr] = useState(profile?.maxHr ? String(profile.maxHr) : '')

  const toggle = (day: string) => {
    const next = days.includes(day) ? days.filter((d) => d !== day) : DAYS.filter((d) => d === day || days.includes(d))
    setDays(next)
    if (next.length > 0 && !next.includes(longDay)) setLongDay(next.at(-1)!)
  }

  async function save() {
    if (days.length === 0) throw new Error("Choisis au moins un jour d'entraînement.")
    if (Boolean(refDistance) !== Boolean(refTime.trim())) throw new Error('Indique à la fois la distance et le temps de ta course récente.')
    await api('PUT', '/profile', {
      level, days, longDay,
      weeklyMinutes: Math.round(Number(weekly) * 60),
      maxWeeklyMinutes: Math.round(Number(max) * 60),
      refDistanceM: refDistance ? Number(refDistance) : null,
      refTimeSec: readClock(refTime, 'Course récente', '49:30 ou 3:45:00'),
      ftp: ftp ? Number(ftp) : null,
      cssSec: readClock(css, 'Allure CSS', '1:55'),
      maxHr: maxHr ? Number(maxHr) : null,
    } satisfies Profile)
    await onSaved()
  }

  return (
    <Form submit={submit} onSubmit={save}>
      <Field label="Niveau">
        {(id) => (
          <select id={id} value={level} onChange={(e) => setLevel(e.target.value as Level)}>
            {Object.entries(LEVELS).map(([v, l]) => <option key={v} value={v}>{l}</option>)}
          </select>
        )}
      </Field>
      <div className="row">
        <Field label="Heures par semaine en ce moment" help="Ta moyenne du dernier mois, tous sports d'endurance confondus.">
          {(id, help) => <input id={id} type="number" required min={0.5} max={30} step={0.25} aria-describedby={help} value={weekly} onChange={(e) => setWeekly(e.target.value)} />}
        </Field>
        <Field label="Heures maximum par semaine" help="Le plan ne cherchera jamais à dépasser ce temps.">
          {(id, help) => <input id={id} type="number" required min={0.5} max={30} step={0.25} aria-describedby={help} value={max} onChange={(e) => setMax(e.target.value)} />}
        </Field>
      </div>
      <fieldset>
        <legend>Jours d'entraînement</legend>
        <div className="day-picker">
          {DAYS.map((day, i) => (
            <label key={day}>
              <input type="checkbox" checked={days.includes(day)} onChange={() => toggle(day)} />
              <span>{DAY_NAMES[i].slice(0, 3)}</span>
            </label>
          ))}
        </div>
      </fieldset>
      <Field label="Jour de la séance longue">
        {(id) => (
          <select id={id} value={longDay} onChange={(e) => setLongDay(e.target.value)}>
            {DAYS.filter((d) => days.includes(d)).map((d) => <option key={d} value={d}>{DAY_NAMES[DAYS.indexOf(d)]}</option>)}
          </select>
        )}
      </Field>

      <h3>Tes repères (facultatif)</h3>
      <p>Ils servent à calculer tes allures et puissances. Sans eux, les séances se règlent au ressenti.</p>
      <div className="row">
        <Field label="Course récente">
          {(id) => (
            <select id={id} value={refDistance} onChange={(e) => setRefDistance(e.target.value)}>
              <option value="">Aucune</option>
              <option value="5000">5 km</option>
              <option value="10000">10 km</option>
              <option value="21097">Semi-marathon</option>
              <option value="42195">Marathon</option>
            </select>
          )}
        </Field>
        <Field label="Temps sur cette course" help="Par exemple 49:30 ou 1:52:00.">
          {(id, help) => <input id={id} autoComplete="off" aria-describedby={help} value={refTime} onChange={(e) => setRefTime(e.target.value)} />}
        </Field>
      </div>
      <div className="row">
        <Field label="FC max (bpm)">
          {(id) => <input id={id} type="number" min={120} max={230} value={maxHr} onChange={(e) => setMaxHr(e.target.value)} />}
        </Field>
        <Field label="FTP vélo (watts)" help="La puissance que tu tiens environ une heure.">
          {(id, help) => <input id={id} type="number" min={60} max={500} aria-describedby={help} value={ftp} onChange={(e) => setFtp(e.target.value)} />}
        </Field>
        <Field label="Allure CSS en natation" help="Ton allure au seuil aux 100 m, par exemple 1:55.">
          {(id, help) => <input id={id} autoComplete="off" aria-describedby={help} value={css} onChange={(e) => setCss(e.target.value)} />}
        </Field>
      </div>
    </Form>
  )
}

function CalendarSection() {
  const [url, setUrl] = useState('')
  const [notice, setNotice] = useState('')
  const { busy, error, run } = useAction()
  const load = async (method: string, path: string) => setUrl(location.origin + (await api<{ path: string }>(method, path)).path)
  useEffect(() => void run(() => load('GET', '/calendar')), [])

  return (
    <section className="panel">
      <h2>Calendrier</h2>
      <p>Abonne ton calendrier à ce lien : tes séances s'y mettent à jour toutes seules. Google Agenda peut prendre quelques heures.</p>
      <Field label="Lien d'abonnement" help="Ce lien est secret : toute personne qui l'a peut voir tes séances.">
        {(id, help) => <input id={id} readOnly value={url} aria-describedby={help} onFocus={(e) => e.target.select()} />}
      </Field>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="actions">
        <button className="primary" disabled={!url} onClick={() => void run(async () => {
          try {
            await navigator.clipboard.writeText(url)
          } catch {
            throw new Error('La copie a échoué. Sélectionne le lien et copie-le à la main.')
          }
          setNotice('Lien copié.')
        })}>Copier le lien</button>
        <a className="button" href={url.replace(/^https?:/, 'webcal:')}>Ouvrir dans mon calendrier</a>
        <a className="button" href="/api/calendar/download" download>Télécharger le fichier .ics</a>
        <button disabled={busy} onClick={() => void run(async () => {
          await load('POST', '/calendar/rotate')
          setNotice("Nouveau lien créé. L'ancien ne fonctionne plus : abonne-toi de nouveau.")
        })}>Changer le lien</button>
      </div>
      {notice && <p className="success" role="status">{notice}</p>}
    </section>
  )
}

function AccountSection() {
  const { me, signedOut } = useApp()
  const { busy, error, run } = useAction()
  const [deleting, setDeleting] = useState(false)
  const [password, setPassword] = useState('')
  return (
    <section className="panel">
      <h2>Compte</h2>
      <p>Connecté avec {me.email}.</p>
      {error && <p className="error" role="alert">{error}</p>}
      <div className="actions">
        <button disabled={busy} onClick={() => void run(async () => {
          await api('POST', '/auth/logout')
          signedOut()
        })}>Se déconnecter</button>
        <a className="button" href="/api/me/export" download>Exporter mes données</a>
        {!deleting && <button onClick={() => setDeleting(true)}>Supprimer mon compte</button>}
      </div>
      {deleting && (
        <Form submit="Supprimer définitivement" label="Supprimer le compte" onSubmit={async () => {
          await api('POST', '/me/delete', { password })
          signedOut()
        }} extra={<button type="button" onClick={() => setDeleting(false)}>Garder mon compte</button>}>
          <p>Ton profil, tes courses et tes séances seront effacés. C'est irréversible.</p>
          <Field label="Mot de passe">
            {(id) => <input id={id} type="password" required autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />}
          </Field>
        </Form>
      )}
    </section>
  )
}
