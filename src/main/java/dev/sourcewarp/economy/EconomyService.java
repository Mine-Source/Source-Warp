package dev.sourcewarp.economy;

import dev.sourcewarp.model.Transaction;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

/**
 * Transactional wrapper around an {@link EconomyBackend}.
 * <p>
 * A payment is taken with {@link #charge}: the payer is debited first, then the payee credited; if the credit
 * fails the debit is reversed. The caller then performs the real action (teleport, creating a warp...) and calls
 * {@link Charge#commit()} on success or {@link Charge#rollback()} on failure. Each charge settles exactly once,
 * so a double call can never refund or record twice.
 * Must be used from the main thread (Vault is not thread-safe).
 */
public final class EconomyService {

    public interface Ledger { void record(Transaction t); }

    public enum Failure { NONE, UNAVAILABLE, INSUFFICIENT, FAILED }

    public record Result(Failure failure, Charge charge) {
        public boolean ok() { return failure == Failure.NONE; }
    }

    private final EconomyBackend backend;
    private final Ledger ledger;
    private final Logger log;
    private final LongSupplier clock;

    public EconomyService(EconomyBackend backend, Ledger ledger, Logger log, LongSupplier clock) {
        this.backend = backend;
        this.ledger = ledger;
        this.log = log;
        this.clock = clock;
    }

    public boolean available() { return backend.available(); }
    public String format(double amount) { return backend.format(amount); }

    public boolean canAfford(UUID player, double amount) {
        return amount <= 0 || backend.has(player, amount);
    }

    public static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    /** Applies a percentage discount (0-100) and rounds to cents. */
    public static double discounted(double base, int discountPercent) {
        int d = Math.max(0, Math.min(100, discountPercent));
        return round2(base * (100 - d) / 100.0);
    }

    public static double feeOf(double amount, double feePercent) {
        double p = Math.max(0, Math.min(100, feePercent));
        return round2(amount * p / 100.0);
    }

    /**
     * Debits {@code amount} from {@code payer}; credits {@code amount - fee} to {@code payee} (null = server sink).
     */
    public Result charge(UUID payer, UUID payee, double amount, double feePercent, String type, String ref) {
        amount = round2(amount);
        if (amount <= 0) return new Result(Failure.NONE, new Charge(this, payer, payee, 0, 0, type, ref, true));
        if (!backend.available()) return new Result(Failure.UNAVAILABLE, null);
        if (!backend.has(payer, amount)) return new Result(Failure.INSUFFICIENT, null);

        double fee = payee == null ? amount : feeOf(amount, feePercent);
        double payeeAmount = payee == null ? 0 : round2(amount - fee);

        if (!backend.withdraw(payer, amount)) return new Result(Failure.FAILED, null);
        if (payee != null && payeeAmount > 0 && !backend.deposit(payee, payeeAmount)) {
            // Compensate: the payer must never lose money without the payee receiving it.
            if (!backend.deposit(payer, amount)) {
                log.severe("Could not refund " + amount + " to " + payer + " after a failed payout (" + type + " " + ref + ")");
            }
            record(type, payer, payee, amount, fee, ref, "FAILED");
            return new Result(Failure.FAILED, null);
        }
        return new Result(Failure.NONE, new Charge(this, payer, payee, amount, fee, type, ref, false));
    }

    /** Pays a player from the server (refunds, rewards). Returns false when it could not be paid. */
    public boolean pay(UUID to, double amount, String type, String ref) {
        amount = round2(amount);
        if (amount <= 0) return true;
        if (!backend.available() || !backend.deposit(to, amount)) return false;
        record(type, null, to, amount, 0, ref, "COMPLETED");
        return true;
    }

    private void record(String type, UUID payer, UUID payee, double amount, double fee, String ref, String status) {
        try {
            ledger.record(new Transaction(0, clock.getAsLong(), type, payer, payee, amount, fee, ref, status));
        } catch (RuntimeException e) {
            log.warning("Could not record transaction: " + e.getMessage());
        }
    }

    /** A pending payment. Call exactly one of {@link #commit()} / {@link #rollback()}. */
    public static final class Charge {
        private final EconomyService owner;
        private final UUID payer, payee;
        private final double amount, fee;
        private final String type, ref;
        private final boolean free;
        private final AtomicBoolean settled = new AtomicBoolean();

        Charge(EconomyService owner, UUID payer, UUID payee, double amount, double fee, String type, String ref, boolean free) {
            this.owner = owner; this.payer = payer; this.payee = payee; this.amount = amount;
            this.fee = fee; this.type = type; this.ref = ref; this.free = free;
        }

        public double amount() { return amount; }
        public double fee() { return fee; }
        public double payeeAmount() { return payee == null ? 0 : EconomyService.round2(amount - fee); }
        public boolean isFree() { return free; }
        public boolean settled() { return settled.get(); }

        public void commit() {
            if (!settled.compareAndSet(false, true) || free) return;
            owner.record(type, payer, payee, amount, fee, ref, "COMPLETED");
        }

        public void rollback() {
            if (!settled.compareAndSet(false, true) || free) return;
            EconomyBackend b = owner.backend;
            if (payee != null && payeeAmount() > 0 && !b.withdraw(payee, payeeAmount())) {
                owner.log.warning("Rollback: could not take " + payeeAmount() + " back from " + payee + " (" + type + " " + ref + ")");
            }
            if (!b.deposit(payer, amount)) {
                owner.log.severe("Rollback: could not refund " + amount + " to " + payer + " (" + type + " " + ref + ")");
            }
            owner.record(type, payer, payee, amount, fee, ref, "ROLLED_BACK");
        }
    }
}
