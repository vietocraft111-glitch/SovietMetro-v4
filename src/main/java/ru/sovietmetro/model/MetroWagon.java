package ru.sovietmetro.model;

import io.papermc.paper.entity.TeleportFlag;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/**
 * Один метровагон (81-717 или Ема-502) на 2 независимых тележках.
 * - Передняя и задняя тележки ориентируются по рельсам в своих точках, кузов — по хорде между ними.
 * - Двери разъезжаются наружу от центра проёма (в карманы стен), а не меняются местами.
 * - Трафарет и маршрутоуказатель установлены в передней части кабины (лицом вперёд).
 * - Сидушки в салоне и в кабине подняты так, чтобы игрок сидел НА них, а не внутри.
 * - Внутри салона есть электронное табло станций (TextDisplay).
 */
public final class MetroWagon {
    public static final float BOGIE_HALF_SPAN = 3.2f; // расстояние от центра вагона до каждой из 2 тележек
    public static final float WAGON_LENGTH = 9.6f;

    public static final class Seat {
        public final boolean isDriverCab;
        public final Vector3f localPos;
        public ArmorStand stand;
        public Seat(boolean isDriverCab, Vector3f localPos) {
            this.isDriverCab = isDriverCab;
            this.localPos = localPos;
        }
    }

    private static final class PartRef {
        final BlockDisplay entity;
        final Vector3f baseOffset;
        final Vector3f size;
        final String role; // BODY_UP, BODY_LOW, STRIPE, ROOF, DOOR_L_FWD, DOOR_L_AFT, DOOR_R_FWD, DOOR_R_AFT, HEADLIGHT, INTERIOR_LIGHT, STATIC
        PartRef(BlockDisplay entity, Vector3f baseOffset, Vector3f size, String role) {
            this.entity = entity; this.baseOffset = baseOffset; this.size = size; this.role = role;
        }
    }

    private final Plugin plugin;
    private final UUID trainId;
    public final boolean isHeadWagon;
    public TrainType trainType;
    public CityStyle cityStyle;

    public Location currentLocation;
    public Location frontBogieLoc;
    public Location rearBogieLoc;

    private final List<PartRef> bodyParts = new ArrayList<>();
    private final List<BlockDisplay> frontBogieParts = new ArrayList<>();
    private final List<BlockDisplay> rearBogieParts = new ArrayList<>();
    private final List<Seat> seats = new ArrayList<>();
    private Interaction clickBox;

    // Передний трафарет и маршрутоуказатель (в кабине, спереди вагона!)
    private TextDisplay cabRouteDisplay;
    private TextDisplay cabDestDisplay;
    // Внутреннее табло станций в салоне
    private TextDisplay interiorStationBoard;

    private float leftDoorProgress = 0f;  // 0 = закрыты, 1 = открыты
    private float rightDoorProgress = 0f;

    public MetroWagon(Plugin plugin, UUID trainId, boolean isHeadWagon,
                      TrainType trainType, CityStyle cityStyle, Location spawnLoc) {
        this.plugin = plugin;
        this.trainId = trainId;
        this.isHeadWagon = isHeadWagon;
        this.trainType = trainType;
        this.cityStyle = cityStyle;
        this.currentLocation = spawnLoc.clone();
        this.frontBogieLoc = spawnLoc.clone();
        this.rearBogieLoc = spawnLoc.clone();
        spawnEntities();
    }

