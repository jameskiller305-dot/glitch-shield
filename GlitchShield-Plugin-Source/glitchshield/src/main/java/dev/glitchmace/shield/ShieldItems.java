package dev.glitchmace.shield;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public final class ShieldItems {
    private final GlitchShieldPlugin plugin;
    private final NamespacedKey markerKey;

    public ShieldItems(GlitchShieldPlugin plugin) {
        this.plugin = plugin;
        this.markerKey = new NamespacedKey(plugin, "glitch_shield");
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    public ItemStack create() {
        ItemStack item = new ItemStack(Material.SHIELD);
        ItemMeta meta = item.getItemMeta();

        meta.displayName(Component.text("Glitch Shield", NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false)
                .decoration(TextDecoration.BOLD, true));
        meta.lore(List.of(
                line("The Firewall of a Broken Reality", NamedTextColor.DARK_PURPLE),
                Component.empty(),
                line("It does not stop the glitch.", NamedTextColor.GRAY),
                line("It contains it.", NamedTextColor.GRAY),
                Component.empty(),
                line("[F] Cast selected ability", NamedTextColor.DARK_GRAY),
                line("[Shift + F] Cycle ability", NamedTextColor.DARK_GRAY)
        ));

        NamespacedKey model = NamespacedKey.fromString(
                plugin.getConfig().getString("item.model", "glitchmace:glitch_shield"));
        if (model != null) {
            meta.setItemModel(model);
        }
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(markerKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isGlitchShield(ItemStack item) {
        if (item == null || item.getType() != Material.SHIELD || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(markerKey, PersistentDataType.BYTE);
    }
}
