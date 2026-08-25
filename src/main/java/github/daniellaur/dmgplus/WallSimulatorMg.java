package github.daniellaur.dmgplus;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.entity.mob.ShulkerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-side simulation for the practice-server ("mg") Block Dash variant — see
 * {@link WallSimulator} for the main event's equivalent, including the mount+shulker
 * riding structure, why the display is positioned manually instead, and the
 * too-short-to-stand-in-gap blocker mechanic.
 *
 * Unlike the main event, this arena's speed isn't fixed for the session: players can
 * change it mid-match via a lever/button that writes the {@code mg_bd_speed}
 * scoreboard. So a client joining mid-match can't just be told "the current speed" —
 * it needs the full history of speed changes since match start to exactly reconstruct
 * where every currently-active wall really is, by replaying that history tick-by-tick
 * (see {@link #start}). Everyone who was already present gets it the cheap way: a
 * live update each time the plugin sees {@code mg_bd_speed} change.
 */
public class WallSimulatorMg {

    private static final Identifier ARENA_DIMENSION = Identifier.of("minecraft", "overworld");

    private static final double SPAWN_X   = 9980.0;
    private static final double DESPAWN_X = 10023.0;
    private static final double BASE_Y    = -0.975;
    private static final double BASE_Z    = -9.0;

    private static final int THICKNESS_REGULAR = 2;
    private static final int THICKNESS_SPECIAL = 3;

    // See WallSimulator's identical constants — these are AIR gaps (open space between
    // consecutive walls), not spawn-to-spawn distances; gapAfter() compensates for the
    // triggering wall's own thickness eating into that distance.
    private static final double NORMAL_AIR_GAP  = 9.0;
    private static final double SPECIAL_AIR_GAP = 4.0; // magenta/orange, consecutive within the cluster only
    // Extra air gap specifically entering the cluster (regular->magenta) or leaving it
    // (last special in the cluster -> regular) — NOT applied between two special
    // colours within the cluster.
    private static final double CLUSTER_BOUNDARY_EXTRA_GAP = 1.0;

    // See WallSimulator's identical constants — the display is positioned manually
    // (displays don't follow a vehicle via startRiding()), so it needs the real
    // passenger-mount height baked in explicitly to line up with the mount/shulker.
    // Also used to approximate where the knockback-trigger box sits (solidCells()).
    private static final double PASSENGER_Y_OFFSET_ESTIMATE = 1.975;

    // The mount (and so the shulker riding it) needs an extra +0.5 in Z that the
    // display doesn't — confirmed by testing.
    private static final double MOUNT_Z_OFFSET = 0.5;

    // The display also needs its own -0.5 in X that the mount/shulker don't —
    // confirmed by testing.
    private static final double DISPLAY_X_OFFSET = -0.5;

    private static final long TICK_MS = 50L;

    public record SpeedPoint(long atMs, double speed) {}

    private static long seed;
    private static boolean active = false;
    private static int nextSlot = 1;
    private static long nextWallInstanceId = 1;
    private static double speed = 0;

    // See WallSimulator's identical field/method — real entity IDs are server-assigned
    // non-negative counters; ours never go through the server, so must use an ID range
    // vanilla never hands out to avoid colliding with a real entity.
    private static long nextLocalEntityId = -2_000_000_000L;

    private static int nextLocalEntityId() {
        return (int) (nextLocalEntityId--);
    }

    private static final List<ActiveWall> walls = new ArrayList<>();

    private static final class ActiveWall {
        final long instanceId;
        final int slot;
        final int shapeIndex;
        double x;
        boolean queuedNext = false;
        // One armor stand per solid-or-blocker cell per thickness layer — repositioned
        // every tick.
        final List<ArmorStandEntity> mounts = new ArrayList<>();
        // Parallel to mounts; null for a blocker-only cell (real collision, no visible
        // block) so a too-short-to-stand-in gap can't be crawled/crouched through.
        // Displays don't follow a vehicle via startRiding() the way normal entities do,
        // so unlike the shulker they're repositioned manually each tick too.
        final List<Entity> displays = new ArrayList<>();
        // Every entity we own (mounts + their shulker/display riders), for discard only.
        final List<Entity> allEntities = new ArrayList<>();

        ActiveWall(long instanceId, int slot, int shapeIndex, double x) {
            this.instanceId = instanceId;
            this.slot = slot;
            this.shapeIndex = shapeIndex;
            this.x = x;
        }
    }

    private WallSimulatorMg() {}

    public static void registerTick() {
        ClientTickEvents.END_CLIENT_TICK.register(WallSimulatorMg::tick);
    }

    /**
     * Called on receiving a {@code wall_seed_mg} packet. Replays every tick since
     * match start (using speedHistory to know what the speed was at each point) to
     * reconstruct exactly which walls exist right now and where — same result as if
     * this client had been ticking along with everyone else the whole time. Visuals
     * are only created for the walls that survive the replay, not for every
     * intermediate tick, so this is cheap even for a long-running session.
     */
    public static void start(long seedValue, long elapsedMillis, List<SpeedPoint> speedHistory) {
        clearWalls();
        seed = seedValue;
        active = true;
        nextSlot = 1;
        nextWallInstanceId = 1;

        speed = speedHistory.isEmpty() ? 0 : speedHistory.get(0).speed();
        long elapsedTicks = Math.max(0, elapsedMillis / TICK_MS);

        int historyIndex = 0;
        for (long t = 0; t < elapsedTicks; t++) {
            long nowMs = t * TICK_MS;
            while (historyIndex + 1 < speedHistory.size()
                    && speedHistory.get(historyIndex + 1).atMs() <= nowMs) {
                historyIndex++;
                speed = speedHistory.get(historyIndex).speed();
            }
            advanceOneTick(null);
        }
        if (!speedHistory.isEmpty()) {
            speed = speedHistory.get(speedHistory.size() - 1).speed();
        }

        ClientWorld world = MinecraftClient.getInstance().world;
        if (world != null) {
            for (ActiveWall wall : walls) {
                materializeVisuals(wall, world);
            }
        }
    }

    /** Called on receiving a {@code wall_stop_mg} packet. */
    public static void stop() {
        active = false;
        clearWalls();
    }

    /** Live speed change while a match is already running (mg_bd_speed changed). */
    public static void setVelocity(double speedValue) {
        speed = Double.isFinite(speedValue) ? speedValue : 0;
    }

    public static boolean isActive() {
        return active;
    }

    public static List<WallSimulator.SolidCell> solidCells() {
        List<WallSimulator.SolidCell> out = new ArrayList<>();
        for (ActiveWall wall : walls) {
            boolean[] solid = WallShapeDataMg.solidCells(wall.shapeIndex);
            if (solid == null) continue;
            boolean[] needsBlocker = WallShapeDataMg.needsBlocker(wall.shapeIndex);
            WallShapeData.Cell[] cells = WallShapeDataMg.cells();
            int thickness = thicknessFor(wall.shapeIndex);
            double backX = wall.x - (thickness - 1);
            for (int i = 0; i < cells.length; i++) {
                if (!isBlocked(solid, needsBlocker, i)) continue;
                double y = BASE_Y + PASSENGER_Y_OFFSET_ESTIMATE + cells[i].y();
                double z = BASE_Z + cells[i].z() + MOUNT_Z_OFFSET;
                Box box = new Box(backX - 0.5, y, z - 0.5, wall.x + 0.5, y + 1.0, z + 0.5);
                out.add(new WallSimulator.SolidCell(wall.instanceId, i, box));
            }
        }
        return out;
    }

    private static boolean isBlocked(boolean[] solid, boolean[] needsBlocker, int i) {
        return solid[i] || (needsBlocker != null && needsBlocker[i]);
    }

    private static int thicknessFor(int shapeIndex) {
        return shapeIndex <= WallScheduleGeneratorMg.REGULAR_MAX ? THICKNESS_REGULAR : THICKNESS_SPECIAL;
    }

    /** See WallSimulator's identical method for why thickness has to be compensated for. */
    private static double gapAfter(int slot) {
        boolean thisSpecial = WallScheduleGeneratorMg.colorForSlot(slot) != WallScheduleGeneratorMg.Color.REGULAR;
        boolean nextSpecial = WallScheduleGeneratorMg.colorForSlot(slot + 1) != WallScheduleGeneratorMg.Color.REGULAR;
        double airGap;
        if (thisSpecial && nextSpecial) {
            airGap = SPECIAL_AIR_GAP;
        } else if (thisSpecial != nextSpecial) {
            airGap = NORMAL_AIR_GAP + CLUSTER_BOUNDARY_EXTRA_GAP;
        } else {
            airGap = NORMAL_AIR_GAP;
        }
        int thisThickness = thisSpecial ? THICKNESS_SPECIAL : THICKNESS_REGULAR;
        return airGap + thisThickness - 1;
    }

    private static void tick(MinecraftClient client) {
        if (!active) return;
        if (client.world == null) return;
        if (!client.world.getRegistryKey().getValue().equals(ARENA_DIMENSION)) return;
        advanceOneTick(client.world);
    }

    /**
     * One simulation step. With {@code world == null} this only updates the logical
     * wall.x bookkeeping (used by the replay in {@link #start}); with a real world it
     * also creates/moves/removes the client-local visual entities.
     */
    private static void advanceOneTick(ClientWorld world) {
        if (walls.isEmpty()) {
            ActiveWall wall = spawnWallLogical();
            if (world != null) materializeVisuals(wall, world);
        }

        for (ActiveWall wall : walls) {
            wall.x += speed;
        }

        // Every wall gets its own chance to trigger the next spawn once it crosses its
        // own queue threshold — see WallSimulator's identical fix for why checking only
        // walls.get(0) produces a "spawns in pairs with gaps" bug.
        List<ActiveWall> toQueue = new ArrayList<>();
        for (ActiveWall wall : walls) {
            if (!wall.queuedNext && wall.x >= SPAWN_X + gapAfter(wall.slot)) {
                wall.queuedNext = true;
                toQueue.add(wall);
            }
        }
        for (int i = 0; i < toQueue.size(); i++) {
            ActiveWall wall = spawnWallLogical();
            if (world != null) materializeVisuals(wall, world);
        }

        List<ActiveWall> toRemove = new ArrayList<>();
        for (ActiveWall wall : walls) {
            if (wall.x >= DESPAWN_X) {
                toRemove.add(wall);
            } else if (world != null) {
                updateMountPositions(wall);
            }
        }
        for (ActiveWall wall : toRemove) {
            for (Entity entity : wall.allEntities) {
                entity.discard();
            }
            walls.remove(wall);
        }
    }

    private static ActiveWall spawnWallLogical() {
        int slot = nextSlot++;
        int shapeIndex = WallScheduleGeneratorMg.shapeForSlot(seed, slot);
        ActiveWall wall = new ActiveWall(nextWallInstanceId++, slot, shapeIndex, SPAWN_X);
        walls.add(wall);
        return wall;
    }

    private static void materializeVisuals(ActiveWall wall, ClientWorld world) {
        boolean[] solid = WallShapeDataMg.solidCells(wall.shapeIndex);
        WallShapeData.Cell[] cells = WallShapeDataMg.cells();
        if (solid == null) return;
        boolean[] needsBlocker = WallShapeDataMg.needsBlocker(wall.shapeIndex);

        BlockState state = blockStateFor(wall.shapeIndex);
        int thickness = thicknessFor(wall.shapeIndex);
        for (int i = 0; i < cells.length; i++) {
            if (!isBlocked(solid, needsBlocker, i)) continue;
            boolean withDisplay = solid[i];
            for (int k = 0; k < thickness; k++) {
                spawnMount(world, wall, wall.x - k, BASE_Y + cells[i].y(), BASE_Z + cells[i].z(), state, withDisplay);
            }
        }
    }

    /** x/y/z here is the "grid" position — the mount/shulker and display each apply their own offset from it. */
    private static void spawnMount(ClientWorld world, ActiveWall wall,
                                    double x, double y, double z, BlockState state, boolean withDisplay) {
        double mountZ = z + MOUNT_Z_OFFSET;

        ArmorStandEntity mount = new ArmorStandEntity(EntityType.ARMOR_STAND, world);
        mount.setId(nextLocalEntityId());
        mount.setInvisible(true);
        mount.setInvulnerable(true);
        mount.setSilent(true);
        mount.setNoGravity(true);
        mount.setPosition(x, y, mountZ);
        world.addEntity(mount);
        wall.mounts.add(mount);
        wall.allEntities.add(mount);

        ShulkerEntity shulker = new ShulkerEntity(EntityType.SHULKER, world);
        shulker.setId(nextLocalEntityId());
        shulker.setInvisible(true);
        shulker.setAiDisabled(true);
        shulker.setSilent(true);
        shulker.setInvulnerable(true);
        shulker.setPosition(x, y, mountZ);
        world.addEntity(shulker);
        shulker.startRiding(mount);
        wall.allEntities.add(shulker);

        if (withDisplay) {
            DisplayEntity.BlockDisplayEntity display =
                    new DisplayEntity.BlockDisplayEntity(EntityType.BLOCK_DISPLAY, world);
            display.setId(nextLocalEntityId());
            display.setBlockState(state);
            display.setInvulnerable(true);
            display.setPosition(x + DISPLAY_X_OFFSET, y + PASSENGER_Y_OFFSET_ESTIMATE, z);
            world.addEntity(display);
            wall.displays.add(display);
            wall.allEntities.add(display);
        } else {
            wall.displays.add(null);
        }
    }

    private static void updateMountPositions(ActiveWall wall) {
        boolean[] solid = WallShapeDataMg.solidCells(wall.shapeIndex);
        WallShapeData.Cell[] cells = WallShapeDataMg.cells();
        if (solid == null) return;
        boolean[] needsBlocker = WallShapeDataMg.needsBlocker(wall.shapeIndex);

        int thickness = thicknessFor(wall.shapeIndex);
        int index = 0;
        for (int i = 0; i < cells.length && index < wall.mounts.size(); i++) {
            if (!isBlocked(solid, needsBlocker, i)) continue;
            for (int k = 0; k < thickness && index < wall.mounts.size(); k++, index++) {
                double x = wall.x - k, y = BASE_Y + cells[i].y(), z = BASE_Z + cells[i].z();
                wall.mounts.get(index).setPosition(x, y, z + MOUNT_Z_OFFSET);
                Entity display = wall.displays.get(index);
                if (display != null) {
                    display.setPosition(x + DISPLAY_X_OFFSET, y + PASSENGER_Y_OFFSET_ESTIMATE, z);
                }
            }
        }
    }

    private static void clearWalls() {
        for (ActiveWall wall : walls) {
            for (Entity entity : wall.allEntities) {
                entity.discard();
            }
        }
        walls.clear();
    }

    private static BlockState blockStateFor(int shapeIndex) {
        String colorName;
        if (shapeIndex <= WallScheduleGeneratorMg.REGULAR_MAX) {
            // Regular tier is a 10/10/10 split, not uniformly yellow — confirmed
            // against the live datapack (shapes 1-10 yellow, 11-20 green, 21-30 blue).
            colorName = shapeIndex <= 10 ? "yellow" : shapeIndex <= 20 ? "green" : "blue";
        } else if (shapeIndex <= WallScheduleGeneratorMg.MAGENTA_MAX) {
            colorName = "magenta";
        } else {
            colorName = "orange";
        }
        Block block = Registries.BLOCK.get(Identifier.of("minecraft", colorName + "_concrete_powder"));
        return block.getDefaultState();
    }
}
