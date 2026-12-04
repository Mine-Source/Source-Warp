package dev.sourcewarp.playerwarps;

import dev.sourcewarp.model.PlayerWarp;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable-ish description of a search over player warps: text search, filters and sorting.
 * Pure logic (no Bukkit), so the discovery menus, /pwarp and the tests all share one implementation.
 */
public final class WarpQuery {
    public enum Sort {
        /** Default: rating quality combined with recent usage (see {@link Ranking}). */
        RANKING, POPULAR, RECENT, RATING, PRICE, NAME, FAVORITES;

        public Sort next() { Sort[] v = values(); return v[(ordinal() + 1) % v.length]; }

        public static Sort parse(String s, Sort fallback) {
            if (s == null) return fallback;
            String k = s.trim().toUpperCase(Locale.ROOT);
            if (k.equals("RECOMMENDED") || k.equals("TOP")) k = "RANKING"; // names from older configs/menus
            try { return valueOf(k); } catch (IllegalArgumentException e) { return fallback; }
        }
    }

    public String search = "";
    public String category = "";
    /** Minimum average stars (0 = no filter, 1-5). Unrated warps never pass a non-zero filter. */
    public int minStars;
    public double minPrice = 0;
    public double maxPrice = Double.MAX_VALUE;
    public boolean freeOnly;
    public UUID owner;
    public String ownerName = "";
    public Set<Long> onlyIds;
    /** Show only the viewer's favourite warps (the menu fills {@link #onlyIds} from their favourites). */
    public boolean favoritesOnly;
    public Sort sort = Sort.RANKING;
    public boolean ascending;
    public double rankingRatingWeight = 0.55;
    public double rankingUsageWeight = 0.45;

    public WarpQuery copy() {
        WarpQuery q = new WarpQuery();
        q.search = search; q.category = category; q.minStars = minStars;
        q.minPrice = minPrice; q.maxPrice = maxPrice; q.freeOnly = freeOnly; q.owner = owner; q.ownerName = ownerName;
        q.onlyIds = onlyIds; q.favoritesOnly = favoritesOnly; q.sort = sort; q.ascending = ascending;
        q.rankingRatingWeight = rankingRatingWeight; q.rankingUsageWeight = rankingUsageWeight;
        return q;
    }

    /** Case-insensitive match against name, description, owner name and category. */
    private boolean matchesSearch(PlayerWarp w) {
        if (search == null || search.isBlank()) return true;
        String s = search.toLowerCase(Locale.ROOT).trim();
        return w.name.toLowerCase(Locale.ROOT).contains(s)
                || w.description.toLowerCase(Locale.ROOT).contains(s)
                || w.ownerName.toLowerCase(Locale.ROOT).contains(s)
                || w.category.toLowerCase(Locale.ROOT).contains(s);
    }

    public boolean matches(PlayerWarp w) {
        if (onlyIds != null && !onlyIds.contains(w.id)) return false;
        if (owner != null && !owner.equals(w.ownerUuid)) return false;
        if (ownerName != null && !ownerName.isBlank() && !w.ownerName.equalsIgnoreCase(ownerName)) return false;
        if (category != null && !category.isBlank() && !w.category.equalsIgnoreCase(category)) return false;
        if (minStars > 0 && (w.ratingCount == 0 || w.rating() + 1e-9 < minStars)) return false;
        if (freeOnly && w.price > 0) return false;
        if (w.price < minPrice || w.price > maxPrice) return false;
        return matchesSearch(w);
    }

    private Comparator<PlayerWarp> comparator(Map<Long, Double> scores) {
        Comparator<PlayerWarp> c = switch (sort) {
            case RANKING -> Comparator.comparingDouble((PlayerWarp w) -> scores.getOrDefault(w.id, 0.0)).reversed()
                    .thenComparing(Comparator.comparingLong((PlayerWarp w) -> w.recentVisits).reversed())
                    .thenComparing(Comparator.comparingLong((PlayerWarp w) -> w.visits).reversed());
            case POPULAR -> Comparator.comparingLong((PlayerWarp w) -> w.visits).reversed();
            case RECENT -> Comparator.comparingLong((PlayerWarp w) -> w.createdAt).reversed();
            case RATING -> Comparator.comparingDouble(PlayerWarp::rating).reversed()
                    .thenComparing(Comparator.comparingInt((PlayerWarp w) -> w.ratingCount).reversed());
            case PRICE -> Comparator.comparingDouble((PlayerWarp w) -> w.price);
            case NAME -> Comparator.comparing((PlayerWarp w) -> w.name.toLowerCase(Locale.ROOT));
            case FAVORITES -> Comparator.comparingInt((PlayerWarp w) -> w.favoritesCount).reversed();
        };
        // "ascending" flips the natural direction of the chosen sort
        if (ascending) c = c.reversed();
        return c.thenComparingLong(w -> w.id);
    }

    /** Filters and sorts. The input is not modified. Only visible (public, active, not suspended) warps unless {@code includeHidden}. */
    public List<PlayerWarp> run(Collection<PlayerWarp> source, boolean includeHidden) {
        List<PlayerWarp> out = new ArrayList<>();
        long maxRecent = 0;
        for (PlayerWarp w : source) {
            if (!includeHidden && !w.visible()) continue;
            if (w.visible()) maxRecent = Math.max(maxRecent, w.recentVisits); // scale against every public warp, not only the filtered ones
            if (matches(w)) out.add(w);
        }
        Map<Long, Double> scores = new HashMap<>();
        if (sort == Sort.RANKING) {
            for (PlayerWarp w : out) scores.put(w.id, Ranking.score(w, maxRecent, rankingRatingWeight, rankingUsageWeight));
        }
        out.sort(comparator(scores));
        return out;
    }

    /** Number of pages needed for {@code total} elements (at least 1). */
    public static int pageCount(int total, int perPage) {
        return Math.max(1, (total + perPage - 1) / Math.max(1, perPage));
    }

    public static <T> List<T> page(List<T> list, int page, int perPage) {
        int from = Math.max(0, page) * perPage;
        if (from >= list.size()) return List.of();
        return list.subList(from, Math.min(list.size(), from + perPage));
    }
}
