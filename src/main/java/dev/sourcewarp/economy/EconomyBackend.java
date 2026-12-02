package dev.sourcewarp.economy;

import java.util.UUID;

/** Minimal economy abstraction. The Vault implementation lives in {@link VaultBackend}; tests use a fake. */
public interface EconomyBackend {
    boolean available();
    boolean has(UUID player, double amount);
    boolean withdraw(UUID player, double amount);
    boolean deposit(UUID player, double amount);
    String format(double amount);
}
