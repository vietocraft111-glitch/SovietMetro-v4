package ru.sovietmetro.model;

import org.bukkit.Material;

import java.util.Locale;

/** Стили окраски составов по городам: Москва, Киев, Санкт-Петербург. */
public enum CityStyle {
    MOSCOW("moscow", "Москва (болотно-синий)",
            Material.CYAN_TERRACOTTA, Material.BLUE_CONCRETE, Material.WHITE_CONCRETE, Material.GRAY_CONCRETE),
    KYIV("kyiv", "Киев (сине-жёлтый)",
            Material.BLUE_CONCRETE, Material.BLUE_CONCRETE, Material.YELLOW_CONCRETE, Material.GRAY_CONCRETE),
    SPB("spb", "СПб (тёмно-сине-белый)",
            Material.BLUE_CONCRETE, Material.BLUE_TERRACOTTA, Material.SMOOTH_QUARTZ, Material.LIGHT_GRAY_CONCRETE);

    private final String id;
    private final String displayName;
    private final Material upperBody;
    private final Material lowerBody;
    private final Material stripe;
    private final Material roof;

    CityStyle(String id, String displayName, Material upperBody, Material lowerBody, Material stripe, Material roof) {
        this.id = id;
        this.displayName = displayName;
        this.upperBody = upperBody;
        this.lowerBody = lowerBody;
        this.stripe = stripe;
        this.roof = roof;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public Material upperBody() { return upperBody; }
    public Material lowerBody() { return lowerBody; }
    public Material stripe() { return stripe; }
    public Material roof() { return roof; }

    public static CityStyle parse(String raw) {
        if (raw == null) return MOSCOW;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.startsWith("kiev") || low.startsWith("kyiv") || low.startsWith("киев")) return KYIV;
        if (low.startsWith("spb") || low.startsWith("спб") || low.startsWith("питер")) return SPB;
        return MOSCOW;
    }
}
