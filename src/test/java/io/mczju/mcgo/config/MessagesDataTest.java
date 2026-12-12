package io.mczju.mcgo.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesDataTest {

    @Test
    void messagesContainUiKeys() {
        File file = new File("src/main/resources/messages.yml");
        assertTrue(file.isFile(), "缺少 messages.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String key : new String[]{
                "shop.title", "shop.tab.trail", "shop.tab.hit", "shop.tab.knife", "shop.tab.zombie",
                "shop.status.buy", "shop.confirm.buy",
                "loadout.title", "settings.title",
                "weapon.lore.description", "weapon.lore.damage", "weapon.lore.hint-scope",
                "match.sidebar.title", "match.sidebar.roles.spectator",
                "kill.prefix", "kill.self", "kill.headshot",
                "feedback.spectator-chat", "team.red", "team.blue"
        }) {
            assertNotNull(yaml.getString(key), "缺少文案键：" + key);
        }
    }
}
