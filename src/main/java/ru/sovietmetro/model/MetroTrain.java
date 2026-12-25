package ru.sovietmetro.model;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import ru.sovietmetro.SovietMetroPlugin;
import ru.sovietmetro.infra.TrackInfrastructureManager;
import ru.sovietmetro.track.RailNavigator;

import java.util.*;

/** Состав метро: питание ТОЛЬКО от контактного рельса 825В, 2 тележки на вагон, АЛС-АРС и табло станций. */
public final class MetroTrain {
    public enum ControllerPos {
        EMERGENCY_BRAKE("Экстренный тормоз", -0.055),
        BRAKE("Тормоз", -0.022),
        COAST("Выбег (0)", 0.0),
        DRIVE_1("Ход-1", 0.012),
        DRIVE_2("Ход-2", 0.024);

        public final String label;
        public final double accel;
        ControllerPos(String label, double accel) { this.label = label; this.accel = accel; }
    }

    public final UUID id = UUID.randomUUID();
    private final SovietMetroPlugin plugin;
    public final List<MetroWagon> wagons = new ArrayList<>();
    private final List<Location> pathHistory = new ArrayList<>();

    public TrainType trainType;
    public CityStyle cityStyle;
    public ControllerPos controller = ControllerPos.COAST;
    public double speed = 0.0;
    public boolean hasPower825V = true;

    public boolean leftDoorsOpen = false;
    public boolean rightDoorsOpen = false;
    public boolean interiorLightsOn = true;
    public boolean headlightsOn = true;
    public String routeNumber = "01";
    public String destination = "Сокольники";
    public String currentStation = "Депо";

    private int tickCounter = 0;

    public MetroTrain(SovietMetroPlugin plugin, Location headSpawn, int wagonCount,
                      TrainType trainType, CityStyle cityStyle, String routeNumber, String destination) {
        this.plugin = plugin;
        this.trainType = trainType;
        this.cityStyle = cityStyle;
        this.routeNumber = routeNumber;
        this.destination = destination;

        int count = Math.max(1, Math.min(8, wagonCount));
        double yawRad = Math.toRadians(headSpawn.getYaw());
        double dirX = -Math.sin(yawRad);
        double dirZ = Math.cos(yawRad);

        // Заполняем начальную историю пути с шагом 0.25 блока назад от головы состава
        double totalLen = count * (MetroWagon.WAGON_LENGTH + 0.8) + 6.0;
        int steps = (int) Math.ceil(totalLen / 0.25);
        for (int i = 0; i <= steps; i++) {
            double back = i * 0.25;
            pathHistory.add(new Location(headSpawn.getWorld(),
                    headSpawn.getX() - dirX * back, headSpawn.getY(), headSpawn.getZ() - dirZ * back,
                    headSpawn.getYaw(), 0f));
        }

        for (int i = 0; i < count; i++) {
            double centerDist = i * (MetroWagon.WAGON_LENGTH + 0.8) + MetroWagon.BOGIE_HALF_SPAN;
            Location wLoc = samplePath(centerDist);
            MetroWagon wagon = new MetroWagon(plugin, id, i == 0, trainType, cityStyle, wLoc);
            wagon.updateDisplaysText(routeNumber, destination, currentStation, false);
            wagons.add(wagon);
        }
        updateWagonPoses();
    }

    public Location getHeadLocation() {
        return pathHistory.isEmpty() ? null : pathHistory.getFirst();
    }

    public Player getDriver() {
        return wagons.isEmpty() ? null : wagons.getFirst().getDriver();
    }

    public void repaint(CityStyle newStyle) {
        this.cityStyle = newStyle;
        for (MetroWagon w : wagons) w.applyCityStyle(newStyle);
    }

    public void setRoute(String route, String dest) {
        this.routeNumber = route;
        this.destination = dest;
        refreshBoards();
    }

    public void refreshBoards() {
        boolean anyDoors = leftDoorsOpen || rightDoorsOpen;
        for (MetroWagon w : wagons) w.updateDisplaysText(routeNumber, destination, currentStation, anyDoors);
    }

    public void triggerEmergencyBrake(String reason) {
        this.controller = ControllerPos.EMERGENCY_BRAKE;
        Player d = getDriver();
        if (d != null) {
            d.sendMessage(Component.text(reason, NamedTextColor.RED));
            d.playSound(d.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.8f, 0.7f);
        }
    }

