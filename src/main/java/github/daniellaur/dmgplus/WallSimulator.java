package github.daniellaur.dmgplus;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import java.util.ArrayList;
import java.util.List;

/**
 * Owns the entire client-side wall match: given a seed (from {@code wall_seed}), it
 * generates the wall sequence itself, advances it against the client's own tick clock
 * (not the server's), spawns/moves/despawns purely client-local visuals, and exposes
 * the current solid geometry for {@link WallCollisionHandler} to check against.
 *
 * Nothing here ever touches the server: a client without this mod never sees or is
 * affected by any of it, by construction.
 *
 * Each solid cell is an invisible armor stand ("mount") carrying a real shulker
 * passenger, matching the original datapack's own entity structure: a shulker (NoAI,
 * invisible — this is the one that actually provides vanilla collision, confirmed by
 * testing) rides the mount via {@code startRiding()} and follows it automatically every
 * tick via vanilla's own passenger-mounting math. The block_display (visual only)
 * turned out *not* to follow a vehicle the same way displays don't route through the
 * normal passenger-follow path, so it's repositioned manually each tick instead, with
 * {@link #PASSENGER_Y_OFFSET_ESTIMATE}/{@link #MOUNT_Z_OFFSET}/{@link #DISPLAY_X_OFFSET}
 * (all calibrated empirically against how the mount/shulker actually render) keeping it
 * visually aligned with where the mount/shulker really end up.
 *
 * Non-solid cells that are exactly one block tall (solid above and below) also get a
 * mount+shulker — just no display — so a gap too short to stand in still looks open
 * but actually blocks a crouched/crawling player from clipping through it (see
 * {@link WallShapeData#needsBlocker}).
 */
public class WallSimulator {

    private static final Identifier ARENA_DIMENSION = Identifier.fromNamespaceAndPath("minecraft", "blockdash");

    // Anchor geometry, matching the original datapack's marker/spawn constants.
    private static final double SPAWN_X   = -20.0;
    private static final double DESPAWN_X = 17.0;
    private static final double BASE_Y    = 28.025;
    private static final double BASE_Z    = 0.0;

    private static final int SIDEWAYS_HALF_PERIOD_TICKS = 40; // 40 ticks up, 40 down = 80-tick cycle
    private static final double SIDEWAYS_STEP = 0.030;

    // The display is positioned manually (see spawnMount/updateMountPositions — displays
    // don't follow a vehicle via startRiding()), so unlike the mount/shulker it needs
    // this baked in explicitly to end up at the same height a real passenger mounts at.
    // Also used to approximate where the knockback-trigger box sits (solidCells()).
    private static final double PASSENGER_Y_OFFSET_ESTIMATE = 1.975;

    // The mount (and so the shulker riding it) needs an extra +0.5 in Z that the
    // display doesn't — confirmed by testing.
    private static final double MOUNT_Z_OFFSET = 0.5;

    // The display also needs its own -0.5 in X that the mount/shulker don't —
    // confirmed by testing.
    private static final double DISPLAY_X_OFFSET = -0.5;

    // The datapack places every wall shape 2-3 times at slightly offset X positions to
    // give it real thickness (regular shapes twice, magenta/orange/red three times) —
    // confirmed by place.mcfunction's repeated dispatch-with-tp-shift blocks. Modelled
    // here as a single contiguous slab of this many blocks, front edge at wall.x.
    private static final int THICKNESS_REGULAR = 2;
    private static final int THICKNESS_SPECIAL = 3;

    // These are AIR gaps — the open space between the trailing edge of one wall and
    // the leading edge of the next — not spawn-to-spawn distances. Since a wall's
    // thickness eats into that spawn-to-spawn distance, the actual trigger distance
    // has to add the triggering wall's own thickness back in (see gapAfter()).
    private static final double NORMAL_AIR_GAP  = 9.0;
    private static final double SPECIAL_AIR_GAP = 3.0; // magenta/orange/red, consecutive within the cluster only, at the slowest configured speed
    // Extra air gap specifically entering the cluster (regular->magenta) or leaving it
    // (last special in the cluster, whether orange or red, -> regular) — NOT applied
    // between two special colours within the cluster (e.g. orange->red).
    private static final double CLUSTER_BOUNDARY_EXTRA_GAP = 1.0;

