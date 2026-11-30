package dev.sourcewarp.messages;

import dev.sourcewarp.config.ConfigManager;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.logging.Logger;

/** Plays configured sounds. Format "NAME;volume;pitch". Unknown names are ignored with one warning. */
public final class Sounds {
    private final ConfigManager config;
    private final Logger log;

    public Sounds(ConfigManager config, Logger log) {
        this.config = config;
        this.log = log;
    }

    public void play(Player p, String event) {
        if (p == null || !p.isOnline()) return;
        String spec = config.sounds().string("sounds." + event);
        if (spec == null || spec.isBlank() || spec.equalsIgnoreCase("none")) return;
        playSpec(p, spec);
    }

    /** Plays a raw spec, e.g. from a menu action {@code [PLAY_SOUND] UI_BUTTON_CLICK;1;1}. */
    public void playSpec(Player p, String spec) {
        String[] parts = spec.split(";");
        String name = parts[0].trim();
        float volume = parts.length > 1 ? parseFloat(parts[1], 1f) : 1f;
        float pitch = parts.length > 2 ? parseFloat(parts[2], 1f) : 1f;
        Sound sound = find(name);
        if (sound == null) {
            log.fine("Unknown sound: " + name);
            return;
        }
        p.playSound(p.getLocation(), sound, volume, pitch);
    }

    private static final dev.sourcewarp.util.RegistryLookup<Sound> LOOKUP = new dev.sourcewarp.util.RegistryLookup<>(Registry.SOUNDS);

    public static Sound find(String name) { return LOOKUP.find(name); }

    private static float parseFloat(String s, float def) {
        try { return Float.parseFloat(s.trim()); } catch (NumberFormatException e) { return def; }
    }
}
