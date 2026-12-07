# EduSecure — Fiche d'attribution, d'intégrité académique et de suivi des contributions

> **Projet :** EduSecure — Plateforme sécurisée de distribution et de traçabilité de documents pédagogiques  
> **Établissement :** SUP'COM — Groupe 6 — Année universitaire 2026–2027  
> **Encadrant :** Dr. Ing. Mohamed-Bécha KAANICHE  
> **Version :** 3.0 — Projet de mise à jour soumis à validation du trinôme  
> **Dernière mise à jour :** 7 décembre 2026
> **Portée :** phases d'analyse/conception et état technique d'intégration au 07/12/2026

## 1. Objet et principes d'attribution

Cette fiche identifie les responsabilités **par périmètre de travail**, sans prétendre que toutes les fonctionnalités décrites sont terminées. Elle distingue :

- **Validé** : une vérification ou une trace d'exécution identifiable est disponible.
- **Implémenté** : le code ou la configuration existe, mais tous les scénarios de recette ne sont pas démontrés.
- **Partiel** : le résultat existe dans un environnement seulement, ou une preuve manque.
- **Prévu / à vérifier** : responsabilité attribuée sans validation technique suffisante à la date indiquée.

Une attribution de responsabilité n'est **pas** une affirmation d'auteur exclusif. L'historique Git, les revues et les preuves des tests restent les références de traçabilité.

## 2. Membres et responsabilités actuelles

| Membre | Contact | Périmètre principal actuel |
|---|---|---|
| **OUNI Mouhamed Amine** | `mouhamedamine.ouni@supcom.ucar.tn` | Infrastructure Azure/Docker, Java 25/WildFly 42, configuration de domaines locaux, CI/CD, verification & enforcement, mise à jour/rollback, HTTPS/TLS et preuves d'audit. |
| **BEN FADHEL Zayd** | Adresse à confirmer avec l'intéressé | IAM, séparation des API, gestion des identités et rôles, Argon2id sécurisé, contrôles d'accès et tests IAM ; moteurs PDF de watermarking et fingerprinting ; coordination des services FRP existants. |
| **EZZINE Montassar** | Adresse à confirmer avec l'intéressé | Journal d'audit intègre et traçable, gestion des erreurs REST, persistance PostgreSQL, tests associés. |

**Responsabilités partagées :** revue de sécurité, STRIDE/SQUARE, cohérence métier, intégration, revue de code, conformité des tests, préparation de la démonstration, validation des documents et respect de l'intégrité académique.

### 2.1 Travaux des phases 1 et 2 (historique)

Les attributions des premiers livrables décrivaient notamment :

- **Amine :** coordination, architecture générale, middleware Jakarta EE, API REST, chiffrement hybride AES/RSA et frontières de confiance.
- **Zayd :** exigences fonctionnelles et de sécurité, démarche SQUARE, études de watermarking/fingerprinting, critères de vérification et analyse des risques.
- **Montassar :** étude de la stéganographie LSB/PNG, extraction côté navigateur, surfaces d'attaque, STRIDE et scénarios de tests.

Ces contributions **historiques** ne doivent pas être confondues avec la répartition actuelle des implémentations. Les moteurs isolés de watermarking et fingerprinting disposent désormais de tests locaux ; leur intégration publication/registre reste à valider. La stéganographie n'est pas déclarée livrée ici.

## 3. Suivi détaillé — OUNI Mouhamed Amine (SecDevOps)

