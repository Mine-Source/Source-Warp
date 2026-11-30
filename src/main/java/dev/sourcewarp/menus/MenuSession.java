package dev.sourcewarp.menus;

import dev.sourcewarp.playerwarps.WarpQuery;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One open menu. It is the {@link InventoryHolder} of its inventory, which is how the click listener recognises
 * SourceWarp menus without relying on titles. Only touched from the main thread.
 */
public final class MenuSession implements InventoryHolder {

    /** What a slot does when clicked: its definition plus the variables of the entity it shows. */
    public record Bound(MenuDefinition.ItemDef def, Map<String, String> vars) { }

    /** A menu to return to with BACK. */
    public record Frame(String menu, List<String> args, int page, WarpQuery query) { }

    public final MenuDefinition def;
    public final Player player;
    public final List<String> args;
    public int page;
    public int pages = 1;
    /** Browse state (filters / sort) for list menus; shared with the filter menus opened from here. */
    public WarpQuery query;
    public Inventory inventory;
    /** Set when another menu replaced this one, so the close event does not run close-actions or clear the history. */
    public boolean replaced;
    /** Set when the menu is closed on purpose to ask for chat input; the navigation history is kept. */
    public boolean keepHistory;
    /** Variables of the context entity (warp, home, portal...) refreshed on every render. */
    public Map<String, String> ctx = new HashMap<>();
    public final Map<Integer, Bound> bound = new HashMap<>();
    public BukkitTask animation;
    /** Result of an asynchronous source (reports, transactions...), null while loading. */
    public List<?> asyncData;
    public boolean asyncRequested;

    public MenuSession(MenuDefinition def, Player player, List<String> args) {
        this.def = def;
        this.player = player;
        this.args = args;
    }

    public String arg(int i) { return i < args.size() ? args.get(i) : ""; }

    @Override
    public Inventory getInventory() { return inventory; }
}
