package ru.khmel;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;

/**
 * Геометрия бочки 3×3×4: дно из досок, три яруса стен/крыши (доски и брёвна вперемешку),
 * люк-бочка — по центру любой боковой стены (нижний или средний ярус) либо по-старому в центре крыши.
 */
public final class BarrelShape {
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private BarrelShape() {
    }

    public static boolean isValid(Block hatch) {
        if (hatch == null || hatch.getType() != Material.BARREL) return false;
        return locate(hatch) != null;
    }

    /** Верхний центр бочки (блок крыши) — для голограммы; null, если постройка не бочка. */
    public static Location topCenter(Block hatch) {
        if (hatch == null || hatch.getType() != Material.BARREL) return null;
        return locate(hatch);
    }

    private static Location locate(Block hatch) {
        World w = hatch.getWorld();
        int hx = hatch.getX();
        int hy = hatch.getY();
        int hz = hatch.getZ();
        if (validTop(w, hx, hy, hz)) return new Location(w, hx, hy, hz);
        for (int[] side : SIDES) {
            for (int layer = 1; layer <= 2; layer++) {
                int cx = hx - side[0];
                int cz = hz - side[1];
                int y0 = hy - layer;
                if (validSide(w, cx, y0, cz, side[0], side[1], layer)) {
                    return new Location(w, cx, y0 + 3, cz);
                }
            }
        }
        return null;
    }

    private static boolean isWood(Material m) {
        return Tag.PLANKS.isTagged(m) || Tag.LOGS.isTagged(m);
    }

    private static boolean planksFloor(World w, int cx, int y0, int cz) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!Tag.PLANKS.isTagged(w.getBlockAt(cx + dx, y0, cz + dz).getType())) return false;
            }
        }
        return true;
    }

    private static boolean validTop(World w, int hx, int hy, int hz) {
        int y0 = hy - 3;
        if (!planksFloor(w, hx, y0, hz)) return false;
        for (int layer = 1; layer <= 3; layer++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Material m = w.getBlockAt(hx + dx, y0 + layer, hz + dz).getType();
                    boolean center = dx == 0 && dz == 0;
                    if (center && layer < 3) {
                        if (!m.isAir()) return false;
                    } else if (center) {
                        if (m != Material.BARREL) return false;
                    } else if (!isWood(m)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean validSide(World w, int cx, int y0, int cz, int sideDx, int sideDz, int hatchLayer) {
        if (!planksFloor(w, cx, y0, cz)) return false;
        for (int layer = 1; layer <= 3; layer++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    Material m = w.getBlockAt(cx + dx, y0 + layer, cz + dz).getType();
                    boolean center = dx == 0 && dz == 0;
                    if (center) {
                        if (layer < 3) {
                            if (!m.isAir()) return false;
                        } else if (!isWood(m)) {
                            return false;
                        }
                    } else if (layer == hatchLayer && dx == sideDx && dz == sideDz) {
                        if (m != Material.BARREL) return false;
                    } else if (!isWood(m)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
