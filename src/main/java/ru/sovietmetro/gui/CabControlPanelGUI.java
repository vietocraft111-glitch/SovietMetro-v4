package ru.sovietmetro.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import ru.sovietmetro.model.CityStyle;
import ru.sovietmetro.model.MetroTrain;

import java.util.List;

/** Удобная 3-рядная панель управления составом (Контроллер / Двери и Свет / Перекраска и Датчики). */
public final class CabControlPanelGUI implements InventoryHolder {
    private final MetroTrain train;
    private final Inventory inv;

    public CabControlPanelGUI(MetroTrain train) {
        this.train = train;
        this.inv = Bukkit.createInventory(this, 27, Component.text("Пульт машиниста: " + train.trainType.displayName()));
        render();
    }

    public MetroTrain train() { return train; }
    @Override public Inventory getInventory() { return inv; }

    public void render() {
        ItemStack bg = btn(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 27; i++) inv.setItem(i, bg);

        // Ряд 1: Контроллер машиниста (слева направо: Экстренный -> Тормоз -> Выбег -> Ход-1 -> Ход-2)
        inv.setItem(2, ctrlBtn(MetroTrain.ControllerPos.EMERGENCY_BRAKE, Material.RED_CONCRETE));
        inv.setItem(3, ctrlBtn(MetroTrain.ControllerPos.BRAKE, Material.ORANGE_CONCRETE));
        inv.setItem(4, ctrlBtn(MetroTrain.ControllerPos.COAST, Material.YELLOW_CONCRETE));
        inv.setItem(5, ctrlBtn(MetroTrain.ControllerPos.DRIVE_1, Material.LIME_CONCRETE));
        inv.setItem(6, ctrlBtn(MetroTrain.ControllerPos.DRIVE_2, Material.GREEN_CONCRETE));

        // Ряд 2: Двери, свет, фары и табло
        inv.setItem(10, btn(train.leftDoorsOpen ? Material.LIME_TERRACOTTA : Material.IRON_DOOR,
                "§eЛевые двери: " + (train.leftDoorsOpen ? "§aОТКРЫТЫ" : "§cЗАКРЫТЫ"),
                List.of("§7Нажмите, чтобы открыть/закрыть левые двери")));
        inv.setItem(11, btn(train.rightDoorsOpen ? Material.LIME_TERRACOTTA : Material.IRON_DOOR,
                "§eПравые двери: " + (train.rightDoorsOpen ? "§aОТКРЫТЫ" : "§cЗАКРЫТЫ"),
                List.of("§7Нажмите, чтобы открыть/закрыть правые двери")));
        inv.setItem(13, btn(train.interiorLightsOn ? Material.SEA_LANTERN : Material.COAL_BLOCK,
                "§eСвет в салоне: " + (train.interiorLightsOn ? "§aВКЛ" : "§7ВЫКЛ"),
                List.of("§7Работает от контактной сети 825В")));
        inv.setItem(14, btn(train.headlightsOn ? Material.GLOWSTONE : Material.COAL_BLOCK,
                "§eФары кабины: " + (train.headlightsOn ? "§aВКЛ" : "§7ВЫКЛ"),
                List.of("§7Переключить головное освещение")));
        inv.setItem(16, btn(Material.OAK_SIGN, "§bТабло: " + train.currentStation,
                List.of("§7Маршрут: §f" + train.routeNumber + " → " + train.destination, "§7Нажмите для обновления табло")));

        // Ряд 3: Перекраска в стили городов + Датчик напряжения 825В
        inv.setItem(19, btn(Material.CYAN_TERRACOTTA, "§bСтиль: Москва", List.of("§7Болотно-синий")));
        inv.setItem(20, btn(Material.YELLOW_CONCRETE, "§eСтиль: Киев", List.of("§7Сине-жёлтый")));
        inv.setItem(21, btn(Material.WHITE_CONCRETE, "§fСтиль: СПб", List.of("§7Тёмно-сине-белый")));
        inv.setItem(25, btn(train.hasPower825V ? Material.REDSTONE_BLOCK : Material.BARRIER,
                train.hasPower825V ? "§aСеть: 825В (НОРМА)" : "§cСеть: 0В (НЕТ КОНТАКТА)",
                List.of("§7Состав работает только от контактного рельса")));
    }

    private ItemStack ctrlBtn(MetroTrain.ControllerPos pos, Material mat) {
        boolean active = train.controller == pos;
        return btn(active ? Material.NETHER_STAR : mat,
                (active ? "§a▶ " : "§f") + pos.label,
                List.of(active ? "§aТекущая позиция" : "§7Нажмите для переключения"));
    }

    @SuppressWarnings("deprecation")
    private static ItemStack btn(Material mat, String name, List<String> lore) {
        ItemStack is = new ItemStack(mat);
        ItemMeta m = is.getItemMeta();
        if (m != null) {
            m.setDisplayName(name);
            if (!lore.isEmpty()) m.setLore(lore);
            is.setItemMeta(m);
        }
        return is;
    }

    public void handleClick(Player p, int slot) {
        switch (slot) {
            case 2 -> train.controller = MetroTrain.ControllerPos.EMERGENCY_BRAKE;
            case 3 -> train.controller = MetroTrain.ControllerPos.BRAKE;
            case 4 -> train.controller = MetroTrain.ControllerPos.COAST;
            case 5 -> train.controller = MetroTrain.ControllerPos.DRIVE_1;
            case 6 -> train.controller = MetroTrain.ControllerPos.DRIVE_2;
            case 10 -> { train.leftDoorsOpen = !train.leftDoorsOpen; train.refreshBoards(); }
            case 11 -> { train.rightDoorsOpen = !train.rightDoorsOpen; train.refreshBoards(); }
            case 13 -> train.interiorLightsOn = !train.interiorLightsOn;
            case 14 -> train.headlightsOn = !train.headlightsOn;
            case 16 -> train.refreshBoards();
            case 19 -> train.repaint(CityStyle.MOSCOW);
            case 20 -> train.repaint(CityStyle.KYIV);
            case 21 -> train.repaint(CityStyle.SPB);
            default -> { return; }
        }
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        render();
    }
}
