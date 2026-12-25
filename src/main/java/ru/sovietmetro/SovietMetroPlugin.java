package ru.sovietmetro;

import org.bukkit.Location;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import ru.sovietmetro.command.MetroCommand;
import ru.sovietmetro.infra.TrackInfrastructureManager;
import ru.sovietmetro.listener.MetroInteractListener;
import ru.sovietmetro.model.CityStyle;
import ru.sovietmetro.model.MetroTrain;
import ru.sovietmetro.model.TrainType;

import java.util.*;

public final class SovietMetroPlugin extends JavaPlugin {
    private final Map<UUID, MetroTrain> trains = new LinkedHashMap<>();
    private TrackInfrastructureManager infraManager;

    @Override
    public void onEnable() {
        infraManager = new TrackInfrastructureManager(this);
        PluginCommand cmd = getCommand("metro");
        if (cmd != null) {
            MetroCommand exec = new MetroCommand(this);
            cmd.setExecutor(exec);
            cmd.setTabCompleter(exec);
        }
        getServer().getPluginManager().registerEvents(new MetroInteractListener(this), this);
        getServer().getScheduler().runTaskTimer(this, () -> {
            infraManager.tick();
            for (MetroTrain t : List.copyOf(trains.values())) t.tick();
        }, 1L, 1L);
        getLogger().info("SovietMetro v4.0 запущен (81-717 / Ема-502, 2 тележки, только 825В)!");
    }

    @Override
    public void onDisable() {
        clearTrains();
        if (infraManager != null) infraManager.clearAll();
    }

    public TrackInfrastructureManager getInfraManager() { return infraManager; }

    public MetroTrain spawnTrain(Location loc, int wagons, TrainType type, CityStyle style) {
        MetroTrain t = new MetroTrain(this, loc, wagons, type, style, "01", "Сокольники");
        trains.put(t.id, t);
        return t;
    }

    public MetroTrain findTrain(UUID id) { return trains.get(id); }

    public MetroTrain findNearestTrain(Location loc, double maxDist) {
        MetroTrain best = null;
        double bestSq = maxDist * maxDist;
        for (MetroTrain t : trains.values()) {
            Location h = t.getHeadLocation();
            if (h == null || !h.getWorld().equals(loc.getWorld())) continue;
            double dSq = h.distanceSquared(loc);
            if (dSq < bestSq) { bestSq = dSq; best = t; }
        }
        return best;
    }

    public void clearTrains() {
        for (MetroTrain t : List.copyOf(trains.values())) t.remove();
        trains.clear();
    }
}
