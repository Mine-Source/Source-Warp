package dev.sourcewarp.teleport;

import dev.sourcewarp.model.LocationData;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Everything the central {@link TeleportService} needs to run one teleport. Build with {@link #of}. */
public final class TeleportRequest {
    public final Player player;
    public final TeleportAction action;

    /** Destination resolved lazily at execution time (so a moved/deleted target is handled). Returning null aborts. */
    Supplier<Location> destination;
    /** Static destination (alternative to {@link #destination}); the world is looked up when executing. */
    LocationData staticDestination;

    String destinationName = "";
    double price;
    UUID payee;
    double feePercent;
    boolean discountable = true;
    String txType = "TELEPORT";
    String txRef = "";
    /** Cooldown key; defaults to the action key. */
    String cooldownKey;
    /** Cooldown seconds; -1 = take from teleport.yml. */
    int cooldownSeconds = -1;
    boolean skipSafety;
    boolean skipWarmup;
    boolean skipCooldown;
    boolean silentSuccess;
    /** Last-moment validation. Return false to abort (the validator tells the player why). */
    BooleanSupplier validator = () -> true;
    /** Called after a successful teleport on the main thread. */
    Consumer<Location> onSuccess = l -> { };
    /** Called when the teleport did not happen (cancelled, unsafe, payment...). */
    Runnable onFailure = () -> { };
    /** Called on the main thread after a paid teleport completed and the payment was committed (e.g. to credit warp earnings). */
    Consumer<dev.sourcewarp.economy.EconomyService.Charge> onPaid = c -> { };

    private TeleportRequest(Player player, TeleportAction action) {
        this.player = player;
        this.action = action;
    }

    public static TeleportRequest of(Player player, TeleportAction action) { return new TeleportRequest(player, action); }

    public TeleportRequest to(LocationData d) { this.staticDestination = d; return this; }
    public TeleportRequest to(Supplier<Location> s) { this.destination = s; return this; }
    public TeleportRequest name(String n) { this.destinationName = n; return this; }
    public TeleportRequest price(double p, UUID payee, double feePercent, String txType, String txRef) {
        this.price = p; this.payee = payee; this.feePercent = feePercent; this.txType = txType; this.txRef = txRef; return this;
    }
    public TeleportRequest discountable(boolean b) { this.discountable = b; return this; }
    public TeleportRequest cooldown(String key, int seconds) { this.cooldownKey = key; this.cooldownSeconds = seconds; return this; }
    public TeleportRequest skipSafety(boolean b) { if (b) this.skipSafety = true; return this; }
    public TeleportRequest skipSafety() { this.skipSafety = true; return this; }
    public TeleportRequest skipWarmup() { this.skipWarmup = true; return this; }
    public TeleportRequest skipCooldown() { this.skipCooldown = true; return this; }
    public TeleportRequest silent() { this.silentSuccess = true; return this; }
    public TeleportRequest validate(BooleanSupplier v) { this.validator = v; return this; }
    public TeleportRequest onSuccess(Consumer<Location> c) { this.onSuccess = c; return this; }
    public TeleportRequest onFailure(Runnable r) { this.onFailure = r; return this; }
    public TeleportRequest onPaid(Consumer<dev.sourcewarp.economy.EconomyService.Charge> c) { this.onPaid = c; return this; }
}
