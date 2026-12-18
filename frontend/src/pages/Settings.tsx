import { useEffect, useState } from 'react'
import { api, type Profile, type ZoneRange, type Zones, type ZonesData } from '../api'
import { ZONE_NAMES } from '../builder'
import { clock, parseClock } from '../format'
import { useApp } from '../context'
import { type Draft, FixedSection, fromProfile, ReferencesSection, SessionsSection, SportsSection, TimeSection, toProfile } from '../profile'
import { applyTheme, currentTheme, type Theme, THEMES } from '../theme'
import { Link } from 'react-router'
import { Field, Form, Segmented, useAction } from '../ui'

export function Settings() {
  const { me, reload } = useApp()
  const [draft, setDraft] = useState<Draft | null>(null)
  const [saved, setSaved] = useState(false)
  const { error, run } = useAction()
  useEffect(() => void run(async () => setDraft(fromProfile(await api<Profile>('GET', '/profile')))), [])
  const set = (patch: Partial<Draft>) => {
    setSaved(false)
    setDraft((d) => d && { ...d, ...patch })
  }

  return (
    <>
      <header className="page-head">
        <p className="eyebrow">Ton compte et ton profil</p>
        <h1>Réglages</h1>
      </header>
      {me.admin && (
        <section className="panel">
          <h2>Administrateur</h2>
          <p className="help">Comptes, abonnements offerts. Ton compte n'a ni quota ni garde-fou bloquant.</p>
          <Link className="button" to="/admin">Ouvrir l'espace admin</Link>
        </section>
      )}
      <AppearanceSection />
      <CalendarSection />
      {error && <p className="error" role="alert">{error}</p>}
      {draft && (
        <Form label="Profil sportif" submit="Enregistrer et recalculer" onSubmit={async () => {
          await api('PUT', '/profile', toProfile(draft))
          await reload()
          setSaved(true)
        }} extra={saved && <span className="success" role="status">Profil enregistré, ton plan est à jour.</span>}>
          <section className="panel"><h2>Sports et niveau</h2><SportsSection draft={draft} set={set} /></section>
          <section className="panel"><h2>Temps disponible</h2><TimeSection draft={draft} set={set} /></section>
          <section className="panel"><h2>Séances par semaine</h2><SessionsSection draft={draft} set={set} /></section>
          <section className="panel"><h2>Activités fixes</h2><FixedSection draft={draft} set={set} /></section>
          <section className="panel"><h2>Repères</h2><ReferencesSection draft={draft} set={set} /></section>
          <p className="help">Enregistrer recalcule tes séances à venir. Celles déjà faites ne changent pas.</p>
        </Form>
      )}
      {draft && <ZonesSection />}
      <AccountSection />
    </>
  )
}

