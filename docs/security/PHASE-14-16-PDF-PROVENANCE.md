# Phases 14 et 16 — provenance des PDF

## Inventaire initial

Les modules Maven `edusecure-watermark` et `edusecure-fingerprint` existaient
sans source, test ni dépendance. Le dépôt ne contient actuellement ni service
de publication, ni entité `distribution`, ni stockage du contenu documentaire,
ni interface enseignant de publication. Le validateur commun contrôlait
uniquement la taille maximale de 10 MiB.

L'implémentation isolée utilise PDFBox 3.0.5 et fournit des contrats appelables
directement par le futur service de publication. Aucun endpoint public autonome
de marquage n'a été créé.

## Chaîne isolée implémentée

```text
PDF <= 10 MiB et <= 100 pages
  -> validation structurelle PDFBox
  -> provenance commune configurable sur les pages ciblées
  -> 128 bits aléatoires par distribution
  -> marque v1 répétée et HMAC-SHA-256 dans le contenu PDF
  -> PDF individualisé + valeur destinée au registre
```

Tous les traitements sont effectués en mémoire. Les services ne journalisent
ni contenu PDF, ni fingerprint, ni clé et ne créent pas de fichier temporaire.

## Format fingerprint v1

La représentation canonique signée est encodée en US-ASCII :

```text
EDUSECURE-FP|1|<fingerprint-base64url>|<document-uuid>|<distribution-uuid>
```

La marque contenue dans le PDF ajoute le tag HMAC-SHA-256 en Base64 URL sans
remplissage. Les UUID utilisent la représentation canonique minuscule de Java.
La valeur aléatoire fait exactement 16 octets. La clé HMAC est dédiée et fait
au minimum 32 octets.

## Vérification et non-divulgation

La vérification exige un registre fourni par l'appelant et l'ensemble des
documents auxquels l'acteur a déjà accès :

| Situation | Verdict | Données retournées |
|---|---|---|
| Tag valide, registre cohérent, document autorisé | `IDENTIFIED` | entrée du registre |
| Tag valide sans entrée | `UNKNOWN` | aucune |
| Entrée connue mais document non autorisé | `UNKNOWN` | aucune |
| Marque absente, multiple, altérée ou registre contradictoire | `INCONCLUSIVE` | aucune |

L'API future doit réserver cette opération aux enseignants, vérifier la
propriété avant l'appel et auditer acteur, action UTC, ressource et verdict.

## Matrice de preuve isolée

| Exigence | Test | Environnement | Attendu | Obtenu | État |
|---|---|---|---|---|---|
| PDF réel, 10 MiB, 100 pages | `rejectsFakeOversizedAndTooLongPdf` | Java 25 / PDFBox 3.0.5 | rejets contrôlés | rejets contrôlés | PASS |
| Marque sur pages ciblées | `addsSameProvenanceToEveryPageAndPreservesOriginalText`, `onlyMarksSelectedOneBasedPages` | Java 25 / JUnit | flux présent, contenu conservé | vérifié sur portrait, rotation et paysage | PASS |
| Fingerprint 128 bits distinct | `createsDistinct128BitFingerprintsInsideEveryPage` | Java 25 / JUnit | 16 octets et copies distinctes | vérifié | PASS |
| Trois verdicts et anti-divulgation | tests `identifies...`, `returnsUnknown...`, `returnsInconclusive...`, `hidesKnown...` | Java 25 / JUnit | matrice respectée | vérifié | PASS |
| Clé HMAC dédiée minimale | `requiresDedicated256BitHmacKey` | Java 25 / JUnit | moins de 32 octets refusé | vérifié | PASS |
| Publication, RBAC, registre SQL, audit | test d'intégration à créer | environnement intégré | transaction atomique et anti-IDOR | composants absents du dépôt | TODO |
| Édition, retrait, impression, rasterisation, collusion | campagne V-05/V-06 à créer | environnement de robustesse | taux documenté | non mesuré | TODO |

Commande vérifiée le 7 décembre 2026 :

```bash
docker run --rm -v "$PWD:/workspace" -w /workspace \
  maven:3.9.11-eclipse-temurin-25 \
  mvn --batch-mode --no-transfer-progress -f backend/pom.xml \
  -pl edusecure-watermark,edusecure-fingerprint -am test
```

Résultat : `BUILD SUCCESS`, 28 tests, aucun échec. Cette preuve est isolée. Les
marqueurs de réussite des phases 14 et 16 ne sont pas déclarés tant que les
tests intégrés et les campagnes de robustesse ne sont pas terminés.
