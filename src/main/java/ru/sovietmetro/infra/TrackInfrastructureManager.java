package ru.sovietmetro.infra;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ru.sovietmetro.SovietMetroPlugin;
import ru.sovietmetro.track.RailNavigator;

import java.util.*;

/**
 * Инфраструктура метро:
 * - Контактный рельс 825В (ставится ровно в 2 блоках по горизонтали от рельс)
 * - Тоннельные светофоры АЛС-АРС (ставятся ровно в 2 блоках по горизонтали от рельс)
 * - Маркеры станций (обновляют табло внутри вагонов)
 * - Турникеты (проход за 5 копеек = Золотой самородок)
 */
public final class TrackInfrastructureManager {
    public static final class StationMarker {
        public final Location location;
        public final String name;
        public final String platformSide;
        public StationMarker(Location location, String name, String platformSide) {
            this.location = location; this.name = name; this.platformSide = platformSide;
        }
    }

    public static final class TunnelSignal {
        public final Location location;
        public boolean red;
        public final BlockDisplay pole;
        public final BlockDisplay lamp;
        public TunnelSignal(Location location, boolean red, BlockDisplay pole, BlockDisplay lamp) {
            this.location = location; this.red = red; this.pole = pole; this.lamp = lamp;
        }
        public void updateVisual() {
            if (lamp != null && lamp.isValid()) {
                lamp.setBlock((red ? Material.RED_CONCRETE : Material.LIME_CONCRETE).createBlockData());
            }
        }
    }

    public static final class Turnstile {
        public final Location location;
        public final BlockDisplay body;
        public final Interaction clickBox;
        public int openTicks;
        public Turnstile(Location location, BlockDisplay body, Interaction clickBox) {
            this.location = location; this.body = body; this.clickBox = clickBox;
        }
    }

    private final SovietMetroPlugin plugin;
    private final List<Location> contactRails = new ArrayList<>();
    private final List<BlockDisplay> staticDisplays = new ArrayList<>();
    private final List<StationMarker> stations = new ArrayList<>();
    private final List<TunnelSignal> signals = new ArrayList<>();
    private final List<Turnstile> turnstiles = new ArrayList<>();
    private int tickCount;

