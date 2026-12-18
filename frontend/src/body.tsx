import type { KeyboardEvent } from 'react'
import type { Muscle, PainArea } from './api'

export const MUSCLES: Record<Muscle, string> = {
  chest: 'Pectoraux', shoulders: 'Épaules', biceps: 'Biceps', triceps: 'Triceps', forearms: 'Avant-bras',
  abs: 'Abdominaux', obliques: 'Obliques', traps: 'Trapèzes', lats: 'Dorsaux', lower_back: 'Lombaires',
  glutes: 'Fessiers', quads: 'Quadriceps', hamstrings: 'Ischio-jambiers', adductors: 'Adducteurs',
  calves: 'Mollets', hip_flexors: 'Fléchisseurs de hanche',
}

type Points = [number, number][]

/** Courbe fermée et lisse (Catmull-Rom) passant par les points. */
function smooth(p: Points): string {
  const n = p.length
  const f = (x: number) => Math.round(x * 10) / 10
  let d = `M${p[0][0]},${p[0][1]}`
  for (let i = 0; i < n; i++) {
    const a = p[(i - 1 + n) % n], b = p[i], c = p[(i + 1) % n], e = p[(i + 2) % n]
    d += `C${f(b[0] + (c[0] - a[0]) / 6)},${f(b[1] + (c[1] - a[1]) / 6)} ${f(c[0] - (e[0] - b[0]) / 6)},${f(c[1] - (e[1] - b[1]) / 6)} ${c[0]},${c[1]}`
  }
  return d + 'Z'
}

const mirror = (p: Points): Points => p.map(([x, y]) => [200 - x, y])

/** Contour du corps, moitié gauche, dans un cadre de 200 × 440 ; la moitié droite est son miroir. */
const OUTLINE: Points = [[91, 47], [90, 58], [78, 63], [63, 67], [51, 73], [45, 86], [43, 104], [43, 124], [44, 146], [39, 166], [36, 188],
  [37, 202], [35, 214], [38, 228], [45, 232], [51, 222], [51, 206], [55, 190], [59, 170], [61, 152], [61, 130], [62, 110], [66, 102], [69, 120],
  [70, 140], [72, 160], [71, 176], [68, 192], [64, 210], [62, 236], [63, 264], [66, 290], [68, 306], [66, 322], [62, 344], [63, 368], [67, 392],
  [70, 410], [68, 420], [70, 430], [84, 432], [88, 426], [86, 414], [86, 404], [89, 384], [90, 356], [88, 330], [90, 310], [93, 290], [96, 260],
  [98, 236], [100, 220]]
const SILHOUETTE = smooth([...OUTLINE, ...mirror(OUTLINE).reverse()])

const SHOULDER: Points = [[69, 68], [57, 70], [48, 80], [46, 94], [49, 106], [55, 102], [61, 90], [70, 82], [77, 74]]
const UPPER_ARM: Points = [[53, 110], [49, 124], [50, 138], [55, 148], [60, 146], [61, 132], [61, 116], [58, 108]]
const FOREARM: Points = [[48, 154], [43, 170], [40, 188], [42, 199], [48, 199], [54, 186], [58, 168], [59, 154], [54, 150]]

type View = 'front' | 'back'

/**
 * Zones d'une vue, moitié gauche (dessinée aussi en miroir), sauf {@code center}. {@code main} : la vue où la zone
 * se choisit au clavier ; dans l'autre vue, elle se clique seulement.
 */
type Zone<T extends string> = { id: T; view: View; points?: Points; center?: string; main?: boolean }

const CALF_BACK: Points = [[70, 320], [63, 338], [64, 358], [70, 374], [78, 378], [84, 368], [87, 346], [85, 326], [78, 318]]
const QUADS: Points = [[75, 204], [67, 226], [65, 254], [69, 282], [77, 298], [86, 298], [92, 284], [93, 256], [91, 230], [86, 216]]
const HAMSTRINGS: Points = [[73, 240], [69, 258], [71, 282], [77, 298], [86, 298], [92, 282], [95, 258], [96, 242], [84, 242]]
const HIP_FLEXORS: Points = [[84, 190], [78, 198], [80, 206], [90, 212], [97, 214], [97, 206], [91, 196]]
const GLUTES: Points = [[98, 190], [86, 188], [75, 196], [69, 212], [73, 228], [84, 236], [95, 232], [99, 214]]
const LOWER_BACK: Points = [[98, 138], [93, 142], [91, 158], [92, 176], [95, 185], [98, 185]]
const TRAPS = smooth([[100, 50], [90, 56], [76, 62], [66, 68], [79, 75], [89, 89], [96, 108], [100, 122],
  [104, 108], [111, 89], [121, 75], [134, 68], [124, 62], [110, 56]])

