package dev.sourcetravel.util;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Carga y formatea los mensajes de messages_es.yml. */
public final class Messages {
    private static final String FILE = "messages_es.yml";
    private final YamlConfiguration yaml;

    public Messages(JavaPlugin plugin) {
        plugin.saveResource(FILE, false);
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), FILE));
        try (InputStream in = plugin.getResource(FILE)) {
            if (in != null) {
                loaded.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "No se pudieron cargar los mensajes por defecto", e);
        }
        this.yaml = loaded;
    }

    public String format(String key, String... kv) {
        String text = raw(key).replace("{prefix}", raw("prefix"));
        for (int i = 0; i + 1 < kv.length; i += 2) {
            text = text.replace("{" + kv[i] + "}", kv[i + 1]);
        }
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    public void send(CommandSender to, String key, String... kv) {
        to.sendMessage(format(key, kv));
    }

    public void actionBar(Player player, String key, String... kv) {
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(format(key, kv)));
    }

    private String raw(String key) {
        String value = yaml.getString(key);
        return value == null ? "&cMensaje no configurado: " + key : value;
    }
}
