package irstudio.core.adapters.rail;

import java.util.Objects;

/**
 * Result of attempting to import track settings or bed material from the player's offhand.
 * {@code updatedSettings} is {@code null} if nothing was imported.
 */
public final class OffhandImportResult {
    private final IRailSettings updatedSettings;
    private final String toastMessage;

    public OffhandImportResult(IRailSettings updatedSettings, String toastMessage) {
        this.updatedSettings = updatedSettings;
        this.toastMessage = toastMessage;
    }

    public IRailSettings updatedSettings() {
        return updatedSettings;
    }

    public String toastMessage() {
        return toastMessage;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof OffhandImportResult)) return false;
        OffhandImportResult that = (OffhandImportResult) o;
        return Objects.equals(updatedSettings, that.updatedSettings)
                && Objects.equals(toastMessage, that.toastMessage);
    }

    @Override
    public int hashCode() {
        return Objects.hash(updatedSettings, toastMessage);
    }

    @Override
    public String toString() {
        return "OffhandImportResult[updatedSettings=" + updatedSettings
                + ", toastMessage=" + toastMessage + "]";
    }
}
