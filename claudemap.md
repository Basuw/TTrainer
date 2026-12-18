# claudemap — TTrainer
_Last update: 2026-12-18_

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
- `backend/.../engine/SessionLibrary.java` -> bibliothèque des séances clés course/vélo par phase, groupe d'objectif (`Group` SHORT/HALF/LONG) et niveau, avec échelles de progression (`run()`, `bike()`). Efforts en temps ou en distance (`Piece.meters`) avec une allure cible (`Target` : VMA, 5 km, 10 km, semi, marathon) : 400 m, 1000 m, pyramides, seuil, allure course.
- `PlanEngine.minimum` / `fit` / `minimumWeek` -> durée minimale par séance ; les séances les moins utiles sautent quand le temps manque ; temps minimum pour le profil. Renfo + natation/vélo d'un coureur : au plus 25 % de la semaine (`planWeek`).
- `backend/.../engine/Feasibility.java` -> verdict d'un objectif (facile, réalisable, ambitieux, impossible) : temps prédit (VDOT, triathlon nage/vélo/course), semaines, temps max. `/api/races/check`, `/api/profile/check`, `PlanDto.feasibility`.
- `PlanEngine.split` -> découpage base/développement/spécifique selon la durée de préparation et la forme. `WorkoutFactory.quality` -> estime la durée des efforts en distance, cale la séance dans le temps prévu (`fit`).
- `backend/.../engine/Exercises.java` + `resources/exercises.json` -> base d'exercices de renfo (muscles, matériel, conseils, erreur fréquente), 16 groupes musculaires ; `Step.exercise` relie une étape du plan à un exercice ; `/api/exercises`.
- `backend/.../engine/Form.java` -> forme sans IA (sRPE, habitude 42 j / fatigue 7 j, score, état, heures de récupération, conseil du jour selon type de séance + douleur). Assemblé par `PlanService.health` (séances DONE + activités montre sans séance cochée) ; `PlanDto.form/advice`, `GET /api/health`, ligne « Forme calculée » dans `CoachContext`.
- `backend/.../engine/Zones.java` -> zones personnelles Z1-Z5 (course s/km, vélo W, natation s/100 m, FC), prioritaires dans `WorkoutFactory` (`timed`, `meters`, `swimStep`, `hr`) ; `PlanEngine.computedZones` = zones calculées. `profile.zones` (JSON, V9), `GET/PUT /api/zones` (`{}` = retour au calcul).
- `engine/CustomBlock` + `CustomStep(meters)` -> séance libre en boucles (`PlanEngine.custom`), étapes au temps ou à la distance ; `PlanService.blocks` valide (40 blocs, 50 répétitions, 300 étapes, 8 h).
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
- `backend/src/main/resources/db/migration/` -> schéma (V1 init ; V2 `profile.sessions`, `profile.fixed_activities` en JSON, table `activity` ; V3 `workout.origin/locked/feedback_*`, tables `performance`, `coach_message` ; V4 niveaux par sport ; V5 `workout.log` = détail JSON d'une activité : muscles, exercices, séries reps/kg/secondes, `Dto.WorkoutLog`).
- `frontend/src/modules.tsx` -> liste des rubriques (menu + routes) : ajouter nutrition, sommeil… ici.
- `frontend/src/App.tsx` -> chargement, `Onboarding` si pas de profil ; `src/pages/*` -> écrans (Today, PlanPage avec glisser-déposer et ajout de séance, WorkoutPage avec ressenti, Coach, Profile + Watch, Races, Settings, Onboarding) ; `src/profile.tsx` -> sections du profil partagées entre accueil et réglages ; `src/watch.tsx` -> import et stats de montre ; `src/ui.tsx` -> composants ; `src/theme.ts` -> thème clair/sombre ; `src/format.ts` -> libellés et dates.
- `frontend/src/health.tsx` -> échelle d'effort colorée (Borg), visages de forme, choix de douleur, `FormCard`, `adviceClass` ; `src/pages/Health.tsx` -> rubrique Santé (`/sante`).
- `frontend/src/builder.tsx` -> constructeur de séance (blocs, boucles, temps « 12 » ou « 1:30 », distance m ou km vélo, zone + cible), `useZones`, `zoneTarget` ; utilisé par AddActivity (« Fractionné / blocs »). Réglages : section « Mes zones » (`Settings.tsx` `ZonesSection`).
- `frontend/src/pages/AddActivity.tsx` -> popup d'ajout (faite ou à prévoir, sport, durée, distance + allure, renfo) ; ouverte depuis Aujourd'hui et Plan. `src/body.tsx` -> schéma du corps cliquable (face/dos, accessible au clavier) : `Figure` commun, `BodyMap` (muscles, cases à cocher) et `PainMap` (zones de douleur articulations comprises, une seule à la fois). `src/strength.tsx` -> base d'exercices en cache, fiches conseils, saisie des séries (`StrengthLog`), conseils sous les étapes de renfo du plan.
- `frontend/Caddyfile`, `frontend/public/sw.js` -> serveur web et hors ligne.

## Conventions & decisions
- Interface et messages d'erreur en français, tutoiement.
- Moteur déterministe : mêmes entrées, même plan. Recalcul à chaque changement de course ou de profil ; passé et séances cochées conservés. `Workout.slot` = identifiant stable (UID du .ics).
- Plan ancré sur `profile.plan_start`, remis à aujourd'hui si le volume déclaré change ou si une préparation recommence.
- IA : API Messages + boucle d'outils chez nous (pas Managed Agents : les outils écrivent dans notre base, et Gemini doit pouvoir remplacer Claude). Modèle par `AI_MODEL` (Haiku par défaut), effort medium, repli serveur sauf pour Haiku, prompt système en cache. Le coach agit seulement via `PlanService` ; sans `ANTHROPIC_API_KEY`, il est désactivé.
- Déplacer une séance (`PlanService.patch`, glisser-déposer du Plan, bouton « Déplacer ») : 14 jours max ; faite -> seulement vers un jour passé ou aujourd'hui ; à faire ou pas faite -> à partir d'aujourd'hui, et une pas faite redevient à faire. Courses : jamais.
- Séances `origin` USER/COACH et séances déplacées (`locked`) : gardées par le recalcul du plan. Retirer une séance du plan = SKIPPED ; une séance ajoutée est supprimée.
- Profil remplace l'ancienne page Forme (`/forme` redirige vers `/profil`).
- Montres : pour l'instant import manuel de fichiers .FIT/.ZIP (toutes marques). Seuls les résumés sont gardés, pas les traces GPS. Ensuite COROS via le MCP officiel (OAuth, sans validation, un utilisateur à la fois), puis l'API partenaire COROS (formulaire + api@coros.com) quand l'app aura des utilisateurs.
- Activités fixes : comptent dans le nombre de séances de leur discipline ; « Autre sport » s'ajoute hors plan. Une course fixe intense retire une séance de qualité. Le maximum d'heures ne couvre que l'endurance générée.
- Activité faite à la main : datée dans l'année passée, statut DONE direct, distance réelle (pas de « ≈ »). Le détail de renfo (`log`) est un JSON validé côté serveur (muscles et exercices connus, bornes reps/kg/s) : y ajouter des champs plus tard sans migration.
- Temps hebdo = tout compris (renfo et sports complémentaires inclus). Profil refusé si le max ne couvre pas les séances voulues ; course refusée si verdict IMPOSSIBLE. Le niveau vient du max entre la course de référence et les résultats 12 mois (`PlanService.vdot`).
- Abonnement et admin (`account/Access.java`) : `app_user.subscribed_until` (date incluse) ouvre le coach ; sans, 403. Pas encore de paiement : l'admin offre l'abonnement dans l'espace admin (`/admin`, lien dans Réglages ; `account/AdminController`, `GET /api/admin/users`, `PUT /api/admin/users/{id}/subscription`, 404 pour les autres). `ADMIN_EMAIL` = abonné d'office, sans quota coach, peut garder un objectif impossible ou un temps max trop court. Données invalides et limites anti-abus (connexion, 30 courses) restent.
- Quota coach : `COACH_DAILY_MESSAGES` (20) par compte et par jour, compté sur `app_user.coach_day/coach_count` par une requête atomique (`UserRepository.countCoachMessage`) : effacer l'historique ne le remet pas à zéro. Plus 10 messages par quart d'heure en mémoire.
- Bilan de semaine (`PlanService.reviewWeek`, `POST /api/week-review`, appelé par `App.tsx` à l'ouverture) : une ligne `week_review` par lundi, idempotent. Règles `PlanService.adjust` -> `engine/Adjust` (HOLD, EASE) passé à `PlanEngine.generate(..., adjustments)` : réglage gardé à chaque recalcul. Relecture coach `CoachService.reviewWeek` (abonnés, hors quota, outils limités à 7 jours). Historique du chat : messages consécutifs du même rôle fusionnés.
- Recalcul du plan : supprime seulement les séances à venir `PLANNED` et non `locked`. Séances manuelles, du coach, déplacées ou retirées sont `locked` (test `seancesAjouteesRessentiEtResultats`).
- IA : Claude Haiku 5.5 par défaut (pas de repli serveur pour Haiku). Un abonnement Claude (Pro/Max/Claude Code) ne couvre pas l'API. Gemini gratuit : conditions interdisant le niveau gratuit pour une app ouverte à des utilisateurs de l'UE (à revérifier), d'où pas d'adaptateur Gemini pour l'instant.
- Démonstrations d'exercices : champ `media` facultatif (fichiers servis par le site dans `frontend/public/exercises/`), voir `docs/exercices-medias.md`.
- Forme et conseil du jour : règles déterministes (doc 1.11), pas d'IA. Douleur (`workout.feedback_pain` 0-10, `feedback_pain_area` dans `Workout.PAIN_AREAS`) prioritaire sur la forme. Le coach peut enregistrer une séance faite (`add_workout` avec `done`, `rpe`) jusqu'à 30 jours en arrière. Chaque appel IA logue ses tokens (`ClaudeCoachModel`, niveau INFO).
- Style : thème sportif sombre par défaut (accent orange, couleurs par sport et par zone), clair disponible ; choix stocké dans `localStorage.theme`.

## State — where we stopped
- Done : V1 (comptes, profil, courses multiples A/B/C, plan course + triathlon, détail des séances, calendrier .ics, PWA, déploiement Docker). Commit `1358731` sur `feat/plan-entrainement`, non poussé.
- Done (non commité) : V2 (accueil en 7 étapes, séances par discipline, activités fixes, renforcement, import montre, thème) ; V3 (natation et vélo en complément pour un coureur, séances ajoutées, glisser-déposer, ressenti, résultats + records + trophées + niveau, coach IA). 26 tests back OK, parcours navigateur OK (coach testé avec un faux modèle, jamais avec la vraie API). V4 : niveau par sport, séances variées selon phase/niveau/progression, forme actuelle. V5 : séances ciblées par objectif et durée de prépa, base d'exercices, popup d'ajout avec schéma du corps et séries (36 tests OK, vérifié dans le navigateur desktop + mobile). V6 : durées minimales et séances qui sautent quand le temps manque, faisabilité des objectifs et du temps, nouveau schéma du corps, Haiku par défaut (42 tests OK, vérifié dans le navigateur). V7 : abonnement (coach réservé), quota coach par jour, mode admin par `ADMIN_EMAIL` (43 tests OK, page Coach vérifiée). V8 : bilan de chaque semaine + réglage du volume + relecture du coach (46 tests OK, carte Aujourd'hui vérifiée). V9 : espace admin (comptes, offrir/retirer l'abonnement), vérifié dans le navigateur. V10 : forme/récupération/conseil du jour, douleur + rubrique Santé, ressenti en échelle colorée, coach qui ajoute des séances passées, séances validées en vert au planning (51 tests OK, vérifié dans le navigateur).
- Next : paiement de l'abonnement ; progression des charges par exercice (historique des séries), exercices du plan cochables avec poids réels ; voir `docs/coach-ia.md` (réaction au ressenti, bilan de semaine, Gemini, suivi des coûts) ; connexion COROS (MCP OAuth) ; export .FIT des séances ; CSS natation depuis la montre ; rapprocher activités importées et séances prévues ; récupération de mot de passe.

## Changelog
- 2026-12-18 — Séances en boucles (fractionné course/vélo/natation, faites ou à prévoir), zones personnelles (Réglages + moteur), D+ facultatif course/vélo (`workout.elevation_m`, V10), Plan : prévu vs fait par semaine sous le graphique + dans l'en-tête. Tests PlanEngineTest + ApiTest (53).
- 2026-12-18 — Glisser-déposer de toutes les activités sur le Plan (faites dans le passé, pas faites reprogrammées) ; « Déplacer » aussi sur une séance faite ou pas faite ; test ApiTest.
- 2026-12-18 — Planning : graphique en barres par semaine couleur de phase (clair = prévu, plein = fait, hachuré = semaine allégée) ; séance faite toute verte (logo du sport gardé), pas faite contour rouge + croix (`ui.tsx`, `styles.css`, `PlanPage.tsx`). Douleur choisie sur le schéma du corps (`body.tsx` `PainMap`, `health.tsx`).
- 2026-12-18 — V10 : `engine/Form` + `FormTest`, migration V8 (douleur), `PlanService.health`, `PlanDto.form/advice`, `HealthDto`, `GET /api/health`, `CoachTools.add_workout` (done, rpe), log des tokens, `CoachContext` (forme, douleur) ; front `health.tsx`, `pages/Health.tsx`, module Santé, ressenti refait (WorkoutPage), carte forme + conseil (Today), séances faites en vert + compteur (PlanPage, ui.tsx), doc 1.11.
- 2026-12-15 — V9 : `AdminController`, `pages/Admin.tsx`, route `/admin` (admin seulement), lien dans Réglages, test admin dans ApiTest.
- 2026-12-15 — V8 : `engine/Adjust`, `PlanEngine` (réglages par semaine), migration V7 `week_review`, `WeekReview*`, `PlanService.reviewWeek/adjust`, `CoachService.reviewWeek`, `CoachTools` (horizon), `WeekReviewController`, `App.tsx`/`Today.tsx` (carte bilan), doc 1.10, tests `WeekReviewRulesTest` + ApiTest + PlanEngineTest.
- 2026-12-15 — V7 : migration V6 (`subscribed_until`, `coach_day`, `coach_count`), `Access`, quota et abonnement dans `CoachService`, admin dans `PlanService`, `Me.subscribed/admin`, page Coach, ApiTest (X-Forwarded-For par navigateur de test).
- 2026-12-15 — V6 : `PlanEngine` (minimum par séance, `fit`, `minimumWeek`, renfo dans le temps de la semaine), `Feasibility` + `FeasibilityTest`, endpoints de vérification, Races/profile (indicateurs), `body.tsx` redessiné, champ `media` des exercices, Haiku par défaut, doc 1.9.
- 2026-12-15 — V5 : séances ciblées (400 m, 1000 m, pyramides VMA/seuil/allure, seuil continu, 3 × 3 km allure semi, allure marathon + seuil) selon objectif et phase ; découpage selon la durée de prépa (`PlanEngine.split`) ; affûtage 2 semaines du 5 km au semi ; base d'exercices + V5 `workout.log` ; popup d'ajout (AddActivity, body, strength) ; doc méthode enrichie (1.6 à 1.8).
- 2026-12-15 — V4 : niveau par sport (`Athlete.levels`, migration V4, onboarding/réglages), `SessionLibrary` + `Stage` (séances clés par phase et niveau, progression dans la phase, rotation), footings/sorties longues/natation/renfo variés, durée du foncier selon la forme actuelle, méthode donnée au coach IA, `docs/methode-entrainement.md`.
- 2026-12-15 — V3 : natation/vélo en complément (`PlanEngine.crossWeek`), séances ajoutées/modifiées/retirées, ressenti, glisser-déposer, page Profil (records, trophées, niveau, résultats), coach IA (package `coach`, V3, `docs/coach-ia.md`).
- 2026-12-15 — V2 : accueil en étapes, activités fixes, séances par discipline, renforcement, import montre + analyse, thème sombre/clair (back : engine, plan, activity, V2 ; front : profile, watch, Onboarding, Fitness, modules, theme, styles).
- 2026-12-15 — `.env` local créé (essai sur le PC, port 8088, sans HTTPS) et stack lancée.
- 2026-12-15 — création de ce fichier.
- 2026-12-13 — V1 complète, tests back (18) et parcours navigateur validés.

## Gotchas
- Champ JPA finissant par une majuscule seule (`elevationM`, `distanceM`) : la stratégie de nommage donne `elevationm` ; mettre `@Column(name = "elevation_m")`.
- `Set.of(...).contains(null)` lance une NullPointerException (500) : tester le null avant.
- `POST /api/workouts` répond 201, pas 200. Inscription : `consent: true` obligatoire.
- `window.scrollTo` et `scrollIntoView` renvoient une promesse dans Chrome récent : ne jamais les écrire en corps d'expression d'un `useEffect` (écran blanc « destroy is not a function »).
- Le navigateur intégré à l'app Claude refuse les service workers ; tester le hors ligne dans Chrome.
- La CSP de Caddy bloque les `<style>` injectés : pour tester du CSS, reconstruire l'image web.
- Des `.js` dans `frontend/src` passent avant les `.tsx` pour Vite : ne jamais en laisser.
- Perl en ligne de commande avale les `@Annotation` dans les chaînes entre guillemets doubles : utiliser l'outil d'édition.
- Colonnes `*_distance_m` : `@Column` explicite, sinon Hibernate cherche `ref_distancem`.
- Variables : `DB_PASSWORD`, `SITE_ADDRESS`, `APP_TIMEZONE`, `COOKIE_SECURE`, `HTTP_PORT`, `HTTPS_PORT`, `TRUSTED_PROXIES`, `ANTHROPIC_API_KEY`, `AI_MODEL`, `COACH_DAILY_MESSAGES`, `ADMIN_EMAIL`.
- `ADMIN_EMAIL` doit être décommenté dans `.env` puis `docker compose up -d` (un `#` devant = pas d'admin). Créer le compte avant de définir la variable en production (pas de vérification d'e-mail : sinon n'importe qui peut s'inscrire avec).
- ApiTest : chaque `Browser` envoie son propre `X-Forwarded-For`, sinon la limite de 10 inscriptions par adresse casse la suite.
- Grille CSS : un `section` en `display:grid` sans `grid-template-columns: minmax(0,1fr)` déborde sur mobile avec des grilles `auto-fill` dedans.
- Le glisser-déposer HTML5 ne se teste pas avec des clics simulés : envoyer des `DragEvent` dans la page.
- Jackson 3 refuse un champ JSON absent pour un `boolean` primitif dans un record : `Boolean` + méthode `isDone()`.
- Pas de Python sur le PC : scripts en Perl ou Node (Docker).
