package dev.sourcewarp.integrations;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * Thin WorldGuard wrapper. This class is only loaded when WorldGuard is installed (see {@link Integrations}),
 * so a missing plugin never causes a NoClassDefFoundError elsewhere.
 */
public final class WorldGuardHook {

    /** True when the player is allowed to enter the location according to the ENTRY flag. */
    public boolean canEnter(Player player, Location loc) {
        try {
            LocalPlayer lp = WorldGuardPlugin.inst().wrapPlayer(player);
            RegionQuery q = container().createQuery();
            return q.testState(BukkitAdapter.adapt(loc), lp, Flags.ENTRY);
        } catch (RuntimeException | LinkageError e) {
            return true; // never block teleports because of an integration failure
        }
    }

    /** True when any region covers the location (used by RTP to avoid claims). */
    public boolean inAnyRegion(Location loc) {
        try {
            RegionQuery q = container().createQuery();
            return !q.getApplicableRegions(BukkitAdapter.adapt(loc)).getRegions().isEmpty();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private static RegionContainer container() {
        return WorldGuard.getInstance().getPlatform().getRegionContainer();
    }
}
