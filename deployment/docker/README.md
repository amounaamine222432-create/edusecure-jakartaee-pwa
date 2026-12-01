# Exécution locale avec Docker

Cette configuration compile le backend avec Java 25, exécute le WAR sur
WildFly 42 avec un JRE 25 et sert la PWA avec Nginx. Nginx transmet `/api` à
WildFly, ce qui conserve une origine unique dans le navigateur.

## Démarrage

Depuis la racine du dépôt :

```bash
docker compose -f deployment/docker/compose.yaml up --build -d
```

Ouvrir ensuite <http://localhost:8080>.

Vérifier l'API :

```bash
curl --fail http://localhost:8080/api/health
```

Arrêter les conteneurs :

```bash
docker compose -f deployment/docker/compose.yaml down
```

## Utilisateur d'émission optionnel

`POST /api/documents` utilise l'authentification BASIC de développement et le
rôle `ISSUER`. Fournir les identifiants au démarrage sans les écrire dans le
dépôt :

```bash
EDUSECURE_USER=teacher \
EDUSECURE_PASSWORD='un-mot-de-passe-local-fort' \
docker compose -f deployment/docker/compose.yaml up --build -d
```

Ces variables créent un utilisateur dans `ApplicationRealm` au démarrage du
conteneur. Ce mécanisme est réservé au développement local et ne remplace pas
l'authentification cible ni un coffre de production.

Pour utiliser un autre port HTTP :

```bash
EDUSECURE_PORT=8081 docker compose -f deployment/docker/compose.yaml up --build -d
```

La configuration Docker est volontairement HTTP pour le développement local.
La configuration TLS/Elytron de production reste un déploiement distinct.

