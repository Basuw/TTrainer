# claudemap — TTrainer
_Last update: 2026-12-15_

## Purpose
Entraîneur endurance (course sur route, triathlon, + natation, vélo, renforcement) : accueil en 7 étapes, plan détaillé jusqu'au jour J autour des activités fixes, séances ajoutées à la main, coach IA qui modifie le plan, profil avec records et trophées, export calendrier, analyse des fichiers .FIT des montres. App publique visée, PWA mobile + PC.

## Stack & commands
- Back : Spring Boot 4.1, Java 21, Maven, PostgreSQL 17, Flyway, Spring Session JDBC (`backend/`).
- Front : React 19, TypeScript 7, Vite 8, react-router 8, PWA faite main (`frontend/`).
- Serveur web : Caddy (sert le front, relaie `/api`, HTTPS auto). Tout via `docker-compose.yml` à la racine.
- Lancer : `cp .env.example .env` (remplir), puis `docker compose up -d --build` depuis la racine du repo.
- Tests back : `mvn test` (moteur seul) ; `ApiTest` tourne seulement si `DB_URL` pointe vers un PostgreSQL jetable.
- Pas de Java ni de Node sur le PC Windows : compiler et tester dans Docker (images `maven:3-eclipse-temurin-21`, `node:24-alpine`).
- Contrôle de types du front : `npx tsc --noEmit` (jamais `tsc -b`, qui écrit des `.js` dans `src/`).

