package dev.sourcewarp.model;

import java.util.UUID;

/** One ledger line. {@code status} is COMPLETED, ROLLED_BACK or FAILED. */
public record Transaction(long id, long timestamp, String type, UUID payer, UUID payee,
                          double amount, double fee, String ref, String status) { }
