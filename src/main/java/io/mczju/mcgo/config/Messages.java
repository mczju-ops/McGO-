package io.mczju.mcgo.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * messages.yml 的只读快照 + 缺省键合并。
 *
 * <p>所有玩家可见文案都从 messages.yml 读取；升级时只补缺失键，不覆盖服主已改的文本。
 * 占位符用 MiniMessage 的 {@code {name}}，由 {@link #get(String, String...)} 替换。
 */
public final class Messages {

    private final JavaPlugin plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private volatile FileConfiguration config;

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        FileConfiguration loaded = YamlConfiguration.loadConfiguration(file);
        // 只补充缺失键，保留现场已改文案。
        try (var stream = plugin.getResource("messages.yml")) {
            if (stream != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(stream, StandardCharsets.UTF_8));
                boolean changed = false;
                for (String key : defaults.getKeys(true)) {
                    if (!defaults.isConfigurationSection(key) && !loaded.isSet(key)) {
                        loaded.set(key, defaults.get(key));
                        changed = true;
                    }
                }
                if (changed) {
                    loaded.save(file);
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("合并 messages.yml 缺省键失败：" + e.getMessage());
        }
        this.config = loaded;
    }

    public Component get(String key, TagResolver... resolvers) {
        String raw = raw(key);
        if (raw == null) {
            return Component.text(key);
        }
        return miniMessage.deserialize(raw, resolvers);
    }

    /** 简单 {name} 占位符；参数按 key, value 成对传入。 */
    public Component text(String key, String... replacements) {
        String raw = raw(key);
        if (raw == null) {
            return Component.text(key);
        }
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            raw = raw.replace("{" + replacements[i] + "}", replacements[i + 1]);
        }
        return miniMessage.deserialize(raw);
    }

    public String raw(String key) {
        FileConfiguration snapshot = config;
        if (snapshot == null) {
            return null;
        }
        String raw = snapshot.getString(key);
        return raw == null || raw.isBlank() ? null : raw;
    }

    public void send(CommandSender sender, String key, TagResolver... resolvers) {
        sender.sendMessage(get(key, resolvers));
    }
}
