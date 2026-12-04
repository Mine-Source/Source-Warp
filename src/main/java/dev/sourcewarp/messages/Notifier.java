package dev.sourcewarp.messages;

import dev.sourcewarp.config.Cfg;
import dev.sourcewarp.config.ConfigManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.Map;

/** Delivers an event through the channels (chat/actionbar/title) enabled for it in config.yml. */
public final class Notifier {
    private final ConfigManager config;
    private final Messages messages;
    private final Sounds sounds;

    public Notifier(ConfigManager config, Messages messages, Sounds sounds) {
        this.config = config;
        this.messages = messages;
        this.sounds = sounds;
    }

    public Messages messages() { return messages; }
    public Sounds sounds() { return sounds; }

    /**
     * @param event     config key under notifications.* (also used as sound key if it exists in sounds.yml)
     * @param messageKey message to show in chat / actionbar
     */
    public void notify(Player p, String event, String messageKey, Map<String, String> vars) {
        Cfg c = config.main();
        String base = "notifications." + event + ".";
        boolean chat = !c.has(base + "chat") || c.bool(base + "chat");
        boolean bar = c.has(base + "actionbar") && c.bool(base + "actionbar");
        boolean title = c.has(base + "title") && c.bool(base + "title");
        if (chat) messages.sendVars(p, messageKey, vars);
        if (bar) p.sendActionBar(messages.render(p, messageKey, vars));
        if (title) {
            String tk = "titles." + event + ".title";
            String sk = "titles." + event + ".subtitle";
            Component t = messages.raw(p, tk) == null ? Component.empty() : messages.render(p, tk, vars);
            Component s = messages.raw(p, sk) == null ? Component.empty() : messages.render(p, sk, vars);
            p.showTitle(Title.title(t, s, Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(1800), Duration.ofMillis(500))));
        }
        sounds.play(p, event);
    }

    public void notify(Player p, String event, String messageKey, Object... kv) {
        notify(p, event, messageKey, Messages.vars(kv));
    }

    public void error(Player p, String messageKey, Object... kv) {
        messages.send(p, messageKey, kv);
        sounds.play(p, "error");
    }

    public void success(Player p, String messageKey, Object... kv) {
        messages.send(p, messageKey, kv);
        sounds.play(p, "success");
    }
}
