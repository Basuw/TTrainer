import type { ReactElement } from 'react'
import type { IconName } from './ui'
import { Coach } from './pages/Coach'
import { PlanPage } from './pages/PlanPage'
import { ProfilePage } from './pages/Profile'
import { Races } from './pages/Races'
import { Settings } from './pages/Settings'
import { Today } from './pages/Today'
import { Health } from './pages/Health'

/** Les rubriques de l'app. Une nouvelle rubrique (nutrition, sommeil…) s'ajoute ici : elle apparaît dans le menu et les routes. */
export const MODULES: { path: string; label: string; icon: IconName; element: ReactElement }[] = [
  { path: '/', label: "Aujourd'hui", icon: 'today', element: <Today /> },
  { path: '/plan', label: 'Plan', icon: 'plan', element: <PlanPage /> },
  { path: '/coach', label: 'Coach', icon: 'coach', element: <Coach /> },
  { path: '/sante', label: 'Santé', icon: 'heart', element: <Health /> },
  { path: '/courses', label: 'Courses', icon: 'flag', element: <Races /> },
  { path: '/profil', label: 'Profil', icon: 'user', element: <ProfilePage /> },
  { path: '/reglages', label: 'Réglages', icon: 'settings', element: <Settings /> },
]
