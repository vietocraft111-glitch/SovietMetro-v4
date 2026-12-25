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
        // Посадочные места (исправлена высота Y = 1.15,
