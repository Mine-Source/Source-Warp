package dev.sourcewarp.economy;

import java.util.UUID;

/** Used when Vault or an economy provider is missing: every operation is refused safely. */
public final class NoEconomyBackend implements EconomyBackend {
    @Override public boolean available() { return false; }
    @Override public boolean has(UUID player, double amount) { return false; }
    @Override public boolean withdraw(UUID player, double amount) { return false; }
    @Override public boolean deposit(UUID player, double amount) { return false; }
    @Override public String format(double amount) { return String.valueOf(amount); }
}
