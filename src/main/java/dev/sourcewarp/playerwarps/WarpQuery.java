package dev.sourcewarp.playerwarps;

import dev.sourcewarp.model.PlayerWarp;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Immutable-ish description of a search over player warps: text search, filters and sorting.
 * Pure logic (no Bukkit), so the discovery menus, /pwarp and the tests all share one implementation.
 */
public final class WarpQuery {
    public enum Sort {
        POPULAR, RECENT, RATING, PRICE, NAME, FAVORITES, RECOMMENDED;

        public Sort next() { Sort[] v = values(); return v[(ordinal() + 1) % v.length]; }

        public static Sort parse(String s, Sort fallback) {
            if (s == null) return fallback;
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return fallback; }
        }
    }

    public String search = "";
    public String category = "";
    public boolean shopsOnly;
    public Set<String> shopCategories = Set.of();
    public double minPrice = 0;
    public double maxPrice = Double.MAX_VALUE;
    public boolean freeOnly;
    public UUID owner;
    public String ownerName = "";
    public Set<Long> onlyIds;
    public Sort sort = Sort.POPULAR;
    public boolean ascending;
    public double recommendedMinRating = 4.0;
    public long recommendedMinVisits = 5;

    public WarpQuery copy() {
        WarpQuery q = new WarpQuery();
        q.search = search; q.category = category; q.shopsOnly = shopsOnly; q.shopCategories = shopCategories;
        q.minPrice = minPrice; q.maxPrice = maxPrice; q.freeOnly = freeOnly; q.owner = owner; q.ownerName = ownerName;
        q.onlyIds = onlyIds; q.sort = sort; q.ascending = ascending;
        q.recommendedMinRating = recommendedMinRating; q.recommendedMinVisits = recommendedMinVisits;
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
        if (shopsOnly && !shopCategories.contains(w.category.toLowerCase(Locale.ROOT))) return false;
        if (freeOnly && w.price > 0) return false;
        if (w.price < minPrice || w.price > maxPrice) return false;
        if (sort == Sort.RECOMMENDED && (w.rating() < recommendedMinRating || w.visits < recommendedMinVisits)) return false;
        return matchesSearch(w);
    }

    /** Popularity-weighted rating used by the "recommended" sort. */
    static double score(PlayerWarp w) { return w.rating() * Math.log(w.visits + 2.0); }

    private Comparator<PlayerWarp> comparator() {
        Comparator<PlayerWarp> c = switch (sort) {
            case POPULAR -> Comparator.comparingLong((PlayerWarp w) -> w.visits).reversed();
            case RECENT -> Comparator.comparingLong((PlayerWarp w) -> w.createdAt).reversed();
            case RATING -> Comparator.comparingDouble(PlayerWarp::rating).reversed()
                    .thenComparing(Comparator.comparingInt((PlayerWarp w) -> w.ratingCount).reversed());
            case PRICE -> Comparator.comparingDouble((PlayerWarp w) -> w.price);
            case NAME -> Comparator.comparing((PlayerWarp w) -> w.name.toLowerCase(Locale.ROOT));
            case FAVORITES -> Comparator.comparingInt((PlayerWarp w) -> w.favoritesCount).reversed();
            case RECOMMENDED -> Comparator.comparingDouble(WarpQuery::score).reversed();
        };
        // "ascending" flips the natural direction of the chosen sort
        if (ascending) c = c.reversed();
        return c.thenComparingLong(w -> w.id);
    }

    /** Filters and sorts. The input is not modified. Only visible (public, active, not suspended) warps unless {@code includeHidden}. */
    public List<PlayerWarp> run(Collection<PlayerWarp> source, boolean includeHidden) {
        List<PlayerWarp> out = new ArrayList<>();
        for (PlayerWarp w : source) {
            if (!includeHidden && !w.visible()) continue;
            if (matches(w)) out.add(w);
        }
        out.sort(comparator());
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
