# PDF fingerprinting

`PdfFingerprintService` individualise une copie PDF après watermarking. Il
génère 128 bits avec `SecureRandom`, répète une marque dans le contenu de chaque
page et authentifie son contexte avec HMAC-SHA-256.

Format version 1 :

```text
EDUSECURE-FP:1:<128 bits base64url>:<document UUID>:<distribution UUID>:<HMAC base64url>
```

Le PDF ne contient ni nom ni e-mail étudiant. La clé HMAC dédiée doit contenir
au moins 256 bits, être fournie par le gestionnaire de secrets et ne jamais
être ajoutée à Git ni réutilisée pour l'audit.

`apply` renvoie le PDF et la valeur à enregistrer par le service de
publication. Le moteur n'écrit pas lui-même le registre afin de conserver une
transaction unique publication/distribution/registre. `verify` expose les
verdicts `IDENTIFIED`, `UNKNOWN` et `INCONCLUSIVE`. Une correspondance située
hors des documents autorisés est ramenée à `UNKNOWN` sans divulgation.

## Limites

- La répétition textuelle résiste à la perte d'une page mais pas à une
  rasterisation ou à une suppression volontaire de tous les flux concernés.
- Le HMAC détecte une modification, mais n'empêche pas la transplantation
  complète d'une marque authentique.
- Une identification est une piste de provenance et ne constitue jamais une
  preuve automatique de culpabilité.
- Le registre PostgreSQL, le contrôle de propriété REST, l'audit et la gestion
  transactionnelle seront ajoutés avec le service de publication et la table
  `distribution`, qui n'existent pas encore dans le dépôt.