| ID | Livrable / exigence | État au 01/12/2026 | Preuve ou limite |
|---|---|---|---|
| A1 | VM Ubuntu Azure et services Docker, Java 25 LTS et WildFly | **Partiel — installation fonctionnelle démontrée** | SSH Azure, conteneurs `edusecure-prod-api-1` et `edusecure-prod-web-1` actifs ; `java -version` dans l'API : Temurin 25.0.5.1 LTS ; `JBOSS_HOME=/opt/jboss/wildfly`. Version exacte de WildFly dans le conteneur à relever séparément. |
| A2 | PWA et API servies par WildFly | **Validé localement ; production à adapter/vérifier** | Windows : WildFly 42/Undertow, hôtes virtuels `app.edusecure.local` et `api.edusecure.local`, HTTP 200 en HTTPS :8443. En Azure, l'architecture publiée utilise encore un conteneur Web Nginx distinct. |
| A3 | Domaines locaux dans Windows `hosts` | **Validé** | `127.0.0.1 app.edusecure.local` et `127.0.0.1 api.edusecure.local` ; résolution locale et accès HTTPS :8443 vérifiés. |
| A4 | CI/CD de `main` vers Azure PROD | **Implémenté et exécuté avec succès ; recette complète de mise à jour à préparer** | `ci.yml`, `deploy-azure-prod.yml` ; une exécution de déploiement GitHub Actions du 01/12/2026 réussie ; déploiement d'images par digest. |
| A5 | Fixer les runners sur Ubuntu LTS | **Validé** | Les trois jobs contrôlés déclarent `runs-on: ubuntu-24.04`, non `ubuntu-latest`. |
| A6 | Verification & enforcement avant publication/déploiement | **Implémenté ; blocage de validation CI observé** | Maven/Gitleaks/attestation WAR dans CI ; vérification de l'exécution CI et du SHA, `gh attestation verify`, `diff -r` des fichiers PWA avant publication. Run de déploiement bloqué sur validation CI, étapes ultérieures ignorées ; test négatif distant d'artefact falsifié à consolider. |
| A7 | Tests de mise à jour et rollback | **Partiel** | `deployment/docker/prod/deploy.sh` sauvegarde `.env.prev` et contient un trap ERR de restauration ; fichiers `.env`, `.env.prev` et `.env.rollback-reference` présents sur VM. Preuve complète « release défectueuse → rollback → digest initial + santé restaurée » non fournie. |
| A8 | HTTPS/TLS et SSL Labs | **Partiel** | HTTPS local et tests TLS locaux ; serveur HTTPS local Azure :18443 avec certificat temporaire ; port public 443 occupé par FRP. Domaine public, certificat reconnu et rapport SSL Labs restent à finaliser avec Zayd. |

**Précision :** une réponse `HTTP 200` obtenue avec `curl -k` démontre l'accessibilité HTTPS, **pas** la confiance du certificat. Un domaine `.local` ne permet pas un audit SSL Labs public.

### 3.1 Points à terminer avant le prochain suivi

1. Vérifier et documenter la version précise de WildFly **dans le conteneur Azure**.
2. Démontrer la chaîne complète de mise à jour contrôlée DEV → CI/CD → PROD, avec preuves datées et sans interrompre les autres services.
3. Réaliser un scénario négatif de déploiement et prouver un rollback fonctionnel **sur environnement isolé** ; confirmer le retour à la version initiale par digest et health check.
4. Réconcilier la consigne de frontend par WildFly avec l'architecture **de production** (actuellement Nginx pour la PWA).
5. Définir un domaine public, le routage avec FRP (ports 80/443 déjà utilisés), installer un certificat reconnu et conserver le rapport SSL Labs.
6. Conserver les preuves des tests négatifs d'enforcement dans GitHub Actions, en complément des vérifications locales.

## 4. Autres lots — responsabilités et validation séparée

### 4.1 BEN FADHEL Zayd — IAM et accès

Périmètre attribué : séparation de l'API métier et de l'API IAM, gestion des comptes et rôles, hachage des mots de passe avec **Argon2id** selon une configuration sûre, contrôle des autorisations et protections anti-IDOR/BOLA. Les mécanismes de jetons et leur validation doivent être documentés dans les livrables IAM. **État de livraison : à confirmer avec les tests et commits de Zayd.**

Argon2id doit être évalué avec paramètres de mémoire/temps/parallélisme justifiés, sel aléatoire par mot de passe, vérification sûre, politique de secrets et tests de résistance adaptés ; la présence de la dépendance seule ne suffit pas à valider la sécurité.

Le 7 décembre 2026, les modules PDF isolés ont été complétés avec validation
structurelle (10 MiB, 100 pages), watermark commun configurable, fingerprint
aléatoire de 128 bits authentifié par HMAC-SHA-256, extraction, trois verdicts
et tests synthétiques. La preuve locale est un `mvn clean verify` Java 25
réussi. Le registre PostgreSQL, les routes REST, les contrôles de propriété, la
PWA et les campagnes de robustesse restent des livrables d'intégration ; aucun
succès global des phases 14 ou 16 n'est revendiqué.

### 4.2 EZZINE Montassar — audit et persistance

