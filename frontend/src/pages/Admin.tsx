import { useEffect, useState } from 'react'
import { api } from '../api'
import { addDays } from '../format'
import { useAction } from '../ui'

interface Account {
  id: number
  email: string
  createdAt: string
  subscribedUntil: string | null
  subscribed: boolean
  admin: boolean
}

const dateFr = new Intl.DateTimeFormat('fr-FR', { timeZone: 'UTC', day: 'numeric', month: 'long', year: 'numeric' })
const fr = (date: string) => dateFr.format(new Date(date + 'T00:00:00Z'))

/** Espace administrateur : les comptes et leur abonnement. Visible seulement pour ADMIN_EMAIL (le serveur le vérifie aussi). */
export function Admin() {
  const [accounts, setAccounts] = useState<Account[] | null>(null)
  const [query, setQuery] = useState('')
  const { error, run } = useAction()
  useEffect(() => void run(async () => setAccounts(await api<Account[]>('GET', '/admin/users'))), [])

  const replace = (a: Account) => setAccounts((list) => list && list.map((x) => (x.id === a.id ? a : x)))
  const shown = (accounts ?? []).filter((a) => a.email.includes(query.trim().toLowerCase()))
  const subscribers = (accounts ?? []).filter((a) => a.subscribed && !a.admin).length

  return (
    <>
      <header className="page-head">
        <p className="eyebrow">Administrateur</p>
        <h1>Admin</h1>
      </header>
      <section className="panel">
        <h2>Comptes et abonnements</h2>
        <p className="help">
          L'abonnement ouvre le coach IA jusqu'à la date choisie, incluse. Ton compte admin l'a d'office, sans quota de messages.
        </p>
        <label htmlFor="admin-search">Chercher une adresse</label>
        <input id="admin-search" type="search" value={query} onChange={(e) => setQuery(e.target.value)} placeholder="nom@exemple.fr" />
        {error && <p className="error" role="alert">{error}</p>}
        {accounts === null ? <p className="loading">Chargement…</p> : (
          <>
            <p className="meta" role="status">{accounts.length} compte{accounts.length > 1 ? 's' : ''}, dont {subscribers} abonné{subscribers > 1 ? 's' : ''}.</p>
            <ul className="admin-accounts">
              {shown.map((a) => <AccountRow key={a.id} account={a} onChange={replace} />)}
            </ul>
          </>
        )}
      </section>
    </>
  )
}

function AccountRow({ account, onChange }: { account: Account; onChange: (a: Account) => void }) {
  const today = new Date().toISOString().slice(0, 10)
  const [until, setUntil] = useState(account.subscribedUntil ?? addDays(today, 365))
  const { busy, error, run } = useAction()
  const save = (value: string | null) => void run(async () => {
    onChange(await api<Account>('PUT', `/admin/users/${account.id}/subscription`, { until: value }))
  })
  const id = `until-${account.id}`

  return (
    <li>
      <div>
        <strong>{account.email}</strong>
        <span className="meta">
          {account.admin ? 'Administrateur' : account.subscribed ? `Abonné jusqu'au ${fr(account.subscribedUntil!)}`
            : account.subscribedUntil ? `Abonnement terminé le ${fr(account.subscribedUntil)}` : 'Sans abonnement'}
        </span>
      </div>
      {!account.admin && (
        <div className="admin-actions">
          <label className="sr-only" htmlFor={id}>Fin de l'abonnement de {account.email}</label>
          <input id={id} type="date" min={today} value={until} onChange={(e) => setUntil(e.target.value)} />
          <button className="primary" disabled={busy || !until} onClick={() => save(until)}>
            {account.subscribed ? 'Modifier' : 'Offrir'}
          </button>
          {account.subscribedUntil && <button className="ghost" disabled={busy} onClick={() => save(null)}>Retirer</button>}
        </div>
      )}
      {error && <p className="error" role="alert">{error}</p>}
    </li>
  )
}