function AppearanceSection() {
  const [theme, setTheme] = useState<Theme>(currentTheme)
  return (
    <section className="panel">
      <h2>Apparence</h2>
      <Segmented label="Thème" value={theme} options={Object.entries(THEMES) as [Theme, string][]}
        onChange={(t) => { setTheme(t); applyTheme(t) }} />
    </section>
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
        <button className="ghost" disabled={busy} onClick={() => void run(async () => {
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
        {!deleting && <button className="ghost" onClick={() => setDeleting(true)}>Supprimer mon compte</button>}
      </div>
      {deleting && (
        <Form submit="Supprimer définitivement" label="Supprimer le compte" onSubmit={async () => {
          await api('POST', '/me/delete', { password })
          signedOut()
        }} extra={<button type="button" onClick={() => setDeleting(false)}>Garder mon compte</button>}>
          <p>Ton profil, tes courses, tes séances et tes activités importées seront effacés. C'est irréversible.</p>
          <Field label="Mot de passe">
            {(id) => <input id={id} type="password" required autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />}
          </Field>
        </Form>
      )}
    </section>
  )
}

type ZoneKey = keyof Zones
const MEASURES: [ZoneKey, string][] = [['run', 'Course'], ['bike', 'Vélo'], ['swim', 'Natation'], ['hr', 'Fréquence cardiaque']]
const UNITS: Record<ZoneKey, string> = { run: 'min:s /km', bike: 'watts', swim: 'min:s /100 m', hr: 'bpm' }
const isPace = (key: ZoneKey) => key === 'run' || key === 'swim'
const show = (key: ZoneKey, v: number) => (isPace(key) ? clock(v) : String(v))

/** Tes zones Z1 à Z5 par mesure ; sans réglage, elles se calculent depuis tes repères (course de référence, FTP, CSS, FC max). */
function ZonesSection() {
  const [data, setData] = useState<ZonesData | null>(null)
  const [measure, setMeasure] = useState<ZoneKey>('run')
  const [values, setValues] = useState<Record<ZoneKey, string[][]> | null>(null)
  const [own, setOwn] = useState<Record<ZoneKey, boolean>>({ run: false, bike: false, swim: false, hr: false })
  const [saved, setSaved] = useState(false)
  const fill = (d: ZonesData, key: ZoneKey) => (d.custom?.[key] ?? d.computed[key])?.map((r) => [show(key, r.low), show(key, r.high)])
    ?? Array.from({ length: 5 }, () => ['', ''])
  const load = (d: ZonesData) => {
    setData(d)
    setValues({ run: fill(d, 'run'), bike: fill(d, 'bike'), swim: fill(d, 'swim'), hr: fill(d, 'hr') })
    setOwn({ run: !!d.custom?.run, bike: !!d.custom?.bike, swim: !!d.custom?.swim, hr: !!d.custom?.hr })
  }
  useEffect(() => { api<ZonesData>('GET', '/zones').then(load, () => setData(null)) }, [])
  if (!data || !values) return null
  const edit = (row: number, col: number, text: string) => {
    setSaved(false)
    setOwn({ ...own, [measure]: true })
    setValues({ ...values, [measure]: values[measure].map((r, i) => (i === row ? r.map((c, j) => (j === col ? text : c)) : r)) })
  }
  const parse = (key: ZoneKey): ZoneRange[] => values[key].map((r, i) => {
    const [low, high] = r.map((t) => (isPace(key) ? parseClock(t) : /^\d+$/.test(t.trim()) ? Number(t) : null))
    if (low === null || high === null) throw new Error(`${MEASURES.find(([k]) => k === key)![1]}, Z${i + 1} : écris les deux bornes (${UNITS[key]}).`)
    return { low: Math.min(low, high), high: Math.max(low, high) }
  })
  const auto = !own[measure]
  return (
    <section className="panel">
      <h2>Mes zones</h2>
      <p className="help">Elles fixent les allures, watts et fréquences cardiaques de tes séances. Sans réglage, elles se calculent depuis tes repères.</p>
      <Form label="Mes zones" submit="Enregistrer mes zones" onSubmit={async () => {
        const body = Object.fromEntries(MEASURES.map(([k]) => [k, own[k] ? parse(k) : null]))
        load(await api<ZonesData>('PUT', '/zones', body))
        setSaved(true)
      }} extra={saved && <span className="success" role="status">Zones enregistrées, ton plan est à jour.</span>}>
        <Segmented label="Mesure" value={measure} options={MEASURES} onChange={setMeasure} />
        <p className="meta">{auto ? (data.computed[measure] ? 'Calculées depuis tes repères.' : 'Pas de repère : remplis-les toi-même.') : 'Réglées par toi.'} En {UNITS[measure]}.</p>
        <table className="zones-table">
          <thead>
            <tr><th scope="col">Zone</th><th scope="col">{isPace(measure) ? 'La plus rapide' : 'Minimum'}</th><th scope="col">{isPace(measure) ? 'La plus lente' : 'Maximum'}</th></tr>
          </thead>
          <tbody>
            {values[measure].map((r, i) => {
              const z = `Z${i + 1}` as keyof typeof ZONE_NAMES
              return (
                <tr key={z}>
                  <th scope="row">{z}<span>{ZONE_NAMES[z]}</span></th>
                  {r.map((v, j) => (
                    <td key={j}>
                      <input aria-label={`${z} : ${j === 0 ? (isPace(measure) ? 'allure la plus rapide' : 'minimum') : (isPace(measure) ? 'allure la plus lente' : 'maximum')}`}
                        inputMode={isPace(measure) ? 'text' : 'numeric'} value={v} placeholder={isPace(measure) ? '4:30' : ''}
                        onChange={(e) => edit(i, j, e.target.value)} />
                    </td>
                  ))}
                </tr>
              )
            })}
          </tbody>
        </table>
        {!auto && (
          <button type="button" className="ghost" onClick={() => {
            setSaved(false)
            setOwn({ ...own, [measure]: false })
            setValues({ ...values, [measure]: fill({ custom: null, computed: data.computed }, measure) })
          }}>Revenir au calcul automatique</button>
        )}
      </Form>
    </section>
  )
}