const MUSCLE_ZONES: Zone<Muscle>[] = [
  { id: 'shoulders', view: 'front', main: true, points: SHOULDER },
  { id: 'chest', view: 'front', main: true, points: [[98, 76], [84, 73], [71, 78], [64, 90], [66, 104], [78, 110], [90, 110], [98, 106]] },
  { id: 'biceps', view: 'front', main: true, points: UPPER_ARM },
  { id: 'forearms', view: 'front', main: true, points: FOREARM },
  { id: 'obliques', view: 'front', main: true, points: [[86, 113], [77, 118], [72, 134], [73, 154], [76, 172], [83, 183], [88, 172], [88, 130]] },
  { id: 'abs', view: 'front', main: true, center: 'abs' },
  { id: 'hip_flexors', view: 'front', main: true, points: HIP_FLEXORS },
  { id: 'quads', view: 'front', main: true, points: QUADS },
  { id: 'adductors', view: 'front', main: true, points: [[97, 220], [93, 234], [91, 252], [93, 264], [97, 250], [99, 230]] },
  { id: 'calves', view: 'front', points: [[70, 322], [65, 342], [66, 366], [71, 390], [78, 392], [84, 370], [86, 344], [84, 324], [77, 318]] },
  { id: 'traps', view: 'back', main: true, center: TRAPS },
  { id: 'shoulders', view: 'back', points: SHOULDER },
  { id: 'lats', view: 'back', main: true, points: [[68, 90], [64, 106], [67, 124], [75, 142], [86, 154], [96, 156], [96, 134], [91, 114], [82, 98]] },
  { id: 'triceps', view: 'back', main: true, points: UPPER_ARM },
  { id: 'forearms', view: 'back', points: FOREARM },
  { id: 'lower_back', view: 'back', main: true, points: LOWER_BACK },
  { id: 'glutes', view: 'back', main: true, points: GLUTES },
  { id: 'hamstrings', view: 'back', main: true, points: HAMSTRINGS },
  { id: 'calves', view: 'back', main: true, points: CALF_BACK },
]

/** Zones de douleur : les articulations en plus des groupes musculaires (mêmes clés que le serveur). */
const PAIN_ZONES: Zone<PainArea>[] = [
  { id: 'shoulder', view: 'front', main: true, points: SHOULDER },
  { id: 'hip', view: 'front', main: true, points: HIP_FLEXORS },
  { id: 'thigh', view: 'front', main: true, points: QUADS },
  { id: 'knee', view: 'front', main: true, points: [[72, 302], [69, 311], [72, 319], [80, 322], [87, 318], [89, 309], [86, 301], [79, 299]] },
  { id: 'shin', view: 'front', main: true, points: [[72, 328], [70, 348], [72, 370], [76, 388], [81, 388], [83, 368], [84, 346], [81, 328]] },
  { id: 'ankle', view: 'front', main: true, points: [[71, 395], [70, 403], [73, 409], [82, 409], [86, 403], [86, 395], [78, 392]] },
  { id: 'foot', view: 'front', main: true, points: [[71, 414], [69, 422], [71, 429], [84, 431], [87, 425], [86, 416], [78, 412]] },
  { id: 'upper_back', view: 'back', main: true, center: TRAPS },
  { id: 'shoulder', view: 'back', points: SHOULDER },
  { id: 'lower_back', view: 'back', main: true, points: LOWER_BACK },
  { id: 'hip', view: 'back', points: GLUTES },
  { id: 'thigh', view: 'back', points: HAMSTRINGS },
  { id: 'calf', view: 'back', main: true, points: CALF_BACK },
  { id: 'achilles', view: 'back', main: true, points: [[74, 382], [73, 394], [75, 406], [81, 406], [83, 394], [81, 382]] },
]

