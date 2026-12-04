package dev.sourcewarp.integrations;

import dev.sourcewarp.core.SourceWarpPlugin;

/**
 * Indirection that keeps the PlaceholderAPI classes out of {@link SourceWarpPlugin}: the expansion class is only
 * loaded when this method runs, which only happens after PlaceholderAPI was detected.
 */
public final class PapiHook {
    private PapiHook() { }

    public static void register(SourceWarpPlugin plugin) {
        if (!new SourceWarpExpansion(plugin).register()) {
            plugin.getLogger().warning("PlaceholderAPI is installed but the SourceWarp expansion could not be registered.");
        }
    }
}
