package io.mczju.mcgo.economy;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopDataTest {

    @Test
    void shopYamlHasCompleteItems() {
        File file = new File("docs/data/shop.yml");
        assertTrue(file.isFile(), "缺少 docs/data/shop.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection items = yaml.getConfigurationSection("items");
        assertNotNull(items, "shop.yml 缺少 items");
        assertTrue(items.getKeys(false).size() >= 40, "商品数量过少");
        for (String id : items.getKeys(false)) {
            ConfigurationSection item = items.getConfigurationSection(id);
            assertNotNull(item, "商品 " + id);
            String category = item.getString("category");
            assertNotNull(category, "商品 " + id + " 缺 category");
            assertNotNull(item.getString("name"), "商品 " + id + " 缺 name");
            assertNotNull(item.getString("tier"), "商品 " + id + " 缺 tier");
            assertNotNull(item.getString("description"), "商品 " + id + " 缺 description");
            assertTrue(item.contains("price"), "商品 " + id + " 缺 price");
            if ("TRAIL".equals(category) || "HIT".equals(category)) {
                assertNotNull(item.getString("particle"), "商品 " + id + " 缺 particle");
            }
            if ("KNIFE".equals(category)) {
                assertNotNull(item.getString("material"), "商品 " + id + " 缺 material");
            }
            if ("ZOMBIE".equals(category)) {
                String name = item.getString("name");
                String description = item.getString("description");
                assertFalse(name.contains("·"), "生化角色商品名不应带技能名：" + name);
                assertFalse(description.startsWith("右键："), "生化角色描述不应以“右键：”开头");
                assertTrue(description.contains("："), "生化角色描述应以技能名开头：" + description);
            }
        }
    }
}
