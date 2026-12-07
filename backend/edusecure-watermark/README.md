# PDF watermarking

`PdfWatermarkService` ajoute une provenance commune au contenu de chaque page
ciblée. Le service travaille uniquement en mémoire et renvoie un nouveau
tableau d'octets : il ne crée aucun fichier clair permanent.

## Contrat

```java
byte[] marked = new PdfWatermarkService().apply(
        sourcePdf,
        WatermarkOptions.allPages("SUP'COM - TEACHER")
);
```

`WatermarkOptions` utilise des numéros de page commençant à 1. Un ensemble de
pages vide cible toutes les pages. Les valeurs par défaut sont une opacité de
20 %, une rotation de 45 degrés et une police de 36 points. L'opacité est
limitée à l'intervalle de conception 15–25 %.

Avant tout traitement, `PdfConstraints` contrôle la signature réelle `%PDF-`,
une taille de 1 octet à 10 MiB, un nombre de pages de 1 à 100 et refuse les PDF
chiffrés. PDFBox parse ensuite la structure complète ; une simple extension de
fichier ne suffit donc pas.

## Limites

- La marque est un calque texte visible et non un tatouage DCT/DWT.
- Une personne disposant d'un éditeur PDF peut retirer ou remplacer le flux.
- L'impression, la rasterisation et le recadrage peuvent dégrader ou supprimer
  la marque ; ces transformations doivent encore être mesurées sur les
  fixtures d'intégration.
- L'autorisation enseignant/propriétaire relève du service de publication, pas
  de ce moteur sans état.
