package ru.sovietmetro.track;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.Vector;

/** Навигатор по рельсам Minecraft: определяет направление и плавно ведёт состав по путям. */
public final class RailNavigator {
    private RailNavigator() {}

    public static boolean isRail(Material m) {
        return m == Material.RAIL
                || m == Material.POWERED_RAIL
                || m == Material.DETECTOR_RAIL
                || m == Material.ACTIVATOR_RAIL;
    }

    public static Block findRailUnder(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        Block b0 = loc.getBlock();
        if (isRail(b0.getType())) return b0;
        Block bDown = b0.getRelative(0, -1, 0);
        if (isRail(bDown.getType())) return bDown;
        return null;
    }

    /** Продвигает точку вдоль рельс на расстояние step, плавно проходя повороты и подъёмы. */
    public static Location advanceAlongRails(Location current, double step) {
        if (current == null || current.getWorld() == null || Math.abs(step) < 1e-5) return current;
        World w = current.getWorld();
        double yawRad = Math.toRadians(current.getYaw());
        double dirX = -Math.sin(yawRad);
        double dirZ = Math.cos(yawRad);
        if (step < 0) {
            dirX = -dirX;
            dirZ = -dirZ;
        }
        double dist = Math.abs(step);
        double nx = current.getX() + dirX * dist;
        double ny = current.getY();
        double nz = current.getZ() + dirZ * dist;

        // Ищем ближайший рельсовый блок впереди (включая повороты 90° и подъёмы ±1 блок)
        Block bestRail = null;
        double bestScore = Double.MAX_VALUE;
        int cx = (int) Math.floor(nx);
        int cy = (int) Math.floor(ny);
        int cz = (int) Math.floor(nz);

        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                    if (!isRail(b.getType())) continue;
                    double rx = b.getX() + 0.5;
                    double rz = b.getZ() + 0.5;
                    double vx = rx - current.getX();
                    double vz = rz - current.getZ();
                    double len = Math.hypot(vx, vz);
                    if (len < 0.05) continue;
                    double dot = (vx * dirX + vz * dirZ) / len;
                    if (dot < 0.15) continue; // не разворачиваемся назад
                    double dToTarget = Math.hypot(rx - nx, rz - nz);
                    double score = dToTarget - dot * 0.35;
                    if (score < bestScore) {
                        bestScore = score;
                        bestRail = b;
                    }
                }
            }
        }

        if (bestRail != null) {
            double tx = bestRail.getX() + 0.5;
            double ty = bestRail.getY() + 0.1;
            double tz = bestRail.getZ() + 0.5;
            Vector toTarget = new Vector(tx - current.getX(), 0, tz - current.getZ());
            if (toTarget.lengthSquared() > 1e-4) {
                toTarget.normalize();
                double moveX = current.getX() + toTarget.getX() * dist;
                double moveZ = current.getZ() + toTarget.getZ() * dist;
                double moveY = current.getY() + (ty - current.getY()) * 0.45;
                float newYaw = (float) Math.toDegrees(Math.atan2(-toTarget.getX(), toTarget.getZ()));
                if (step < 0) newYaw = (newYaw + 180f) % 360f;
                return new Location(w, moveX, moveY, moveZ, newYaw, 0f);
            }
        }
        return new Location(w, nx, ny, nz, current.getYaw(), 0f);
    }
}
