import { useCallback, useEffect, useState } from 'react'
import { Navigate, NavLink, Outlet, Route, Routes, useLocation } from 'react-router'
import { api, ApiError, type Me, type Plan } from './api'
import { AppContext } from './context'
import { MODULES } from './modules'
import { Icon } from './ui'
import { Auth } from './pages/Auth'
import { Onboarding } from './pages/Onboarding'
import { WorkoutPage } from './pages/WorkoutPage'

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
  if (!me.hasProfile) return <Onboarding onDone={() => setMe({ ...me, hasProfile: true })} onLogout={() => setMe(null)} />
  if (!plan) return <Loading />

  return (
    <AppContext value={{ me, plan, reload: loadPlan, signedOut: () => setMe(null) }}>
      <Routes>
        <Route element={<Layout />}>
          {MODULES.map((m) => m.path === '/'
            ? <Route key={m.path} index element={m.element} />
            : <Route key={m.path} path={m.path.slice(1)} element={m.element} />)}
          <Route path="seance/:id" element={<WorkoutPage />} />
          <Route path="forme" element={<Navigate to="/profil" replace />} />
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
        <span className="brand">T<span>Trainer</span></span>
        {MODULES.map(({ path, label, icon }) => (
          <NavLink key={path} to={path} end={path === '/'} className={({ isActive }) =>
            isActive || (path === '/plan' && pathname.startsWith('/seance')) ? 'active' : ''}>
            <Icon name={icon} />
            <span>{label}</span>
          </NavLink>
        ))}
      </nav>
      <main className="page"><Outlet /></main>
    </div>
  )
}
