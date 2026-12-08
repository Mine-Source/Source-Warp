package dev.sourcewarp.economy;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.UUID;

/** Vault-backed economy. Resolved lazily so late-registering economy plugins are picked up. */
public final class VaultBackend implements EconomyBackend {
    private Economy economy;

    private Economy eco() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            economy = null;
            return null;
        }
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        Economy registered = rsp == null ? null : rsp.getProvider();
        // Do not retain a provider after it is unregistered/replaced (e.g. Source-Economy reload).
        if (economy != registered) economy = registered;
        return economy;
    }

    @Override public boolean available() { return eco() != null; }

    @Override public boolean has(UUID player, double amount) {
        Economy e = eco();
        return e != null && e.has(offline(player), amount);
    }

    @Override public boolean withdraw(UUID player, double amount) {
        Economy e = eco();
        if (e == null) return false;
        EconomyResponse r = e.withdrawPlayer(offline(player), amount);
        return r != null && r.transactionSuccess();
    }

    @Override public boolean deposit(UUID player, double amount) {
        Economy e = eco();
        if (e == null) return false;
        EconomyResponse r = e.depositPlayer(offline(player), amount);
        return r != null && r.transactionSuccess();
    }

    @Override public String format(double amount) {
        Economy e = eco();
        return e != null ? e.format(amount) : String.valueOf(amount);
    }

    private static OfflinePlayer offline(UUID id) { return Bukkit.getOfflinePlayer(id); }
}
