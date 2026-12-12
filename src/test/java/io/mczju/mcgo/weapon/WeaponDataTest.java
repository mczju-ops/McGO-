package io.mczju.mcgo.weapon;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeaponDataTest {

    @Test
    void awitherHeadshotIsTwo() {
        File file = new File("docs/data/weapons.yml");
        assertTrue(file.isFile(), "缺少 docs/data/weapons.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection awither = yaml.getConfigurationSection("weapons.awither");
        assertNotNull(awither, "缺少 weapons.awither");
        assertEquals(2.0, awither.getDouble("headshot"), 0.0001);
        assertEquals(9, yaml.getInt("meta.data-version"));
    }

    @Test
    void balancePricesAndCategoriesAreApplied() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new File("docs/data/weapons.yml"));
        assertEquals(3900, yaml.getInt("weapons.bridgekeeper.price"));
        assertEquals(1300, yaml.getInt("weapons.vindicator.price"));
        assertEquals(1500, yaml.getInt("weapons.minec10.price"));
        assertEquals(1700, yaml.getInt("weapons.pillager90.price"));
        assertEquals(2300, yaml.getInt("weapons.furnance.price"));
        assertEquals("SHOTGUN", yaml.getString("weapons.fortune.category"));
        assertEquals("FAKE", yaml.getString("weapons.sculk.scope"));
    }
}
