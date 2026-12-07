package com.winlator.cmod.core.config;

public final class RendererOptionsConfig {
    private RendererOptionsConfig() {}

    public static int toVkPresentMode(String mode) {
        if (mode == null) return 2;
        switch (mode) {
            case "mailbox":
                return 1;
            default:
                return 2;
        }
    }
}
