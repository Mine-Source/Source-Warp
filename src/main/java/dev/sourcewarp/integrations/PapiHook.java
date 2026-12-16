package dev.sourcewarp.integrations;

import dev.sourcewarp.core.SourceWarpPlugin;

/**
 * Keeps PlaceholderAPI types out of the main plugin class and owns the expansion lifecycle.
 * This class is loaded only after PlaceholderAPI has been detected as enabled.
 */
public final class PapiHook {
    private static SourceWarpExpansion expansion;

    private PapiHook() { }

    public static boolean register(SourceWarpPlugin plugin) {
        if (expansion != null) return true;
        try {
            SourceWarpExpansion candidate = new SourceWarpExpansion(plugin);
            if (!candidate.register()) {
                plugin.getLogger().warning("PlaceholderAPI is installed but the SourceWarp expansion could not be registered.");
                return false;
            }
            expansion = candidate;
            return true;
        } catch (RuntimeException | LinkageError ex) {
            plugin.getLogger().warning("PlaceholderAPI integration failed safely: " + ex.getClass().getSimpleName());
            return false;
        }
    }

    public static void unregister() {
        SourceWarpExpansion current = expansion;
        expansion = null;
        if (current != null) {
            try {
                current.unregister();
            } catch (RuntimeException | LinkageError ignored) {
                // The optional provider may already be shutting down.
            }
        }
    }
}
