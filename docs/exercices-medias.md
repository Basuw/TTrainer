# Démonstrations des exercices

Dépose dans `frontend/public/exercises/` une vidéo courte (`.mp4` ou `.webm`, sans son, en boucle) ou un `.gif` par exercice, nommé d'après son identifiant :
`squat_bodyweight.mp4`, `plank.gif`…

Puis ajoute dans `backend/src/main/resources/exercises.json`, sur l'exercice : `"media": "/exercises/squat_bodyweight.mp4"`.

Le site sert ces fichiers lui-même : la politique de sécurité (CSP) bloque les vidéos d'autres sites. N'utilise que des
vidéos que tu as tournées ou dont la licence permet la réutilisation.
