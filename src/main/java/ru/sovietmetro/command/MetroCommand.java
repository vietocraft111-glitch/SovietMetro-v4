package ru.sovietmetro.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import ru.sovietmetro.SovietMetroPlugin;
import ru.sovietmetro.gui.CabControlPanelGUI;
import ru.sovietmetro.model.CityStyle;
import ru.sovietmetro.model.MetroTrain;
import ru.sovietmetro.model.TrainType;
import ru.sovietmetro.track.RailNavigator;

import java.util.*;

public final class MetroCommand implements TabExecutor {
    private final SovietMetroPlugin plugin;

    public MetroCommand(SovietMetroPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "spawn" -> cmdSpawn(s, args);
            case "paint" -> cmdPaint(s, args);
            case "route" -> cmdRoute(s, args);
            case "panel" -> cmdPanel(s);
            case "track" -> cmdTrack(s, args);
            case "remove" -> {
                if (!s.hasPermission("sovietmetro.admin")) return true;
                plugin.clearTrains();
                s.sendMessage("§eВсе составы удалены.");
            }
            default -> help(s);
        }
        return true;
    }

    private void help(CommandSender s) {
        s.sendMessage("§6=== SovietMetro v4.0 (81-717 / Ема-502, только 825В) ===");
        s.sendMessage("§e/metro spawn <вагонов> [81-717|ema-502] [moscow|kyiv|spb] §7— спавн состава на рельсах");
        s.sendMessage("§e/metro paint <moscow|kyiv|spb> §7— перекрасить ближайший состав");
        s.sendMessage("§e/metro route <номер> <конечная> §7— задать трафарет и табло");
        s.sendMessage("§e/metro panel §7— открыть удобный пульт машиниста");
        s.sendMessage("§e/metro track contact [left|right] §7— поставить контактный рельс в 2 блоках (стоя на рельсах!)");
        s.sendMessage("§e/metro track signal add [left|right] [red|green] §7— поставить светофор в 2 блоках (стоя на рельсах!)");
        s.sendMessage("§e/metro track signal toggle §7— переключить ближайший светофор (красный/зелёный)");
        s.sendMessage("§e/metro track station <left|right> <название> §7— маркер станции для табло");
        s.sendMessage("§e/metro track turnstile §7— поставить турникет");
        s.sendMessage("§e/metro remove §7— удалить все составы");
    }

    private void cmdSpawn(CommandSender s, String[] args) {
        if (!s.hasPermission("sovietmetro.admin") || !(s instanceof Player p)) return;
        if (RailNavigator.findRailUnder(p.getLocation()) == null) {
            p.sendMessage("§cВстаньте на рельсы, чтобы поставить состав!");
            return;
        }
        int wagons = 1;
        if (args.length >= 2) { try { wagons = Integer.parseInt(args[1]); } catch (NumberFormatException ignored) {} }
        TrainType type = args.length >= 3 ? TrainType.parse(args[2]) : TrainType.NOMERNOY;
        CityStyle style = args.length >= 4 ? CityStyle.parse(args[3]) : CityStyle.MOSCOW;

        MetroTrain t = plugin.spawnTrain(p.getLocation(), wagons, type, style);
        p.sendMessage("§aПодан состав §6" + t.trainType.displayName() + " §7[" + style.displayName() + ", вагонов: " + t.wagons.size() + "]");
    }

    private void cmdPaint(CommandSender s, String[] args) {
        if (!s.hasPermission("sovietmetro.admin") || !(s instanceof Player p) || args.length < 2) {
            s.sendMessage("§e/metro paint <moscow|kyiv|spb>"); return;
        }
        MetroTrain t = plugin.findNearestTrain(p.getLocation(), 20.0);
        if (t == null) { p.sendMessage("§cРядом нет состава."); return; }
        CityStyle st = CityStyle.parse(args[1]);
        t.repaint(st);
        p.sendMessage("§aСостав перекрашен в стиль: §e" + st.displayName());
    }

    private void cmdRoute(CommandSender s, String[] args) {
        if (!s.hasPermission("sovietmetro.admin") || !(s instanceof Player p) || args.length < 3) {
            s.sendMessage("§e/metro route <номер> <конечная>"); return;
        }
        MetroTrain t = plugin.findNearestTrain(p.getLocation(), 20.0);
        if (t == null) { p.sendMessage("§cРядом нет состава."); return; }
        String dest = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        t.setRoute(args[1], dest);
        p.sendMessage("§aТрафарет и табло обновлены: §e" + args[1] + " → " + dest);
    }

    private void cmdPanel(CommandSender s) {
        if (!(s instanceof Player p)) return;
        MetroTrain t = plugin.findNearestTrain(p.getLocation(), 16.0);
        if (t == null) { p.sendMessage("§cСядьте в состав или подойдите ближе."); return; }
        p.openInventory(new CabControlPanelGUI(t).getInventory());
    }

    private void cmdTrack(CommandSender s, String[] args) {
        if (!s.hasPermission("sovietmetro.admin") || !(s instanceof Player p) || args.length < 2) return;
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "contact" -> {
                boolean left = args.length >= 3 && args[2].equalsIgnoreCase("left");
                if (!plugin.getInfraManager().placeContactRail(p, left)) {
                    p.sendMessage("§cОШИБКА: Вы обязаны стоять прямо на рельсах!");
                } else {
                    p.sendMessage("§aКонтактный рельс 825В установлен ровно в 2 блоках " + (left ? "слева" : "справа") + " от пути.");
                }
            }
            case "signal" -> {
                if (args.length >= 3 && args[2].equalsIgnoreCase("toggle")) {
                    p.sendMessage(plugin.getInfraManager().toggleNearestSignal(p.getLocation())
                            ? "§aБлижайший светофор переключён!" : "§cРядом нет светофора (до 5 блоков).");
                    return;
                }
                boolean left = args.length >= 4 && args[3].equalsIgnoreCase("left");
                boolean red = args.length < 5 || !args[4].equalsIgnoreCase("green");
                if (!plugin.getInfraManager().placeSignal(p, left, red)) {
                    p.sendMessage("§cОШИБКА: Вы обязаны стоять прямо на рельсах!");
                } else {
                    p.sendMessage("§aСветофор установлен в 2 блоках " + (left ? "слева" : "справа") + " от рельс (" + (red ? "§cКРАСНЫЙ" : "§aЗЕЛЁНЫЙ") + "§a).");
                }
            }
            case "station" -> {
                if (args.length < 4) { p.sendMessage("§e/metro track station <left|right> <название>"); return; }
                String side = args[2];
                String name = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                plugin.getInfraManager().addStation(p.getLocation(), name, side);
                p.sendMessage("§aМаркер станции «" + name + "» установлен.");
            }
            case "turnstile" -> {
                plugin.getInfraManager().placeTurnstile(p.getLocation());
                p.sendMessage("§6Установлен советский турникет (проход за Золотой самородок).");
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 1) return List.of("help", "spawn", "paint", "route", "panel", "track", "remove").stream().filter(x -> x.startsWith(last)).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("paint")) return List.of("moscow", "kyiv", "spb").stream().filter(x -> x.startsWith(last)).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("track")) return List.of("contact", "signal", "station", "turnstile").stream().filter(x -> x.startsWith(last)).toList();
        if (args.length == 3 && args[0].equalsIgnoreCase("spawn")) return List.of("81-717", "ema-502").stream().filter(x -> x.startsWith(last)).toList();
        if (args.length == 4 && args[0].equalsIgnoreCase("spawn")) return List.of("moscow", "kyiv", "spb").stream().filter(x -> x.startsWith(last)).toList();
        return List.of();
    }
}
