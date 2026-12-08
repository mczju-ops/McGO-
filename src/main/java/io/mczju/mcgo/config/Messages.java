package io.mczju.mcgo.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

/**
 * messages.yml 的只读快照。
 *
 * <p>所有玩家可见文案都走这里，禁止在命令/监听器里硬编码中文。
 * 占位符使用 MiniMessage 的 {@link TagResolver}，例如 {@code Placeholder.unparsed("room", name)}。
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
        this.config = YamlConfiguration.loadConfiguration(file);
    }

    public Component get(String key, TagResolver... resolvers) {
        String raw = config == null ? null : config.getString(key);
        if (raw == null || raw.isBlank()) {
            return Component.text("缺少文案：" + key);
        }
        return miniMessage.deserialize(raw, resolvers);
    }

    public void send(CommandSender sender, String key, TagResolver... resolvers) {
        sender.sendMessage(get(key, resolvers));
    }
}