    private void spawnEntities() {
        World w = currentLocation.getWorld();
        if (w == null) return;
        NamespacedKey key = new NamespacedKey(plugin, "metro_train_id");
        String tag = trainId.toString();

        // 1. Пол и крыша
        addBodyPart(w, Material.GRAY_CONCRETE, new Vector3f(0f, 0.55f, 0f), new Vector3f(2.6f, 0.18f, WAGON_LENGTH), "STATIC", key, tag);
        addBodyPart(w, cityStyle.roof(), new Vector3f(0f, 3.15f, 0f), new Vector3f(2.65f, 0.22f, WAGON_LENGTH), "ROOF", key, tag);

        // 2. Нижние борта, полоса окраски города и верхние простенки
        for (float side : new float[]{-1.25f, 1.25f}) {
            addBodyPart(w, cityStyle.lowerBody(), new Vector3f(side, 1.05f, 0f), new Vector3f(0.14f, 0.85f, WAGON_LENGTH), "BODY_LOW", key, tag);
            addBodyPart(w, cityStyle.stripe(), new Vector3f(side * 1.02f, 1.52f, 0f), new Vector3f(0.16f, 0.18f, WAGON_LENGTH - 0.1f), "STRIPE", key, tag);
            // Простенки между дверями и окнами
            for (float pz : new float[]{-4.1f, 0.0f, 4.1f}) {
                addBodyPart(w, cityStyle.upperBody(), new Vector3f(side, 2.35f, pz), new Vector3f(0.14f, 1.45f, 1.4f), "BODY_UP", key, tag);
            }
            // Стёкла окон
            for (float wz : new float[]{-2.8f, 2.8f}) {
                addBodyPart(w, Material.BLACK_STAINED_GLASS, new Vector3f(side, 2.25f, wz), new Vector3f(0.08f, 0.95f, 1.1f), "STATIC", key, tag);
            }
        }

        // 3. Двери (по 2 двустворчатых проёма с каждого борта: z = -1.4 и z = +1.4)
        // При открытии передняя створка (FWD) едет вперёд (+Z), задняя (AFT) едет назад (-Z) — В РАЗНЫЕ СТОРОНЫ ОТ ЦЕНТРА!
        for (float dz : new float[]{-1.45f, 1.45f}) {
            // Левый борт (+X)
            addBodyPart(w, cityStyle.upperBody(), new Vector3f(1.22f, 1.80f, dz + 0.30f), new Vector3f(0.10f, 2.10f, 0.58f), "DOOR_L_FWD", key, tag);
            addBodyPart(w, cityStyle.upperBody(), new Vector3f(1.22f, 1.80f, dz - 0.30f), new Vector3f(0.10f, 2.10f, 0.58f), "DOOR_L_AFT", key, tag);
            // Правый борт (-X)
            addBodyPart(w, cityStyle.upperBody(), new Vector3f(-1.22f, 1.80f, dz + 0.30f), new Vector3f(0.10f, 2.10f, 0.58f), "DOOR_R_FWD", key, tag);
            addBodyPart(w, cityStyle.upperBody(), new Vector3f(-1.22f, 1.80f, dz - 0.30f), new Vector3f(0.10f, 2.10f, 0.58f), "DOOR_R_AFT", key, tag);
        }

        // 4. Торцы вагона и морда (81-717 vs Ема-502)
        float frontZ = WAGON_LENGTH * 0.5f;
        float rearZ = -WAGON_LENGTH * 0.5f;
        addBodyPart(w, cityStyle.lowerBody(), new Vector3f(0f, 1.85f, rearZ), new Vector3f(2.55f, 2.55f, 0.16f), "BODY_LOW", key, tag);
        if (isHeadWagon) {
            // Маска кабины впереди (+Z)
            addBodyPart(w, cityStyle.lowerBody(), new Vector3f(0f, 1.15f, frontZ), new Vector3f(2.55f, 1.15f, 0.22f), "BODY_LOW", key, tag);
            addBodyPart(w, Material.BLACK_STAINED_GLASS, new Vector3f(0f, 2.22f, frontZ + 0.02f), new Vector3f(2.15f, 0.95f, 0.14f), "STATIC", key, tag);
            addBodyPart(w, cityStyle.upperBody(), new Vector3f(0f, 2.90f, frontZ), new Vector3f(2.55f, 0.45f, 0.22f), "BODY_UP", key, tag);

            if (trainType == TrainType.EMA_502) {
                // Ема-502: 2 классические круглые фары по бокам + центральная торцевая дверь + гофры
                addBodyPart(w, Material.SEA_LANTERN, new Vector3f(0.85f, 1.15f, frontZ + 0.12f), new Vector3f(0.30f, 0.30f, 0.10f), "HEADLIGHT", key, tag);
                addBodyPart(w, Material.SEA_LANTERN, new Vector3f(-0.85f, 1.15f, frontZ + 0.12f), new Vector3f(0.30f, 0.30f, 0.10f), "HEADLIGHT", key, tag);
                addBodyPart(w, cityStyle.stripe(), new Vector3f(0f, 1.15f, frontZ + 0.10f), new Vector3f(0.60f, 0.95f, 0.06f), "STRIPE", key, tag);
            } else {
                // 81-717 «Номерной»: фирменная чёрная маска с 4 фарами (2-2) и белой V-полосой
                addBodyPart(w, Material.BLACK_CONCRETE, new Vector3f(0f, 1.35f, frontZ + 0.08f), new Vector3f(2.40f, 0.52f, 0.08f), "STATIC", key, tag);
                for (float hx : new float[]{-0.90f, -0.52f, 0.52f, 0.90f}) {
                    addBodyPart(w, Material.SEA_LANTERN, new Vector3f(hx, 1.35f, frontZ + 0.14f), new Vector3f(0.24f, 0.24f, 0.08f), "HEADLIGHT", key, tag);
                }
            }

            // Трафарет маршрута и маршрутоуказатель — В КАБИНЕ, ВПЕРЕДИ ВАГОНА (над лобовым стеклом, лицом вперёд +Z!)
            cabRouteDisplay = spawnText(w, Component.text("01", NamedTextColor.YELLOW), key, tag);
            cabDestDisplay = spawnText(w, Component.text("СОКОЛЬНИКИ", NamedTextColor.WHITE), key, tag);
        } else {
            addBodyPart(w, cityStyle.lowerBody(), new Vector3f(0f, 1.85f, frontZ), new Vector3f(2.55f, 2.55f, 0.16f), "BODY_LOW", key, tag);
        }

        // 5. Свет в салоне (потолочные плафоны) + Сидушки (диваны вдоль стен + кресло машиниста)
        for (float lz : new float[]{-2.5f, 0.0f, 2.5f}) {
            addBodyPart(w, Material.SEA_LANTERN, new Vector3f(0f, 2.98f, lz), new Vector3f(0.45f, 0.10f, 1.2f), "INTERIOR_LIGHT", key, tag);
        }
        // Визуальные диваны салона (высота верха сиденья = 1.05)
        for (float side : new float[]{-0.88f, 0.88f}) {
            addBodyPart(w, Material.BROWN_CONCRETE, new Vector3f(side, 0.85f, 0.0f), new Vector3f(0.55f, 0.40f, 1.6f), "STATIC", key, tag);
            addBodyPart(w, Material.BROWN_CONCRETE, new Vector3f(side, 0.85f, -3.0f), new Vector3f(0.55f, 0.40f, 1.4f), "STATIC", key, tag);
        }
        // Посадочные места (исправлена высота Y = 1.15, чтобы игрок сидел НА сидушке, а не проваливался внутрь!)
        if (isHeadWagon) {
            // Кресло машиниста в кабине (+Z)
            addBodyPart(w, Material.BLACK_CONCRETE, new Vector3f(0f, 0.90f, 3.85f), new Vector3f(0.60f, 0.45f, 0.55f), "STATIC", key, tag);
            seats.add(new Seat(true, new Vector3f(0f, 1.22f, 3.85f)));
        }
        seats.add(new Seat(false, new Vector3f(-0.82f, 1.12f, 0.0f)));
        seats.add(new Seat(false, new Vector3f(0.82f, 1.12f, 0.0f)));
        seats.add(new Seat(false, new Vector3f(-0.82f, 1.12f, -3.0f)));
        seats.add(new Seat(false, new Vector3f(0.82f, 1.12f, -3.0f)));

        for (Seat s : seats) {
            ArmorStand as = w.spawn(currentLocation, ArmorStand.class);
            as.setVisible(false); as.setGravity(false); as.setInvulnerable(true);
            as.setSilent(true); as.setSmall(true); as.setMarker(true); as.setPersistent(false);
            as.getPersistentDataContainer().set(key, PersistentDataType.STRING, tag);
            s.stand = as;
        }

        // 6. Внутреннее электронное табло станций в салоне
        interiorStationBoard = spawnText(w, Component.text("Станция: Депо", NamedTextColor.GOLD), key, tag);

        // 7. Две независимые ходовые тележки (передняя и задняя)
        spawnBogie(w, frontBogieParts, key, tag);
        spawnBogie(w, rearBogieParts, key, tag);

        // 8. Хитбокс для клика ПКМ (посадка / открытие пульта)
        clickBox = w.spawn(currentLocation, Interaction.class);
        clickBox.setInteractionWidth(3.0f);
        clickBox.setInteractionHeight(3.2f);
        clickBox.setResponsive(true);
        clickBox.setGravity(false);
        clickBox.setPersistent(false);
        clickBox.getPersistentDataContainer().set(key, PersistentDataType.STRING, tag);
    }

