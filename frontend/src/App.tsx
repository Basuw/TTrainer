import { useCallback, useEffect, useState } from 'react'
import { Navigate, NavLink, Outlet, Route, Routes, useLocation } from 'react-router'
import { api, ApiError, type Me, type Plan } from './api'
import { AppContext } from './context'
import { Icon, type IconName } from './ui'
import { Auth } from './pages/Auth'
import { PlanPage } from './pages/PlanPage'
import { Races } from './pages/Races'
import { Settings, Welcome } from './pages/Settings'
import { Today } from './pages/Today'
import { WorkoutPage } from './pages/WorkoutPage'

const TABS: [string, string, IconName][] = [
  ['/', "Aujourd'hui", 'today'],
  ['/plan', 'Plan', 'plan'],
  ['/courses', 'Courses', 'flag'],
  ['/reglages', 'Réglages', 'settings'],
]

export function App() {
  const [me, setMe] = useState<Me | null | undefined>(undefined)
  const [plan, setPlan] = useState<Plan | null>(null)
  const [error, setError] = useState<string | null>(null)

  const loadPlan = useCallback(async () => {
    try {
      setPlan(await api<Plan>('GET', '/plan'))
      setError(null)
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) setMe(null)
      else setError((e as Error).message)
    }
  }, [])

  const loadMe = useCallback(async () => {
    setError(null)
    try {
      setMe(await api<Me>('GET', '/me'))
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) setMe(null)
      else setError((e as Error).message)
    }
  }, [])

  useEffect(() => void loadMe(), [loadMe])

  useEffect(() => {
    if (me?.hasProfile) void loadPlan()
    if (!me) setPlan(null)
  }, [me, loadPlan])

  // Au retour sur l'app, le jour ou le plan ont pu changer sur un autre appareil.
  useEffect(() => {
    const refresh = () => {
      if (document.visibilityState === 'visible' && me?.hasProfile) void loadPlan()
    }
    document.addEventListener('visibilitychange', refresh)
    return () => document.removeEventListener('visibilitychange', refresh)
  }, [me, loadPlan])

  if (error && (me === undefined || (me?.hasProfile && !plan))) {
    return (
      <main className="center">
        <p role="alert">{error}</p>
        <button className="primary" onClick={() => void (me ? loadPlan() : loadMe())}>Réessayer</button>
      </main>
    )
  }
  if (me === undefined) return <Loading />
  if (me === null) return <Auth onDone={setMe} />
  if (!me.hasProfile) return <Welcome onDone={() => setMe({ ...me, hasProfile: true })} onLogout={() => setMe(null)} />
  if (!plan) return <Loading />

  return (
    <AppContext value={{ me, plan, reload: loadPlan, signedOut: () => setMe(null) }}>
      <Routes>
        <Route element={<Layout />}>
          <Route index element={<Today />} />
          <Route path="plan" element={<PlanPage />} />
          <Route path="seance/:id" element={<WorkoutPage />} />
          <Route path="courses" element={<Races />} />
          <Route path="reglages" element={<Settings />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </AppContext>
  )
}

function Loading() {
  return <main className="center" aria-busy="true"><p>Chargement…</p></main>
}

function Layout() {
  const { pathname } = useLocation()
  useEffect(() => {
    // Accolades nécessaires : scrollTo renvoie une promesse dans les navigateurs récents, et React la prendrait pour un nettoyage.
    window.scrollTo(0, 0)
  }, [pathname])
  return (
    <div className="shell">
      <nav className="tabs" aria-label="Navigation principale">
        <span className="brand">TTrainer</span>
        {TABS.map(([to, label, icon]) => (
          <NavLink key={to} to={to} end={to === '/'} className={({ isActive }) =>
            isActive || (to === '/plan' && pathname.startsWith('/seance')) ? 'active' : ''}>
            <Icon name={icon} />
            <span>{label}</span>
          </NavLink>
        ))}
      </nav>
      <main className="page"><Outlet /></main>
    </div>
  )
}
