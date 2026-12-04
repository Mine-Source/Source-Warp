package dev.sourcewarp.integrations;

import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The only class that touches the PlaceholderAPI classes while formatting menu text. It is loaded lazily and only after
 * {@link Integrations#placeholderApi()} returned true, so a server without PlaceholderAPI never links against it.
 * <p>
 * Every expanded value is escaped, so a placeholder that returns text such as {@code <click:run_command:...>} (for
 * example a player-controlled nickname) is shown literally instead of being parsed as MiniMessage.
 */
public final class PapiBridge {
    private static final Pattern TOKEN = Pattern.compile("%[A-Za-z0-9_]{2,64}%");

    private PapiBridge() { }

    public static String apply(Player player, String text) {
        if (text == null || text.indexOf('%') < 0) return text;
        Matcher m = TOKEN.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = PlaceholderAPI.setPlaceholders(player, m.group());
            if (value == null) value = m.group();
            value = value.replace("§", "");
            m.appendReplacement(out, Matcher.quoteReplacement(MiniMessage.miniMessage().escapeTags(value)));
        }
        m.appendTail(out);
        return out.toString();
    }
}