    private void spawnBogie(World w, List<BlockDisplay> list, NamespacedKey key, String tag) {
        // Рама тележки + 2 колёсные пары (двигаются и поворачиваются по рельсам независимо от кузова!)
        for (float[] spec : new float[][]{
                {0f, 0.30f, 0f, 2.0f, 0.25f, 1.8f},     // рама
                {-0.85f, 0.25f, 0.65f, 0.22f, 0.50f, 0.50f},
                {0.85f, 0.25f, 0.65f, 0.22f, 0.50f, 0.50f},
                {-0.85f, 0.25f, -0.65f, 0.22f, 0.50f, 0.50f},
                {0.85f, 0.25f, -0.65f, 0.22f, 0.50f, 0.50f}
        }) {
            BlockDisplay bd = w.spawn(currentLocation, BlockDisplay.class);
            bd.setBlock((spec[3] > 1.0f ? Material.POLISHED_DEEPSLATE : Material.BLACK_CONCRETE).createBlockData());
            bd.setBillboard(Display.Billboard.FIXED);
            bd.setInterpolationDelay(0); bd.setInterpolationDuration(2); bd.setTeleportDuration(2);
            bd.setGravity(false); bd.setInvulnerable(true); bd.setPersistent(false);
            bd.setTransformation(new Transformation(
                    new Vector3f(spec[0] - spec[3] * 0.5f, spec[1] - spec[4] * 0.5f, spec[2] - spec[5] * 0.5f),
                    new Quaternionf(), new Vector3f(spec[3], spec[4], spec[5]), new Quaternionf()));
            bd.getPersistentDataContainer().set(key, PersistentDataType.STRING, tag);
            list.add(bd);
        }
    }