    public TrackInfrastructureManager(SovietMetroPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Вычисляет точку ровно в 2 блоках по горизонтали от рельс, на которых стоит игрок.
     * Возвращает null, если игрок не стоит на рельсах!
     */
    public Location computeOffsetFromRail(Player player, boolean leftSide) {
        Block rail = RailNavigator.findRailUnder(player.getLocation());
        if (rail == null) return null;

        // Выравниваем направление взгляда по 4 осям (север/юг/восток/запад)
        float yaw = ((player.getLocation().getYaw() % 360f) + 360f) % 360f;
        int fx = 0, fz = 0;
        if (yaw >= 315 || yaw < 45) fz = 1;       // Юг (+Z)
        else if (yaw >= 45 && yaw < 135) fx = -1; // Запад (-X)
        else if (yaw >= 135 && yaw < 225) fz = -1;// Север (-Z)
        else fx = 1;                              // Восток (+X)

        // Перпендикуляр по горизонтали: правый = (-fz, fx), левый = (fz, -fx)
        int sx = leftSide ? fz : -fz;
        int sz = leftSide ? -fx : fx;

        return new Location(rail.getWorld(), rail.getX() + 0.5 + sx * 2.0, rail.getY(), rail.getZ() + 0.5 + sz * 2.0, yaw, 0f);
    }

    /** Устанавливает секцию контактного рельса 825В в 2 блоках по горизонтали от рельс. */
    public boolean placeContactRail(Player player, boolean leftSide) {
        Location loc = computeOffsetFromRail(player, leftSide);
        if (loc == null) return false;
        World w = loc.getWorld();
        BlockDisplay railBeam = w.spawn(loc, BlockDisplay.class);
        railBeam.setBlock(Material.YELLOW_CONCRETE.createBlockData());
        railBeam.setBillboard(Display.Billboard.FIXED);
        railBeam.setTransformation(new Transformation(
                new Vector3f(-0.12f, 0.15f, -0.5f),
                new Quaternionf().rotateY((float) -Math.toRadians(loc.getYaw())),
                new Vector3f(0.24f, 0.22f, 1.0f),
                new Quaternionf()));
        railBeam.setGravity(false);
        railBeam.setPersistent(false);
        contactRails.add(loc);
        staticDisplays.add(railBeam);
        return true;
    }

    /** Устанавливает тоннельный светофор АЛС-АРС в 2 блоках по горизонтали от рельс. */
    public boolean placeSignal(Player player, boolean leftSide, boolean startRed) {
        Location loc = computeOffsetFromRail(player, leftSide);
        if (loc == null) return false;
        World w = loc.getWorld();
        BlockDisplay pole = w.spawn(loc, BlockDisplay.class);
        pole.setBlock(Material.GRAY_CONCRETE.createBlockData());
        pole.setBillboard(Display.Billboard.FIXED);
        pole.setTransformation(new Transformation(new Vector3f(-0.10f, 0f, -0.10f), new Quaternionf(), new Vector3f(0.20f, 2.8f, 0.20f), new Quaternionf()));
        pole.setGravity(false);
        pole.setPersistent(false);

        BlockDisplay lamp = w.spawn(loc, BlockDisplay.class);
        lamp.setBlock((startRed ? Material.RED_CONCRETE : Material.LIME_CONCRETE).createBlockData());
        lamp.setBillboard(Display.Billboard.FIXED);
        lamp.setTransformation(new Transformation(new Vector3f(-0.18f, 2.35f, -0.18f), new Quaternionf(), new Vector3f(0.36f, 0.45f, 0.36f), new Quaternionf()));
        lamp.setGravity(false);
        lamp.setPersistent(false);

        signals.add(new TunnelSignal(loc, startRed, pole, lamp));
        staticDisplays.add(pole);
        staticDisplays.add(lamp);
        return true;
    }

    public boolean toggleNearestSignal(Location loc) {
        TunnelSignal best = null;
        double bestSq = 25.0;
        for (TunnelSignal s : signals) {
            if (!s.location.getWorld().equals(loc.getWorld())) continue;
            double dSq = s.location.distanceSquared(loc);
            if (dSq < bestSq) { bestSq = dSq; best = s; }
        }
        if (best == null) return false;
        best.red = !best.red;
        best.updateVisual();
        return true;
    }

    public void addStation(Location loc, String name, String side) {
        stations.add(new StationMarker(loc.clone(), name, side));
    }

    public void placeTurnstile(Location loc) {
        World w = loc.getWorld();
        BlockDisplay body = w.spawn(loc, BlockDisplay.class);
        body.setBlock(Material.RED_CONCRETE.createBlockData());
        body.setTransformation(new Transformation(new Vector3f(-0.35f, 0f, -0.2f), new Quaternionf(), new Vector3f(0.7f, 1.1f, 0.4f), new Quaternionf()));
        body.setGravity(false);
        body.setPersistent(false);

        Interaction box = w.spawn(loc, Interaction.class);
        box.setInteractionWidth(0.9f);
        box.setInteractionHeight(1.2f);
        box.setResponsive(true);
        box.setPersistent(false);
        turnstiles.add(new Turnstile(loc.clone(), body, box));
        staticDisplays.add(body);
    }

    public boolean handleTurnstileClick(Player p, Entity clicked) {
        for (Turnstile t : turnstiles) {
            if (t.clickBox != null && t.clickBox.getUniqueId().equals(clicked.getUniqueId())) {
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getType() == Material.GOLD_NUGGET) {
                    if (hand.getAmount() > 1) hand.setAmount(hand.getAmount() - 1);
                    else p.getInventory().setItemInMainHand(null);
                    t.openTicks = 60;
                    t.body.setBlock(Material.LIME_CONCRETE.createBlockData());
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.4f);
                    p.sendMessage(Component.text("Оплачено (5 копеек). Проходите!", NamedTextColor.GREEN));
                } else {
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
                    p.sendMessage(Component.text("Опустите 5 копеек (Золотой самородок) в турникет!", NamedTextColor.RED));
                }
                return true;
            }
        }
        return false;
    }

    /** Проверяет наличие питания 825В от контактного рельса рядом с составом (радиус 5 блоков). */
    public boolean hasContactPowerNear(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        for (Location cr : contactRails) {
            if (cr.getWorld().equals(loc.getWorld()) && cr.distanceSquared(loc) <= 25.0) return true;
        }
        return false;
    }

    /** Проверяет, горит ли рядом красный сигнал светофора (радиус 4.5 блока). */
    public boolean isRedSignalNear(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        for (TunnelSignal s : signals) {
            if (s.red && s.location.getWorld().equals(loc.getWorld()) && s.location.distanceSquared(loc) <= 20.25) {
                return true;
            }
        }
        return false;
    }

    public StationMarker findStationNear(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        for (StationMarker st : stations) {
            if (st.location.getWorld().equals(loc.getWorld()) && st.location.distanceSquared(loc) <= 36.0) {
                return st;
            }
        }
        return null;
    }

    public int contactRailCount() { return contactRails.size(); }
    public int signalCount() { return signals.size(); }
    public int stationCount() { return stations.size(); }

    public void tick() {
        tickCount++;
        for (Turnstile t : turnstiles) {
            if (t.openTicks > 0 && --t.openTicks == 0 && t.body != null && t.body.isValid()) {
                t.body.setBlock(Material.RED_CONCRETE.createBlockData());
            }
        }
        // Удар током 825В при касании контактного рельса игроком
        if (tickCount % 10 == 0 && !contactRails.isEmpty()) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.isInsideVehicle() || p.getGameMode() == GameMode.CREATIVE) continue;
                Location pl = p.getLocation();
                for (Location cr : contactRails) {
                    if (cr.getWorld().equals(pl.getWorld()) && cr.distanceSquared(pl) < 0.85) {
                        p.damage(3.0);
                        p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, cr.clone().add(0, 0.3, 0), 8, 0.2, 0.2, 0.2, 0.05);
                        p.sendActionBar(Component.text("⚡ ОПАСНО! КОНТАКТНЫЙ РЕЛЬС 825В!", NamedTextColor.RED));
                        break;
                    }
                }
            }
        }
    }

    public void clearAll() {
        for (BlockDisplay bd : staticDisplays) if (bd != null && bd.isValid()) bd.remove();
        for (Turnstile t : turnstiles) if (t.clickBox != null && t.clickBox.isValid()) t.clickBox.remove();
        staticDisplays.clear();
        contactRails.clear();
        signals.clear();
        stations.clear();
        turnstiles.clear();
    }
}