    public void tick() {
        tickCounter++;
        if (wagons.isEmpty()) return;

        Location head = getHeadLocation();
        TrackInfrastructureManager infra = plugin.getInfraManager();

        // 1. Проверка питания ТОЛЬКО от контактной сети 825В (никакого угля/топлива!)
        this.hasPower825V = infra.hasContactPowerNear(head);

        // 2. Автостоп АЛС-АРС при проезде на красный сигнал светофора
        if (speed > 0.02 && infra.isRedSignalNear(head)) {
            triggerEmergencyBrake("⛔ АВТОСТОП АЛС-АРС: проезд на красный сигнал светофора!");
        }

        // 3. Обновление табло станций при прибытии на маркер станции
        if (tickCounter % 10 == 0) {
            TrackInfrastructureManager.StationMarker st = infra.findStationNear(head);
            if (st != null && !st.name.equals(currentStation)) {
                currentStation = st.name;
                refreshBoards();
                Player d = getDriver();
                if (d != null) d.sendMessage("§6[Информатор] §fСтанция «" + st.name + "» (платформа: " + st.platformSide + ")");
            }
        }

        // 4. Блокировка тяги при открытых дверях или отсутствии напряжения 825В
        double accel = controller.accel;
        if (controller == ControllerPos.DRIVE_1 || controller == ControllerPos.DRIVE_2) {
            if (leftDoorsOpen || rightDoorsOpen) {
                accel = -0.02;
                if (tickCounter % 40 == 0) notifyDriver("§cБлокировка тяги: закройте двери перед отправлением!");
            } else if (!hasPower825V) {
                accel = -0.004; // на токоразделе состав идёт только выбегом
                if (tickCounter % 40 == 0) notifyDriver("§eНет напряжения 825В! Поставьте контактный рельс (/metro track contact).");
            }
        }

        speed = Math.max(0.0, Math.min(0.65, speed + accel));
        if (controller == ControllerPos.COAST) {
            speed = Math.max(0.0, speed - 0.0015);
        }

        // 5. Продвигаем голову состава по рельсам и записываем историю для тележек
        if (speed > 0.002) {
            Location next = RailNavigator.advanceAlongRails(head, speed);
            pathHistory.addFirst(next);
            int maxHistory = wagons.size() * 60 + 80;
            while (pathHistory.size() > maxHistory) pathHistory.removeLast();
        }

        // 6. Свет в салоне (приглушается без 825В) и обновление 2 тележек каждого вагона
        boolean actualLights = interiorLightsOn && hasPower825V;
        for (MetroWagon w : wagons) w.setLights(actualLights, headlightsOn && hasPower825V);
        updateWagonPoses();

        // 7. HUD машиниста
        Player d = getDriver();
        if (d != null && tickCounter % 4 == 0) {
            int kmh = (int) Math.round(speed * 20.0 * 3.6);
            String pwr = hasPower825V ? "§a825В" : "§c0В (нет КР)";
            d.sendActionBar(Component.text(trainType.displayName() + " | " + controller.label
                    + " | " + kmh + " км/ч | " + pwr + " | Ст: " + currentStation));
        }
    }

    private void updateWagonPoses() {
        for (int i = 0; i < wagons.size(); i++) {
            double centerDist = i * (MetroWagon.WAGON_LENGTH + 0.8) + MetroWagon.BOGIE_HALF_SPAN;
            Location frontBogie = samplePath(Math.max(0.0, centerDist - MetroWagon.BOGIE_HALF_SPAN));
            Location rearBogie = samplePath(centerDist + MetroWagon.BOGIE_HALF_SPAN);
            wagons.get(i).updatePose(frontBogie, rearBogie, leftDoorsOpen, rightDoorsOpen);
        }
    }

    /** Находит точную точку на траектории пути на заданном расстоянии от головы состава. */
    private Location samplePath(double targetDist) {
        if (pathHistory.isEmpty()) return null;
        double acc = 0.0;
        for (int i = 0; i < pathHistory.size() - 1; i++) {
            Location a = pathHistory.get(i);
            Location b = pathHistory.get(i + 1);
            double seg = a.distance(b);
            if (acc + seg >= targetDist && seg > 1e-5) {
                double t = (targetDist - acc) / seg;
                return new Location(a.getWorld(),
                        a.getX() + (b.getX() - a.getX()) * t,
                        a.getY() + (b.getY() - a.getY()) * t,
                        a.getZ() + (b.getZ() - a.getZ()) * t,
                        a.getYaw(), 0f);
            }
            acc += seg;
        }
        return pathHistory.getLast();
    }

    private void notifyDriver(String msg) {
        Player d = getDriver();
        if (d != null) d.sendMessage(msg);
    }

    public void remove() {
        for (MetroWagon w : wagons) w.remove();
        wagons.clear();
    }
}
