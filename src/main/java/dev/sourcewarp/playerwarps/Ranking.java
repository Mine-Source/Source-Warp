package dev.sourcewarp.playerwarps;

import dev.sourcewarp.model.PlayerWarp;

/**
 * Default ordering of the player-warp explorer. Pure maths (no Bukkit), shared by the menus and the unit tests.
 * <p>
 * score = ratingWeight &times; <i>quality</i> + usageWeight &times; <i>usage</i>, both in [0, 1]:
 * <ul>
 *   <li><b>quality</b>: Bayesian average of the 1-5 star ratings, so one lucky 5&#9733; vote cannot beat a warp with
 *       fifty 4.8&#9733; votes. A warp without ratings starts at a neutral value.</li>
 *   <li><b>usage</b>: visits inside the recent window (7 days by default) on a logarithmic scale relative to the busiest
 *       warp, so a huge outlier does not flatten everybody else, and old fame fades as the window moves.</li>
 * </ul>
 */
public final class Ranking {
    private Ranking() { }

    /** Rating every warp starts with, as if it had {@link #PRIOR_WEIGHT} votes of this value. */
    public static final double PRIOR_MEAN = 3.0;
    public static final double PRIOR_WEIGHT = 3.0;

    /** Quality in [0, 1]: Bayesian-smoothed star average mapped from 1..5 to 0..1. */
    public static double quality(int ratingSum, int ratingCount) {
        double bayes = (PRIOR_MEAN * PRIOR_WEIGHT + Math.max(0, ratingSum)) / (PRIOR_WEIGHT + Math.max(0, ratingCount));
        return clamp01((bayes - 1.0) / 4.0);
    }

    /** Usage in [0, 1]: log-scaled recent visits relative to the busiest warp. */
    public static double usage(long recentVisits, long maxRecentVisits) {
        if (maxRecentVisits <= 0 || recentVisits <= 0) return 0;
        return clamp01(Math.log1p(recentVisits) / Math.log1p(maxRecentVisits));
    }

    public static double score(PlayerWarp w, long maxRecentVisits, double ratingWeight, double usageWeight) {
        double total = Math.max(1e-9, ratingWeight + usageWeight);
        return (ratingWeight * quality(w.ratingSum, w.ratingCount) + usageWeight * usage(w.recentVisits, maxRecentVisits)) / total;
    }

    private static double clamp01(double v) { return v < 0 ? 0 : Math.min(v, 1); }
}
