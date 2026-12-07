package tn.supcom.edusecure.watermark;

import java.util.Objects;
import java.util.Set;

public record WatermarkOptions(
        String provenance,
        Set<Integer> pages,
        float opacity,
        float rotationDegrees,
        float fontSize) {

    public WatermarkOptions {
        if (provenance == null || provenance.isBlank()
                || provenance.length() > 120
                || provenance.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid provenance");
        }
        pages = Set.copyOf(Objects.requireNonNull(pages, "pages"));
        if (pages.stream().anyMatch(page -> page == null || page < 1)) {
            throw new IllegalArgumentException("Page numbers are one-based");
        }
        if (!Float.isFinite(opacity) || opacity < 0.15f || opacity > 0.25f) {
            throw new IllegalArgumentException("Opacity must be between 0.15 and 0.25");
        }
        if (!Float.isFinite(rotationDegrees)
                || rotationDegrees < -180f || rotationDegrees > 180f) {
            throw new IllegalArgumentException("Invalid rotation");
        }
        if (!Float.isFinite(fontSize) || fontSize < 8f || fontSize > 96f) {
            throw new IllegalArgumentException("Font size must be between 8 and 96");
        }
    }

    public static WatermarkOptions allPages(String provenance) {
        return new WatermarkOptions(provenance, Set.of(), 0.20f, 45f, 36f);
    }

    boolean targets(int oneBasedPage) {
        return pages.isEmpty() || pages.contains(oneBasedPage);
    }
}
