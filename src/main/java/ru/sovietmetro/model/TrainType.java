package ru.sovietmetro.model;

import java.util.Locale;

/** Типы советских метровагонов: 81-717 (Номерной) и Ема-502. */
public enum TrainType {
    NOMERNOY("81-717", "81-717 «Номерной»"),
    EMA_502("ema-502", "Ема-502");

    private final String id;
    private final String displayName;

    TrainType(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }

    public static TrainType parse(String raw) {
        if (raw == null) return NOMERNOY;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.contains("ema") || low.contains("ема") || low.contains("502")) return EMA_502;
        return NOMERNOY;
    }
}
