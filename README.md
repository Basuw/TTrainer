# TTrainer

Entraîneur pour la course sur route et le triathlon. Tu indiques tes dates de course, l'app construit le plan
jusqu'au jour J et l'envoie dans ton calendrier.

- **Back** : Spring Boot 4, Java 21, PostgreSQL (`backend/`)
- **Front** : PWA React et TypeScript, pour téléphone et PC (`frontend/`)
- **Serveur web** : Caddy, qui sert le front, relaie `/api` et gère le HTTPS

## Installer sur le serveur

Il faut Docker avec Compose, et un nom de domaine qui pointe vers le serveur.

```sh
cp .env.example .env   # puis renseigne DB_PASSWORD et SITE_ADDRESS
docker compose up -d --build
```

Mettre à jour : `git pull && docker compose up -d --build`.

Sauvegarder la base :

```sh
docker compose exec -T db pg_dump -U ttrainer ttrainer | gzip > ttrainer-$(date +%F).sql.gz
```

Pour un essai sur ton PC ou derrière un autre proxy, suis les exemples de `.env.example`.

## Développer

Le front en mode développement (`npm run dev` dans `frontend/`) relaie `/api` vers `localhost:8080`. Le back se lance avec
`mvn spring-boot:run`, `DB_URL` et `DB_PASSWORD` définis, et `COOKIE_SECURE=false`.

`mvn test` lance les tests du moteur de plan. Les tests de l'API (`ApiTest`) ont besoin d'un PostgreSQL jetable : ils sont
ignorés si `DB_URL` n'est pas défini.

## Comment le plan est calculé

Le moteur est dans `backend/src/main/java/fr/ttrainer/engine`. Il ne dépend ni de Spring ni de la base.

- Chaque course **A** termine un cycle : base (40 %), développement (30 %), spécifique (30 %), puis affûtage.
- Après une course A, une à trois semaines de récupération, puis le cycle suivant.
- Une course **B** allège sa semaine ; une course **C** remplace la séance longue.
- Le volume part de celui que tu déclares et monte de 7 % par semaine au plus, jusqu'à ton maximum.
  Une semaine sur quatre est allégée.
- Les allures de course à pied viennent du modèle de Daniels et Gilbert, la puissance de la FTP, la natation de la CSS.
- Modifier une course ou le profil recalcule les séances à venir. Le passé et les séances déjà cochées ne changent pas.

Le plan donne des repères généraux. Il ne remplace pas un avis médical.
