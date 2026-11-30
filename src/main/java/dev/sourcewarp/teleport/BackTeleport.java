package dev.sourcewarp.teleport;

import dev.sourcewarp.core.SourceWarpPlugin;
import dev.sourcewarp.storage.BackRepository;
import org.bukkit.entity.Player;

/** Shared by /back and the back menu so both behave identically. */
public final class BackTeleport {
    private BackTeleport() { }

    /** @param index 0 = most recent location */
    public static void go(SourceWarpPlugin plugin, Player p, int index) {
        if (!p.hasPermission("sourcewarp.back.use")) { plugin.notifier().error(p, "general.no-permission"); return; }
        BackRepository.Entry e = plugin.back().get(p, index);
        if (e == null) { plugin.notifier().error(p, "back.none"); return; }
        if (BackManager.REASON_DEATH.equals(e.reason()) && plugin.config().teleport().bool("back.death-requires-permission")
                && !p.hasPermission("sourcewarp.back.death")) {
            plugin.notifier().error(p, "back.death-denied");
            return;
        }
        plugin.teleport().start(TeleportRequest.of(p, TeleportAction.BACK)
                .name(e.location().shortText())
                .to(e.location())
                .onSuccess(l -> plugin.back().remove(p, e)));
    }
}