    private void addBodyPart(World w, Material mat, Vector3f off, Vector3f size, String role, NamespacedKey key, String tag) {
        BlockDisplay bd = w.spawn(currentLocation, BlockDisplay.class);
        bd.setBlock(mat.createBlockData());
        bd.setBillboard(Display.Billboard.FIXED);
        bd.setInterpolationDelay(0); bd.setInterpolationDuration(2); bd.setTeleportDuration(2);
        bd.setGravity(false); bd.setInvulnerable(true); bd.setPersistent(false);
        bd.getPersistentDataContainer().set(key, PersistentDataType.STRING, tag);
        bodyParts.add(new PartRef(bd, off, size, role));
    }

    private TextDisplay spawnText(World w, Component txt, NamespacedKey key, String tag) {
        TextDisplay td = w.spawn(currentLocation, TextDisplay.class);
        td.text(txt);
        td.setBillboard(Display.Billboard.FIXED);
        td.setBackgroundColor(Color.fromARGB(200, 12, 16, 22));
        td.setGravity(false); td.setPersistent(false);
        td.getPersistentDataContainer().set(key, PersistentDataType.STRING, tag);
        return td;
    }

    /** Перекраска вагона в стиль выбранного города на лету. */
    public void applyCityStyle(CityStyle style) {
        this.cityStyle = style;
        for (PartRef pr : bodyParts) {
            if (pr.entity == null || !pr.entity.isValid()) continue;
            switch (pr.role) {
                case "BODY_UP", "DOOR_L_FWD", "DOOR_L_AFT", "DOOR_R_FWD", "DOOR_R_AFT" -> pr.entity.setBlock(style.upperBody().createBlockData());
                case "BODY_LOW" -> pr.entity.setBlock(style.lowerBody().createBlockData());
                case "STRIPE" -> pr.entity.setBlock(style.stripe().createBlockData());
                case "ROOF" -> pr.entity.setBlock(style.roof().createBlockData());
            }
        }
    }

