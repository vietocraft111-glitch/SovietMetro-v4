package ru.sovietmetro.listener;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import ru.sovietmetro.SovietMetroPlugin;
import ru.sovietmetro.gui.CabControlPanelGUI;
import ru.sovietmetro.model.MetroTrain;
import ru.sovietmetro.model.MetroWagon;

import java.util.UUID;

public final class MetroInteractListener implements Listener {
    private final SovietMetroPlugin plugin;

    public MetroInteractListener(SovietMetroPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        if (plugin.getInfraManager().handleTurnstileClick(p, event.getRightClicked())) {
            event.setCancelled(true);
            return;
        }
        String rawId = event.getRightClicked().getPersistentDataContainer()
                .get(new NamespacedKey(plugin, "metro_train_id"), PersistentDataType.STRING);
        if (rawId == null) return;
        event.setCancelled(true);

        UUID tid;
        try { tid = UUID.fromString(rawId); } catch (IllegalArgumentException e) { return; }
        MetroTrain train = plugin.findTrain(tid);
        if (train == null) return;

        // Если игрок уже в кабине — открываем удобный пульт управления!
        if (p.equals(train.getDriver())) {
            p.openInventory(new CabControlPanelGUI(train).getInventory());
            return;
        }
        // Иначе сажаем на ближайшее свободное место в вагоне
        for (MetroWagon w : train.wagons) {
            if (w.seatPlayer(p)) return;
        }
        p.sendMessage("§cВ составе нет свободных мест.");
    }

    @EventHandler
    public void onGuiClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CabControlPanelGUI gui)) return;
        event.setCancelled(true);
        if (event.getWhoClicked() instanceof Player p) {
            gui.handleClick(p, event.getRawSlot());
        }
    }
}