    // The magenta/orange/red gap widens as the match speeds up, so it doesn't get
    // proportionally harder to react to at high speed: +0.25 blocks of gap for every
    // +0.05 increase in bd_speed (matching the plugin's bd_speed level spacing —
    // config.yml's wallSpeed.bd_speed table steps by 0.05 per level), anchored so the
    // slowest configured speed (0.200, bd_speed level 1) keeps exactly SPECIAL_AIR_GAP.
    private static final double SPECIAL_GAP_BASE_SPEED  = 0.200;
    private static final double SPECIAL_GAP_SPEED_SCALE = 5.0; // 0.25 gap / 0.05 speed

    // Rough "one new wall roughly every second" heuristic used only to pick a sensible
    // starting slot for a mid-match spectator join — cosmetic only, not gameplay-critical
    // (a rejoining player is eliminated regardless, per design).
    private static final double ASSUMED_MS_PER_SLOT = 1000.0;

    private static long seed;
    private static boolean active = false;
    private static int nextSlot = 1;
    private static int sidewaysTick = 0;
    private static long nextWallInstanceId = 1;

    private static double bdSpeed = 0;
    private static boolean sidewaysActive = false;

    // Real Minecraft entity IDs are server-assigned, non-negative counters. Our
    // entities never go through the server at all, so left to Entity's own default ID
    // assignment they'd eventually collide with a real server entity's ID and corrupt
    // that entity's client-side state (observed as an "update_attributes on a
    // non-living entity" crash). Negative IDs are never handed out by vanilla, so this
    // counter can never collide with anything real.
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
        final List<ArmorStand> mounts = new ArrayList<>();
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

    public record SolidCell(long wallInstanceId, int cellIndex, AABB box) {}

    private WallSimulator() {}

    public static void registerTick() {
        ClientTickEvents.END_CLIENT_TICK.register(WallSimulator::tick);
    }

    /** Called on receiving a {@code wall_seed} packet — starts (or restarts) the simulation. */
    public static void start(long seedValue, long elapsedMillis) {
        clearWalls();
        seed = seedValue;
        active = true;
        sidewaysTick = 0;
        long elapsedSlots = Math.max(0, Math.round(elapsedMillis / ASSUMED_MS_PER_SLOT));
        nextSlot = 1 + (int) Math.min(Integer.MAX_VALUE - 1, elapsedSlots);
    }

    /** Called on receiving a {@code wall_stop} packet. */
    public static void stop() {
        active = false;
        clearWalls();
    }

    public static void setVelocity(double bdSpeedValue, boolean sidewaysActiveValue) {
        bdSpeed = Double.isFinite(bdSpeedValue) ? bdSpeedValue : 0;
        sidewaysActive = sidewaysActiveValue;
    }

    public static boolean isActive() {
        return active;
    }

    /** Every currently-blocked cell box (solid or a too-short-to-stand-in gap), for the knockback shove. */
    public static List<SolidCell> solidCells() {
        List<SolidCell> out = new ArrayList<>();
        double sidewaysOffset = currentSidewaysOffset();
        for (ActiveWall wall : walls) {
            boolean[] solid = WallShapeData.solidCells(wall.shapeIndex);
            if (solid == null) continue;
            boolean[] needsBlocker = WallShapeData.needsBlocker(wall.shapeIndex);
            WallShapeData.Cell[] cells = WallShapeData.cells();
            int thickness = thicknessFor(wall.shapeIndex);
            double backX = wall.x - (thickness - 1);
            for (int i = 0; i < cells.length; i++) {
                if (!isBlocked(solid, needsBlocker, i)) continue;
                double y = BASE_Y + PASSENGER_Y_OFFSET_ESTIMATE + cells[i].y();
                double z = BASE_Z + cells[i].z() + sidewaysOffset + MOUNT_Z_OFFSET;
                AABB box = new AABB(backX - 0.5, y, z - 0.5, wall.x + 0.5, y + 1.0, z + 0.5);
                out.add(new SolidCell(wall.instanceId, i, box));
            }
        }
        return out;
    }

    private static boolean isBlocked(boolean[] solid, boolean[] needsBlocker, int i) {
        return solid[i] || (needsBlocker != null && needsBlocker[i]);
    }