    public void setLights(boolean interiorOn, boolean headlightsOn) {
        for (PartRef pr : bodyParts) {
            if (pr.entity == null || !pr.entity.isValid()) continue;
            if ("INTERIOR_LIGHT".equals(pr.role)) {
                pr.entity.setBlock((interiorOn ? Material.SEA_LANTERN : Material.GRAY_CONCRETE).createBlockData());
            } else if ("HEADLIGHT".equals(pr.role)) {
                pr.entity.setBlock((headlightsOn ? Material.SEA_LANTERN : Material.BLACK_CONCRETE).createBlockData());
            }
        }
    }

    public void updateDisplaysText(String routeNum, String destination, String stationName, boolean doorsOpen) {
        if (cabRouteDisplay != null && cabRouteDisplay.isValid()) {
            cabRouteDisplay.text(Component.text("М-" + routeNum, NamedTextColor.YELLOW));
        }
        if (cabDestDisplay != null && cabDestDisplay.isValid()) {
            cabDestDisplay.text(Component.text(destination.toUpperCase(Locale.ROOT), NamedTextColor.WHITE));
        }
        if (interiorStationBoard != null && interiorStationBoard.isValid()) {
            String status = doorsOpen ? "Двери открыты" : "Осторожно, двери закрываются";
            interiorStationBoard.text(Component.text("[" + routeNum + "] " + stationName + "\n", NamedTextColor.GOLD)
                    .append(Component.text("→ " + destination + " | " + status, NamedTextColor.AQUA)));
        }
    }

