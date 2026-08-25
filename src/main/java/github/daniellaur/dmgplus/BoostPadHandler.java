package github.daniellaur.dmgplus;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;

public class BoostPadHandler {

    // Sneaking lets a player creep right up to a pad's edge without falling, so by the
    // time they release sneak and press jump their hitbox can have nudged fully off the
    // pad for a tick or two even though they were standing on it a moment earlier. This
    // short grace window still honors the boost in that case without being long enough
    // to let someone just walk past a pad and jump later for a free launch.
    private static final int GRACE_TICKS = 3;

    private static BoostPadConfig lastPad     = null;
    private static int            ticksOffPad = GRACE_TICKS + 1;

    public static void register() {
        ClientTickEvents.START_CLIENT_TICK.register(BoostPadHandler::tick);
    }

    public static void reset() {
        lastPad     = null;
        ticksOffPad = GRACE_TICKS + 1;
    }

    private static void tick(MinecraftClient client) {
        if (client.player == null || client.world == null) return;

        BoostPadConfig cfg = getBoostPadUnder(client, client.player);
        if (cfg != null) {
            lastPad     = cfg;
            ticksOffPad = 0;
        } else if (ticksOffPad <= GRACE_TICKS) {
            ticksOffPad++;
        }
    }

    /**
     * Returns the most recently stood-on pad if still within the grace window, and
     * consumes it so the same pad visit can't fire a second boost without a fresh
     * landing on it.
     */
    public static BoostPadConfig consumeRecentPad() {
        if (ticksOffPad > GRACE_TICKS) return null;
        BoostPadConfig cfg = lastPad;
        ticksOffPad = GRACE_TICKS + 1;
        return cfg;
    }

    private static BoostPadConfig getBoostPadUnder(MinecraftClient client, ClientPlayerEntity player) {
        int y = BlockPos.ofFloored(player.getX(), player.getY() - 0.2, player.getZ()).getY();
        double r = 0.3;
        for (double dx : new double[]{-r, r}) {
            for (double dz : new double[]{-r, r}) {
                int bx = (int) Math.floor(player.getX() + dx);
                int bz = (int) Math.floor(player.getZ() + dz);
                String blockId = Registries.BLOCK.getId(
                        client.world.getBlockState(new BlockPos(bx, y, bz)).getBlock()).toString();
                BoostPadConfig cfg = BoostPadRegistry.get(blockId);
                if (cfg != null) return cfg;
            }
        }
        return null;
    }
}