    private static int thicknessFor(int shapeIndex) {
        return shapeIndex <= WallScheduleGenerator.REGULAR_MAX ? THICKNESS_REGULAR : THICKNESS_SPECIAL;
    }

    /**
     * Distance (in blocks travelled from spawn) before a wall in this slot queues the
     * next one. A wall's thickness extends backward from its leading edge (wall.x), so
     * spawning the next wall exactly {@code airGap} blocks after this one's spawn would
     * actually leave less open space than that — this wall's own thickness eats into
     * it. Adding (thickness - 1) back to the trigger distance corrects for that, so the
     * real open-air gap between walls matches airGap exactly regardless of thickness.
     */
    private static double gapAfter(int slot) {
        boolean thisSpecial = WallScheduleGenerator.colorForSlot(slot) != WallScheduleGenerator.Color.REGULAR;
        boolean nextSpecial = WallScheduleGenerator.colorForSlot(slot + 1) != WallScheduleGenerator.Color.REGULAR;
        double airGap;
        if (thisSpecial && nextSpecial) {
            airGap = currentSpecialAirGap();
        } else if (thisSpecial != nextSpecial) {
            airGap = NORMAL_AIR_GAP + CLUSTER_BOUNDARY_EXTRA_GAP;
        } else {
            airGap = NORMAL_AIR_GAP;
        }
        int thisThickness = thisSpecial ? THICKNESS_SPECIAL : THICKNESS_REGULAR;
        return airGap + thisThickness - 1;
    }

    /** See SPECIAL_GAP_BASE_SPEED/SPECIAL_GAP_SPEED_SCALE — never scales below the base gap. */
    private static double currentSpecialAirGap() {
        return Math.max(SPECIAL_AIR_GAP,
                SPECIAL_AIR_GAP + SPECIAL_GAP_SPEED_SCALE * (bdSpeed - SPECIAL_GAP_BASE_SPEED));
    }

    private static void tick(Minecraft client) {
        if (!active) return;
        if (client.level == null) return;
        if (!client.level.dimension().identifier().equals(ARENA_DIMENSION)) return;

        if (sidewaysActive) {
            sidewaysTick = (sidewaysTick + 1) % (2 * SIDEWAYS_HALF_PERIOD_TICKS);
        }

        if (walls.isEmpty()) {
            spawnWall(client.level);
        }

        for (ActiveWall wall : walls) {
            wall.x += bdSpeed;
        }

        // Every wall gets its own chance to trigger the next spawn once it crosses its
        // own queue threshold — not just the frontmost. Checking only walls[0] meant a
        // second wall's crossing went unnoticed while it rode along at index 1, only
        // firing (immediately, since it was already well past threshold) the instant
        // the first wall despawned and it became index 0 — producing exactly the
        // "spawns in pairs with gaps" bug this fixes.
        List<ActiveWall> toQueue = new ArrayList<>();
        for (ActiveWall wall : walls) {
            if (!wall.queuedNext && wall.x >= SPAWN_X + gapAfter(wall.slot)) {
                wall.queuedNext = true;
                toQueue.add(wall);
            }
        }
        for (int i = 0; i < toQueue.size(); i++) {
            spawnWall(client.level);
        }

        double sidewaysOffset = currentSidewaysOffset();
        List<ActiveWall> toRemove = new ArrayList<>();
        for (ActiveWall wall : walls) {
            if (wall.x >= DESPAWN_X) {
                toRemove.add(wall);
                continue;
            }
            updateMountPositions(wall, sidewaysOffset);
        }
        for (ActiveWall wall : toRemove) {
            despawnWall(wall);
        }
    }

    private static double currentSidewaysOffset() {
        if (sidewaysTick <= SIDEWAYS_HALF_PERIOD_TICKS) {
            return sidewaysTick * SIDEWAYS_STEP;
        }
        return (2 * SIDEWAYS_HALF_PERIOD_TICKS - sidewaysTick) * SIDEWAYS_STEP;
    }