    /**
     * Обновляет позиции 2 тележек и кузова вагона.
     * Кузов всегда лежит на прямой между передней и задней тележкой — идеальный вход в повороты!
     */
    public void updatePose(Location frontBogie, Location rearBogie, boolean leftOpen, boolean rightOpen) {
        this.frontBogieLoc = frontBogie.clone();
        this.rearBogieLoc = rearBogie.clone();

        // Плавная анимация дверей
        leftDoorProgress += ((leftOpen ? 1f : 0f) - leftDoorProgress) * 0.25f;
        rightDoorProgress += ((rightOpen ? 1f : 0f) - rightDoorProgress) * 0.25f;

        // Центр кузова = середина между двумя тележками; угол кузова = вектор от задней к передней
        double cx = 0.5 * (frontBogie.getX() + rearBogie.getX());
        double cy = 0.5 * (frontBogie.getY() + rearBogie.getY());
        double cz = 0.5 * (frontBogie.getZ() + rearBogie.getZ());
        double dx = frontBogie.getX() - rearBogie.getX();
        double dz = frontBogie.getZ() - rearBogie.getZ();
        float bodyYaw = (Math.hypot(dx, dz) > 0.05)
                ? (float) Math.toDegrees(Math.atan2(-dx, dz))
                : frontBogie.getYaw();

        this.currentLocation = new Location(frontBogie.getWorld(), cx, cy, cz, bodyYaw, 0f);
        Quaternionf bodyRot = new Quaternionf().rotateY((float) -Math.toRadians(bodyYaw));
        Location baseZero = new Location(frontBogie.getWorld(), cx, cy, cz, 0f, 0f);

        // Обновляем все детали кузова + двери (исправлено направление: FWD -> +Z, AFT -> -Z!)
        for (PartRef pr : bodyParts) {
            if (pr.entity == null || !pr.entity.isValid()) continue;
            float doorShiftZ = switch (pr.role) {
                case "DOOR_L_FWD" -> +0.58f * leftDoorProgress;
                case "DOOR_L_AFT" -> -0.58f * leftDoorProgress;
                case "DOOR_R_FWD" -> +0.58f * rightDoorProgress;
                case "DOOR_R_AFT" -> -0.58f * rightDoorProgress;
                default -> 0f;
            };
            Vector3f locOff = new Vector3f(pr.baseOffset.x, pr.baseOffset.y, pr.baseOffset.z + doorShiftZ);
            Vector3f half = new Vector3f(pr.size.x * 0.5f, pr.size.y * 0.5f, pr.size.z * 0.5f);
            bodyRot.transform(half);
            Vector3f tr = new Vector3f(locOff);
            bodyRot.transform(tr);
            tr.sub(half);

            pr.entity.teleport(baseZero);
            pr.entity.setInterpolationDelay(0);
            pr.entity.setTransformation(new Transformation(tr, bodyRot, pr.size, new Quaternionf()));
        }

        // Обновляем 2 независимые тележки в их собственных точках и с их собственными углами!
        updateBogieEntities(frontBogieParts, frontBogie);
        updateBogieEntities(rearBogieParts, rearBogie);

        // Обновляем передний трафарет и маршрутоуказатель (в кабине, впереди +Z, лицом вперёд!)
        if (cabRouteDisplay != null && cabRouteDisplay.isValid()) {
            Vector3f off = bodyRot.transform(new Vector3f(-0.75f, 2.88f, WAGON_LENGTH * 0.5f + 0.14f));
            cabRouteDisplay.teleport(new Location(frontBogie.getWorld(), cx + off.x, cy + off.y, cz + off.z, bodyYaw, 0f));
        }
        if (cabDestDisplay != null && cabDestDisplay.isValid()) {
            Vector3f off = bodyRot.transform(new Vector3f(0.35f, 2.88f, WAGON_LENGTH * 0.5f + 0.14f));
            cabDestDisplay.teleport(new Location(frontBogie.getWorld(), cx + off.x, cy + off.y, cz + off.z, bodyYaw, 0f));
        }
        // Внутреннее табло станций в салоне (под потолком, видно пассажирам)
        if (interiorStationBoard != null && interiorStationBoard.isValid()) {
            Vector3f off = bodyRot.transform(new Vector3f(0f, 2.62f, 2.6f));
            interiorStationBoard.teleport(new Location(frontBogie.getWorld(), cx + off.x, cy + off.y, cz + off.z, bodyYaw + 180f, 0f));
        }

        // Обновляем сидушки (с сохранением сидящих игроков!)
        for (Seat s : seats) {
            if (s.stand == null || !s.stand.isValid()) continue;
            Vector3f off = bodyRot.transform(new Vector3f(s.localPos));
            Location seatLoc = new Location(frontBogie.getWorld(), cx + off.x, cy + off.y - 0.52, cz + off.z, bodyYaw, 0f);
            s.stand.teleport(seatLoc, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        }

        if (clickBox != null && clickBox.isValid()) clickBox.teleport(baseZero);
    }

    private void updateBogieEntities(List<BlockDisplay> parts, Location bogieLoc) {
        Location bLoc = new Location(bogieLoc.getWorld(), bogieLoc.getX(), bogieLoc.getY(), bogieLoc.getZ(), bogieLoc.getYaw(), 0f);
        for (BlockDisplay bd : parts) {
            if (bd != null && bd.isValid()) bd.teleport(bLoc);
        }
    }

    public boolean seatPlayer(Player player) {
        // Сначала пробуем посадить в кабину (если головной вагон и кабина свободна), иначе на пассажирскую сидушку
        for (Seat s : seats) {
            if (s.stand != null && s.stand.isValid() && s.stand.getPassengers().isEmpty()) {
                s.stand.addPassenger(player);
                player.sendMessage(s.isDriverCab
                        ? "§6Вы заняли кресло машиниста! Откройте пульт: §e/metro panel"
                        : "§aВы сели на пассажирское место в салоне.");
                return true;
            }
        }
        return false;
    }

    public Player getDriver() {
        for (Seat s : seats) {
            if (s.isDriverCab && s.stand != null && !s.stand.getPassengers().isEmpty()) {
                if (s.stand.getPassengers().getFirst() instanceof Player p) return p;
            }
        }
        return null;
    }

    public void remove() {
        for (PartRef pr : bodyParts) if (pr.entity != null && pr.entity.isValid()) pr.entity.remove();
        for (BlockDisplay bd : frontBogieParts) if (bd != null && bd.isValid()) bd.remove();
        for (BlockDisplay bd : rearBogieParts) if (bd != null && bd.isValid()) bd.remove();
        for (Seat s : seats) {
            if (s.stand != null && s.stand.isValid()) {
                for (Entity e : List.copyOf(s.stand.getPassengers())) s.stand.removePassenger(e);
                s.stand.remove();
            }
        }
        if (cabRouteDisplay != null && cabRouteDisplay.isValid()) cabRouteDisplay.remove();
        if (cabDestDisplay != null && cabDestDisplay.isValid()) cabDestDisplay.remove();
        if (interiorStationBoard != null && interiorStationBoard.isValid()) interiorStationBoard.remove();
        if (clickBox != null && clickBox.isValid()) clickBox.remove();
    }
}
