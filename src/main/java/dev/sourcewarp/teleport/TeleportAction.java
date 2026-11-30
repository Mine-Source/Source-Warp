package dev.sourcewarp.teleport;

import java.util.Locale;

/** Kinds of teleport. The lower-case dashed name is the key under {@code actions:} in teleport.yml. */
public enum TeleportAction {
    WARP, PLAYER_WARP, HOME, TPA, RTP, SPAWN, BACK, PORTAL, ADMIN;

    public String configKey() { return name().toLowerCase(Locale.ROOT).replace('_', '-'); }
}