/** Abdominaux : les quatre rangées de la sangle, de part et d'autre de la ligne blanche. */
const ABS = [[113, 15], [131, 15], [149, 15], [167, 19]].flatMap(([y, h]) => [89, 101].map((x) => ({ x, y, h })))

const shapes = <T extends string>(zones: Zone<T>[]) => zones.map((z) => z.points ? [smooth(z.points), smooth(mirror(z.points))] : [])
const MUSCLE_SHAPES = shapes(MUSCLE_ZONES)
const PAIN_SHAPES = shapes(PAIN_ZONES)

/** Le dessin face et dos ; {@code single} : une seule zone à la fois (boutons radio). */
function Figure<T extends string>({ zones, paths, names, selected, secondary = [], onToggle, label, single = false, className = '' }: {
  zones: Zone<T>[]
  paths: string[][]
  names: Record<T, string>
  selected: T[]
  secondary?: T[]
  onToggle?: (id: T) => void
  label: string
  single?: boolean
  className?: string
}) {
  const state = (id: T) => (selected.includes(id) ? 'on' : secondary.includes(id) ? 'near' : '')
  const key = (id: T) => (event: KeyboardEvent) => {
    if (event.key === ' ' || event.key === 'Enter') {
      event.preventDefault()
      onToggle?.(id)
    }
  }
  const view = (v: View, x: number) => (
    <g transform={`translate(${x} 0)`}>
      <ellipse className="body" cx="100" cy="28" rx="15" ry="19" />
      <path className="body" d={SILHOUETTE} />
      {zones.map((z, i) => {
        if (z.view !== v) return null
        const interactive = onToggle && z.main
        return (
          <g key={z.id} className={`muscle ${state(z.id)}`} onClick={onToggle ? () => onToggle(z.id) : undefined}
            {...(interactive
              ? { role: single ? 'radio' : 'checkbox', 'aria-checked': selected.includes(z.id), 'aria-label': names[z.id], tabIndex: 0, onKeyDown: key(z.id) }
              : { 'aria-hidden': true })}>
            <title>{names[z.id]}</title>
            {z.center === 'abs' ? ABS.map((r) => <rect key={`${r.x}-${r.y}`} x={r.x} y={r.y} width="10" height={r.h} rx="3" />)
              : z.center ? <path d={z.center} />
                : paths[i].map((d) => <path key={d} d={d} />)}
          </g>
        )
      })}
      <text x="100" y="456" textAnchor="middle">{v === 'front' ? 'Face' : 'Dos'}</text>
    </g>
  )
  const chosen = selected.map((id) => names[id]).join(', ')
  return (
    <figure className={`body-map ${className}`}>
      <svg viewBox="0 0 420 464" role={onToggle ? (single ? 'radiogroup' : 'group') : 'img'} aria-label={onToggle ? label : `${label} : ${chosen || 'aucun'}`}>
        {view('front', 0)}
        {view('back', 220)}
      </svg>
      {onToggle && <figcaption>{chosen ? `${label} : ${chosen}.` : 'Touche une zone du schéma pour la choisir.'}</figcaption>}
    </figure>
  )
}

/**
 * Schéma du corps, face et dos. Avec {@code onToggle}, chaque groupe musculaire est une case à cocher
 * (clic, ou Espace / Entrée au clavier). Sans, le schéma montre les muscles travaillés, et en plus clair les secondaires.
 */
export function BodyMap({ selected, secondary = [], onToggle, label = 'Muscles travaillés' }: {
  selected: Muscle[]
  secondary?: Muscle[]
  onToggle?: (muscle: Muscle) => void
  label?: string
}) {
  return <Figure zones={MUSCLE_ZONES} paths={MUSCLE_SHAPES} names={MUSCLES} selected={selected} secondary={secondary} onToggle={onToggle} label={label} />
}

/** Le même schéma pour dire où ça fait mal : une zone à la fois, articulations comprises. */
export function PainMap({ area, onChange, names }: { area: PainArea | null; onChange: (area: PainArea) => void; names: Record<PainArea, string> }) {
  return <Figure zones={PAIN_ZONES} paths={PAIN_SHAPES} names={names} selected={area ? [area] : []} onToggle={onChange} label="Douleur" single className="pain-map" />
}
