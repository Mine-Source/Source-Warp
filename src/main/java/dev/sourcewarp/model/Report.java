package dev.sourcewarp.model;

import java.util.UUID;

public final class Report {
    public enum Status { OPEN, RESOLVED, DISMISSED }

    public long id;
    public long warpId;
    public String warpName;
    public UUID reporterUuid;
    public String reporterName;
    public String reason;
    public long createdAt;
    public Status status = Status.OPEN;
}
