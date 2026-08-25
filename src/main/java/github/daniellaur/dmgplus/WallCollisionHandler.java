package github.daniellaur.dmgplus;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class WallCollisionHandler {

    private static final Map<Long, Integer> cooldowns = new HashMap<>();

    public static void register() {
        ClientTickEvents.START_CLIENT_TICK.register(WallCollisionHandler::tick);
    }

    public static void reset() {
        cooldowns.clear();
    }

    private static Box inflate(Box raw, WallConfig cfg) {
        double[] x = clampAxis(raw.minX - cfg.inflateX, raw.maxX + cfg.inflateX);
        double[] y = clampAxis(raw.minY + cfg.inflateYmin, raw.maxY - cfg.inflateYmax);
        double[] z = clampAxis(raw.minZ - cfg.inflateZ, raw.maxZ + cfg.inflateZ);
        return new Box(x[0], y[0], z[0], x[1], y[1], z[1]);
    }

    /**
     * Large or negative inflate values can otherwise push min past max on an axis,
     * producing an inverted Box — Box.intersects() doesn't defend against that, and an
     * inverted box can match far more often than intended instead of never (observed:
     * setting every inflate value to -1 still triggered knockback everywhere, instead
     * of nowhere). Collapsing to a zero-width box at the midpoint is the safe fallback.
     */
    private static double[] clampAxis(double min, double max) {
        if (min > max) {
            double mid = (min + max) / 2.0;
            return new double[]{mid, mid};
        }
        return new double[]{min, max};
    }

    private static void tick(MinecraftClient client) {
        if (client.player == null || client.world == null) return;
        if (client.player.isSpectator()) return;

        Iterator<Map.Entry<Long, Integer>> it = cooldowns.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Integer> e = it.next();
            if (e.getValue() <= 1) it.remove();
            else e.setValue(e.getValue() - 1);
        }

        WallConfig cfg = ConfigManager.get();
        ClientPlayerEntity player = client.player;

        if (WallSimulator.isActive() || WallSimulatorMg.isActive()) {
            Box playerBox = inflate(player.getBoundingBox(), cfg);
            // Namespaced so the two independent simulators' instance-id counters
            // (each restarting from 1) can never collide in the shared cooldown map.
            List<WallSimulator.SolidCell> mainCells = WallSimulator.isActive()
                    ? WallSimulator.solidCells() : List.of();
            List<WallSimulator.SolidCell> mgCells = WallSimulatorMg.isActive()
                    ? WallSimulatorMg.solidCells() : List.of();

            for (WallSimulator.SolidCell cell : mainCells) {
                long cellKey = (cell.wallInstanceId() * 100_000L + cell.cellIndex()) * 2;
                handleWall(player, playerBox, inflate(cell.box(), cfg), cellKey, cfg);
            }
            for (WallSimulator.SolidCell cell : mgCells) {
                long cellKey = (cell.wallInstanceId() * 100_000L + cell.cellIndex()) * 2 + 1;
                handleWall(player, playerBox, inflate(cell.box(), cfg), cellKey, cfg);
            }
        }
    }

    private static void handleWall(ClientPlayerEntity player, Box playerBox, Box wallBox,
                                   long cellKey, WallConfig cfg) {
        if (!cfg.knockbackEnabled) return;
        if (!playerBox.intersects(wallBox)) return;

        if (cooldowns.containsKey(cellKey)) return;

        Vec3d vel = player.getVelocity();

        double newX = Math.min(Math.max(vel.x, cfg.pushBackMin), cfg.pushBackMax);
        double newY = (player.isOnGround() || Math.abs(vel.y) < 0.08)
                ? Math.max(vel.y, cfg.verticalBoost)
                : vel.y;

        double newZ = vel.z * 0.35;

        player.setVelocity(newX, newY, newZ);

        if (cfg.cooldownTicks > 0) {
            cooldowns.put(cellKey, cfg.cooldownTicks);
        }
    }
}
