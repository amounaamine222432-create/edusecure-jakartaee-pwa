# EduSecure — Tâche 1 : déploiement Docker PROD Azure

## Objectif

Conserver **sans modification** `.github/workflows/ci.yml` et ajouter un déploiement manuel contrôlé : workflow CI réussi sur `main` → vérification du WAR attesté et de la PWA → construction d'images sur GitHub Actions → publication GHCR par digest → déploiement Azure → contrôle HTTP local → rollback élémentaire si échec.

## Fichiers à ajouter au dépôt

- `.github/workflows/deploy-azure-prod.yml` : déploiement manuel après validation de CI.
- `deployment/docker/prod/api.Dockerfile` : WildFly 42 / Java 25 avec WAR validé provenant de CI.
- `deployment/docker/prod/web.Dockerfile` : PWA validée provenant de CI.
- `deployment/docker/prod/compose.yaml` : conteneurs isolés, frontend limité à `127.0.0.1:18080` sur la VM, aucune interface d'administration WildFly publiée.
- `deployment/docker/prod/deploy.sh` : images immuables, attente du health check et tentative de restauration en cas d'échec.

## Préparation du projet Windows (branche feature/azure-secdevops-prod)

1. Extraire cette archive à la racine du dépôt : conserver l'arborescence exacte. **Ne pas remplacer** les Dockerfiles et Compose existants de Zayd.
2. Examiner `git diff --stat`, puis `git add .github/workflows/deploy-azure-prod.yml deployment/docker/prod`.
3. `git commit -m "Add Azure Docker production deployment workflow"`
4. `git push -u origin feature/azure-secdevops-prod`
5. Ouvrir une Pull Request vers `main`, attendre la validation CI, puis fusionner. Le nouveau workflow se lance sur `main` uniquement.

## Préparation GitHub

1. Settings → Environments → New environment : **production**.
2. Configurer les **required reviewers** pour que les déploiements soient approuvés. Vérifier si cette option est disponible avec le plan et la visibilité du dépôt.
3. Ajouter dans **production → Environment secrets** :
   - `AZURE_SSH_HOST` = IP publique ou nom DNS de la VM.
   - `AZURE_SSH_USER` = utilisateur Linux de déploiement (de préférence un compte dédié, pas le compte partagé `zayd`).
   - `AZURE_SSH_PRIVATE_KEY` = **nouvelle** clé privée de déploiement créée pour GitHub Actions (ne pas réutiliser la clé personnelle `edusecure_azure`).
   - `AZURE_SSH_KNOWN_HOSTS` = ligne `known_hosts` SSH de la VM, **dont l'empreinte doit être vérifiée hors bande** avec Zayd avant l'enregistrement.
4. Ajouter uniquement la clé **publique** de déploiement dans `~/.ssh/authorized_keys` du compte de déploiement sur Azure. Ne jamais mettre de clé privée dans le dépôt.
5. Autoriser `GITHUB_TOKEN` à publier les packages GHCR : `packages: write` est déjà défini dans le workflow ; vérifier les paramètres de droits du dépôt/organisation.

## Préparation Azure (avec accord de Zayd)

- Avoir Docker Engine et Docker Compose fonctionnels sous le compte de déploiement.
- IMPORTANT : les conteneurs actuellement existants (`server-frps-1` et `server-ddns-1`) ne doivent pas être modifiés ni arrêtés.
- Préparer l'authentification GHCR (`docker login ghcr.io`) avec un jeton à droits `read:packages` si les packages sont privés. Cette connexion reste sur Azure, jamais dans Git.
- Autoriser uniquement le reverse proxy local ou HTTPS ultérieur à joindre `127.0.0.1:18080`. La configuration PROD **n'ouvre pas le port 443** ; cela relève de la tâche 4.
- Vérifier l'espace disque et augmenter la RAM si possible (la VM n'a que 836 Mio). Les images sont construites sur GitHub Actions, pas sur Azure.

## Déclencher le déploiement

1. Attendre l'exécution **EduSecure CI** réussie sur le **dernier commit `main`** après fusion de la PR.
2. Copier l'identifiant numérique de cette exécution CI.
3. Actions → **EduSecure - Deploy Azure PROD** → Run workflow → branche `main` → saisir `ci_run_id`.
4. Approuver le déploiement via l'environnement `production` si requis.
5. Le job vérifie explicitement le SHA, la branche `main`, le type d'événement `push`, la conclusion CI `success`, la provenance WAR et le contenu PWA. Il publie ensuite les images dans GHCR et les déploie par **digest SHA256**.

## Vérifications

Sur Azure :

```bash
docker compose -f ~/edusecure-prod/compose.yaml --env-file ~/edusecure-prod/.env ps
curl --fail http://127.0.0.1:18080/api/health
```

Attendu : `"status":"UP"`. Le site PWA doit répondre sur `http://127.0.0.1:18080/` **uniquement depuis Azure** (avant configuration du reverse proxy TLS).

Si la CI échoue, si la provenance WAR ne correspond pas, si le contenu PWA diverge ou si les images ne peuvent pas être récupérées, le déploiement échoue. Le script tente de restaurer la configuration d'images précédente si l'étape de déploiement échoue.

## Limites et suite

- Aucun de ces fichiers n'est encore publié sur GitHub ni exécuté sur la VM : **c'est une proposition prête à intégrer, à tester et à faire approuver**.
- Le mécanisme de rollback sera approfondi et testé pendant la **tâche 3** ; il ne garantit pas la restauration de bases de données.
- La configuration HTTP est volontairement limitée à localhost, **pas encore une PROD accessible publiquement en HTTPS**. HTTPS + SSL Labs sont la **tâche 4**.
- Le `README.md` de Zayd signale que son utilisateur BASIC est réservé au développement. Il n'est donc pas configuré ici. L'API IAM cible reste à intégrer et à valider avant un vrai lancement public.
- Avec 836 Mio de RAM, démarrer WildFly sur cette VM peut échouer ; augmenter sa mémoire si nécessaire.