## Map
- `docker-compose.yml` -> services db, backend, web ; `.env.example` -> variables (prod, essai local, derrière un proxy).
- `backend/src/main/java/fr/ttrainer/engine/PlanEngine.java` -> moteur de plan (cycles par course A, phases, charge, placement des séances). Pur, sans Spring.
- `backend/.../engine/WorkoutFactory.java` -> contenu des séances : échauffement/retour au calme, footings, sorties longues, natation, renfo selon phase + niveau du sport ; cibles (Daniels, FTP, CSS, FC).
- `backend/.../engine/SessionLibrary.java` -> bibliothèque des séances clés course/vélo par phase, format et niveau, avec échelles de progression (`run()`, `bike()`).
- `backend/.../engine/Stage.java` -> rang de la semaine dans sa phase (`rung()` = cran de progression, `turn` = rotation des séances clés).
- `docs/methode-entrainement.md` -> la méthode de coaching (phases, progression, niveaux, sources scientifiques).
- `backend/.../engine/Paces.java` -> modèle VDOT.
- `PlanEngine.fixedSessions` / `runWeek` / `triathlonWeek` / `strengthWeek` -> activités fixes, nombre de séances par discipline (`Athlete.sessions`), renforcement.
- `backend/.../activity/FitReader.java` -> lecture .FIT et .ZIP (SDK Garmin `com.garmin:fit`), meilleurs 5 et 10 km, meilleure puissance 20 min. `ActivityService` -> import (dédoublonné par heure de départ) et analyse 90 jours (`/api/activities`, `/import`, `/analysis`).
- `backend/.../plan/PlanService.java` -> profil, courses, recalcul du plan (`regenerate`), déplacement et statut des séances. `addWorkout` / `replaceWorkout` / `removeWorkout` / ressenti (`patch`) : seul point d'écriture des séances, utilisé par l'UI et le coach.
- `backend/.../progress/ProgressService.java` -> résultats de courses (`/api/performances`), records, trophées, niveau VDOT 12 mois (`/api/progress`).
- `backend/.../coach/` -> coach IA : `CoachModel` (interface fournisseur), `ClaudeCoachModel` (SDK Anthropic, boucle d'outils), `CoachTools` (outils + garde-fous), `CoachContext` (prompt système + contexte), `CoachService` (`/api/coach`), `CoachConfig` (bean seulement si clé). Plan détaillé : `docs/coach-ia.md`.
- `backend/.../plan/IcsWriter.java` -> export iCalendar.
- `backend/.../account/AccountController.java` -> inscription, connexion, export et suppression du compte, lien calendrier.
- `backend/.../account/SecurityConfig.java` -> session cookie + CSRF `spa()`.
- `backend/src/main/resources/db/migration/` -> schéma (V1 init ; V2 `profile.sessions`, `profile.fixed_activities` en JSON, table `activity` ; V3 `workout.origin/locked/feedback_*`, tables `performance`, `coach_message`).
- `frontend/src/modules.tsx` -> liste des rubriques (menu + routes) : ajouter nutrition, sommeil… ici.
- `frontend/src/App.tsx` -> chargement, `Onboarding` si pas de profil ; `src/pages/*` -> écrans (Today, PlanPage avec glisser-déposer et ajout de séance, WorkoutPage avec ressenti, Coach, Profile + Watch, Races, Settings, Onboarding) ; `src/profile.tsx` -> sections du profil partagées entre accueil et réglages ; `src/watch.tsx` -> import et stats de montre ; `src/ui.tsx` -> composants ; `src/theme.ts` -> thème clair/sombre ; `src/format.ts` -> libellés et dates.
- `frontend/Caddyfile`, `frontend/public/sw.js` -> serveur web et hors ligne.

## Conventions & decisions
- Interface et messages d'erreur en français, tutoiement.
- Moteur déterministe : mêmes entrées, même plan. Recalcul à chaque changement de course ou de profil ; passé et séances cochées conservés. `Workout.slot` = identifiant stable (UID du .ics).
- Plan ancré sur `profile.plan_start`, remis à aujourd'hui si le volume déclaré change ou si une préparation recommence.
- IA : API Messages + boucle d'outils chez nous (pas Managed Agents : les outils écrivent dans notre base, et Gemini doit pouvoir remplacer Claude). `claude-opus-5-5`, effort medium, fallback serveur activé, prompt système en cache. Le coach agit seulement via `PlanService` ; sans `ANTHROPIC_API_KEY`, il est désactivé.
- Séances `origin` USER/COACH et séances déplacées (`locked`) : gardées par le recalcul du plan. Retirer une séance du plan = SKIPPED ; une séance ajoutée est supprimée.
- Profil remplace l'ancienne page Forme (`/forme` redirige vers `/profil`).
- Montres : pour l'instant import manuel de fichiers .FIT/.ZIP (toutes marques). Seuls les résumés sont gardés, pas les traces GPS. Ensuite COROS via le MCP officiel (OAuth, sans validation, un utilisateur à la fois), puis l'API partenaire COROS (formulaire + api@coros.com) quand l'app aura des utilisateurs.
- Activités fixes : comptent dans le nombre de séances de leur discipline ; « Autre sport » s'ajoute hors plan. Une course fixe intense retire une séance de qualité. Le maximum d'heures ne couvre que l'endurance générée.
- Style : thème sportif sombre par défaut (accent orange, couleurs par sport et par zone), clair disponible ; choix stocké dans `localStorage.theme`.

## State — where we stopped
- Done : V1 (comptes, profil, courses multiples A/B/C, plan course + triathlon, détail des séances, calendrier .ics, PWA, déploiement Docker). Commit `1358731` sur `feat/plan-entrainement`, non poussé.
- Done (non commité) : V2 (accueil en 7 étapes, séances par discipline, activités fixes, renforcement, import montre, thème) ; V3 (natation et vélo en complément pour un coureur, séances ajoutées, glisser-déposer, ressenti, résultats + records + trophées + niveau, coach IA). 26 tests back OK, parcours navigateur OK (coach testé avec un faux modèle, jamais avec la vraie API). V4 : niveau par sport, séances variées selon phase/niveau/progression, forme actuelle (31 tests OK, vérifié dans le navigateur).
- Next : voir `docs/coach-ia.md` (réaction au ressenti, bilan de semaine, Gemini, suivi des coûts) ; connexion COROS (MCP OAuth) ; export .FIT des séances ; CSS natation depuis la montre ; rapprocher activités importées et séances prévues ; récupération de mot de passe.

## Changelog
- 2026-12-15 — V4 : niveau par sport (`Athlete.levels`, migration V4, onboarding/réglages), `SessionLibrary` + `Stage` (séances clés par phase et niveau, progression dans la phase, rotation), footings/sorties longues/natation/renfo variés, durée du foncier selon la forme actuelle, méthode donnée au coach IA, `docs/methode-entrainement.md`.
- 2026-12-15 — V3 : natation/vélo en complément (`PlanEngine.crossWeek`), séances ajoutées/modifiées/retirées, ressenti, glisser-déposer, page Profil (records, trophées, niveau, résultats), coach IA (package `coach`, V3, `docs/coach-ia.md`).
- 2026-12-15 — V2 : accueil en étapes, activités fixes, séances par discipline, renforcement, import montre + analyse, thème sombre/clair (back : engine, plan, activity, V2 ; front : profile, watch, Onboarding, Fitness, modules, theme, styles).
- 2026-12-15 — `.env` local créé (essai sur le PC, port 8088, sans HTTPS) et stack lancée.
- 2026-12-15 — création de ce fichier.
- 2026-12-13 — V1 complète, tests back (18) et parcours navigateur validés.

## Gotchas
- `window.scrollTo` et `scrollIntoView` renvoient une promesse dans Chrome récent : ne jamais les écrire en corps d'expression d'un `useEffect` (écran blanc « destroy is not a function »).
- Le navigateur intégré à l'app Claude refuse les service workers ; tester le hors ligne dans Chrome.
- La CSP de Caddy bloque les `<style>` injectés : pour tester du CSS, reconstruire l'image web.
- Des `.js` dans `frontend/src` passent avant les `.tsx` pour Vite : ne jamais en laisser.
- Perl en ligne de commande avale les `@Annotation` dans les chaînes entre guillemets doubles : utiliser l'outil d'édition.
- Colonnes `*_distance_m` : `@Column` explicite, sinon Hibernate cherche `ref_distancem`.
- Variables : `DB_PASSWORD`, `SITE_ADDRESS`, `APP_TIMEZONE`, `COOKIE_SECURE`, `HTTP_PORT`, `HTTPS_PORT`, `TRUSTED_PROXIES`, `ANTHROPIC_API_KEY`, `AI_MODEL`.
- Grille CSS : un `section` en `display:grid` sans `grid-template-columns: minmax(0,1fr)` déborde sur mobile avec des grilles `auto-fill` dedans.
- Le glisser-déposer HTML5 ne se teste pas avec des clics simulés : envoyer des `DragEvent` dans la page.
- Pas de Python sur le PC : scripts en Perl ou Node (Docker).