Périmètre attribué : audit append-only et détection d'altération (chaînage cryptographique), gestion des réponses d'erreur REST compatibles RFC 9457, persistance PostgreSQL, validation et tests. **État : implémentations rapportées sur branche de travail ; intégration, revue et résultats des tests à confirmer** avant de les déclarer validés sur `main`.

## 5. Preuves de vérification et liens

| Élément | Référence |
|---|---|
| Dépôt du projet | https://github.com/amounaamine222432-create/edusecure-jakartaee-pwa |
| CI Java/tests/attestation/Gitleaks | `.github/workflows/ci.yml` |
| Validation et déploiement Azure | `.github/workflows/deploy-azure-prod.yml` |
| Déploiement Docker et rollback | `deployment/docker/prod/deploy.sh` |
| Configuration des services Docker PROD | `deployment/docker/prod/compose.yaml` |
| Déploiement réussi (01/12/2026) | https://github.com/amounaamine222432-create/edusecure-jakartaee-pwa/actions/runs/46734882233 |
| Déploiement bloqué par échec de validation CI | https://github.com/amounaamine222432-create/edusecure-jakartaee-pwa/actions/runs/46733732235 |
| Environnement local | Fichier `hosts` de Windows, sorties `curl -k`, `jboss-cli` et configuration Undertow conservées séparément |
| HTTPS local Azure | Tests et preuves sur VM ; rapport SSL Labs public non encore produit |

Les données de test et les captures locales doivent être archivées en évitant toute divulgation de jetons, clés privées, fichiers `.env` ou informations d'authentification.

## 6. Intégrité académique et usage de l'IA

Les membres s'engagent à comprendre, relire, justifier et tester les contributions. Aucun code, tableau, schéma ou texte emprunté à un autre groupe ne peut être présenté sans attribution appropriée. Les bibliothèques, standards et documentations externes doivent être référencés. Aucun statut « PASS » ou « livré » n'est attribué sans trace suffisante.

L'assistance IA peut comprendre la structuration des livrables, la reformulation, les propositions de code et de tests, la revue de risques, les diagrammes et les scripts d'automatisation. Les choix finaux et l'exécution des tests restent sous responsabilité humaine. Les estimations **historiques**, proposées pour les anciens livrables, sont conservées ci-dessous sans les présenter comme des mesures :

| Livrable historique | Estimation déclarative IA existante | État de mesure |
|---|---:|---|
| Phase 1A — Cahier des charges | 20 % | Proposition non mesurée |
| Phase 1B — Besoins et exigences de sécurité/SRE | 25 % | Proposition non mesurée |
| Phase 2 — Cahier conceptuel | 30 % | Proposition non mesurée |
| Phase de déploiement/CI/CD et contributions récentes | À déclarer individuellement | Pas de pourcentage inventé |

Les formulations de prompts dans les versions précédentes étaient des **synthèses reformulées**, et non des transcriptions exhaustives. Le trinôme doit compléter la déclaration réelle d'assistance IA pour les travaux récents avant validation académique.

## 7. Approbation et signatures

**Cette version 3.0 est un projet de mise à jour. Aucune approbation, signature électronique ou consentement des collègues n'est présumé.** Les confirmations des versions antérieures relèvent de leur contexte et ne valent pas signature de cette révision.

| Membre | Validation de la v3.0 | Date / signature |
|---|---|---|
| OUNI Mouhamed Amine | À confirmer | — |
| BEN FADHEL Zayd | À confirmer | — |
| EZZINE Montassar | À confirmer | — |

## 8. Historique des révisions

| Date | Version | Motif |
|---|---|---|
| 11/11/2026 | 1.0 | Attribution initiale et engagements d'intégrité académique. |
| 15/11/2026 | 2.0 | Harmonisation des phases 1 et 2, déclaration IA et suivi des livrables. |
| 01/12/2026 | 3.0 — projet | Actualisation des lots SecDevOps, IAM et audit/persistance ; séparation entre preuves acquises et éléments restant à valider ; rectification de l'adresse universitaire d'Amine. |
| 07/12/2026 | 3.0 — projet | Ajout de la preuve isolée des moteurs PDF de watermarking et fingerprinting, sans déclarer l'intégration terminée. |

---

**EduSecure — SUP'COM, trinôme n° 6.** La validation finale de l'attribution et des contributions demeure collective.