    private static void spawnWall(ClientLevel world) {
        int slot = nextSlot++;
        int shapeIndex = WallScheduleGenerator.shapeForSlot(seed, slot);
        ActiveWall wall = new ActiveWall(nextWallInstanceId++, slot, shapeIndex, SPAWN_X);
        walls.add(wall);

        boolean[] solid = WallShapeData.solidCells(shapeIndex);
        WallShapeData.Cell[] cells = WallShapeData.cells();
        if (solid == null) return;
        boolean[] needsBlocker = WallShapeData.needsBlocker(shapeIndex);

        BlockState state = blockStateFor(shapeIndex);
        int thickness = thicknessFor(shapeIndex);
        double sidewaysOffset = currentSidewaysOffset();
        for (int i = 0; i < cells.length; i++) {
            if (!isBlocked(solid, needsBlocker, i)) continue;
            boolean withDisplay = solid[i];
            for (int k = 0; k < thickness; k++) {
                spawnMount(world, wall, wall.x - k, BASE_Y + cells[i].y(),
                        BASE_Z + cells[i].z() + sidewaysOffset, state, withDisplay);
            }
        }
    }

    /** x/y/z here is the "grid" position — the mount/shulker and display each apply their own offset from it. */
    private static void spawnMount(ClientLevel world, ActiveWall wall,
                                    double x, double y, double z, BlockState state, boolean withDisplay) {
        double mountZ = z + MOUNT_Z_OFFSET;

        ArmorStand mount = new ArmorStand(EntityTypes.ARMOR_STAND, world);
        mount.setId(nextLocalEntityId());
        mount.setInvisible(true);
        mount.setInvulnerable(true);
        mount.setSilent(true);
        mount.setNoGravity(true);
        mount.setPos(x, y, mountZ);
        world.addEntity(mount);
        wall.mounts.add(mount);
        wall.allEntities.add(mount);

        Shulker shulker = new Shulker(EntityTypes.SHULKER, world);
        shulker.setId(nextLocalEntityId());
        shulker.setInvisible(true);
        shulker.setNoAi(true);
        shulker.setSilent(true);
        shulker.setInvulnerable(true);
        shulker.setPos(x, y, mountZ);
        world.addEntity(shulker);
        shulker.startRiding(mount);
        wall.allEntities.add(shulker);

        if (withDisplay) {
            Display.BlockDisplay display =
                    new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, world);
            display.setId(nextLocalEntityId());
            display.setBlockState(state);
            display.setInvulnerable(true);
            display.setPos(x + DISPLAY_X_OFFSET, y + PASSENGER_Y_OFFSET_ESTIMATE, z);
            world.addEntity(display);
            wall.displays.add(display);
            wall.allEntities.add(display);
        } else {
            wall.displays.add(null);
        }
    }

    private static void updateMountPositions(ActiveWall wall, double sidewaysOffset) {
        boolean[] solid = WallShapeData.solidCells(wall.shapeIndex);
        WallShapeData.Cell[] cells = WallShapeData.cells();
        if (solid == null) return;
        boolean[] needsBlocker = WallShapeData.needsBlocker(wall.shapeIndex);

        int thickness = thicknessFor(wall.shapeIndex);
        int index = 0;
        for (int i = 0; i < cells.length && index < wall.mounts.size(); i++) {
            if (!isBlocked(solid, needsBlocker, i)) continue;
            for (int k = 0; k < thickness && index < wall.mounts.size(); k++, index++) {
                double x = wall.x - k, y = BASE_Y + cells[i].y(), z = BASE_Z + cells[i].z() + sidewaysOffset;
                wall.mounts.get(index).setPos(x, y, z + MOUNT_Z_OFFSET);
                Entity display = wall.displays.get(index);
                if (display != null) {
                    display.setPos(x + DISPLAY_X_OFFSET, y + PASSENGER_Y_OFFSET_ESTIMATE, z);
                }
            }
        }
    }

    private static void despawnWall(ActiveWall wall) {
        for (Entity entity : wall.allEntities) {
            entity.discard();
        }
        walls.remove(wall);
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
        if (shapeIndex <= WallScheduleGenerator.REGULAR_MAX) {
            colorName = shapeIndex <= 25 ? "yellow" : shapeIndex <= 50 ? "green" : "blue";
        } else if (shapeIndex <= WallScheduleGenerator.MAGENTA_MAX) {
            colorName = "magenta";
        } else if (shapeIndex <= WallScheduleGenerator.ORANGE_MAX) {
            colorName = "orange";
        } else {
            colorName = "red";
        }
        Block block = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("minecraft", colorName + "_concrete_powder"));
        return block.defaultBlockState();
    }
}
