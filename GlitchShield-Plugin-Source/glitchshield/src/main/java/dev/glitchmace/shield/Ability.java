package dev.glitchmace.shield;

import net.kyori.adventure.text.format.NamedTextColor;

public enum Ability {
    ERROR_REFLECTION("Error Reflection", "error-reflection", NamedTextColor.AQUA),
    SYSTEM_CRASH("System Crash", "system-crash", NamedTextColor.RED),
    DATA_CORRUPTION("Data Corruption", "data-corruption", NamedTextColor.LIGHT_PURPLE),
    FIREWALL("Firewall (Ultimate)", "firewall", NamedTextColor.GOLD);

    private final String display;
    private final String key;
    private final NamedTextColor color;

    Ability(String display, String key, NamedTextColor color) {
        this.display = display;
        this.key = key;
        this.color = color;
    }

    public String display() { return display; }
    public String key() { return key; }
    public NamedTextColor color() { return color; }

    public Ability next() {
        Ability[] all = values();
        return all[(ordinal() + 1) % all.length];
    }
}
