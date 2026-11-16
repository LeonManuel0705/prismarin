package net.prismarin.core.api.settings;

public final class SettingUnavailableException extends RuntimeException {

    public SettingUnavailableException(String message) {
        super(message, null, false, false);
    }
}
