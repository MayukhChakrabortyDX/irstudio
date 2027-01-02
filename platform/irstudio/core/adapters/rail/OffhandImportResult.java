package irstudio.core.adapters.rail;

/**
 * Result of attempting to import track settings or bed material from the player's offhand.
 * {@code updatedSettings} is {@code null} if nothing was imported.
 */
public record OffhandImportResult(IRailSettings updatedSettings, String toastMessage) {
}
