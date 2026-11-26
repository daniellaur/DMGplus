package github.daniellaur.dmgplus.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.item.Items;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class CowStrikeHitscan {

    private static final double RANGE = 100.0;
    private static final double PARTICLE_STEP = 0.3;

    // Mirrors the plugin's own COOLDOWN_TICKS (CowStrike.java) so clicking faster than
    // the server actually allows doesn't fire a local sound/beam/ammo-decrement for a
    // shot the server is just going to silently drop anyway (it never resyncs the
    // client's cooldown state until the accepted shot's cooldown packet round-trips
    // back — until then the vanilla cooldown manager reads as not-on-cooldown).
    private static final int LOCAL_COOLDOWN_TICKS = 5;

    private static boolean wasAttackDown = false;
    private static int     localCooldownTicks = 0;

    public static void register() {
        ClientTickEvents.START_CLIENT_TICK.register(CowStrikeHitscan::tick);
    }

    private static void tick(Minecraft client) {
        if (localCooldownTicks > 0) localCooldownTicks--;

        if (client.player == null || client.level == null) return;

        boolean attackDown = client.options.keyAttack.isDown();
        boolean justPressed = attackDown && !wasAttackDown;
        wasAttackDown = attackDown;

        if (!justPressed) return;
        if (!CowStrikeState.isInContext()) return;
        if (CowStrikeState.isNoThrow()) return;
        if (client.player.isSpectator()) return;
        if (client.player.getMainHandItem().getItem() != Items.CROSSBOW) return;
        if (client.player.getCooldowns().isOnCooldown(client.player.getMainHandItem())) return;
        if (localCooldownTicks > 0) return;
        if (CowStrikeState.isReloading()) return;
        if (CowStrikeState.getAmmo() <= 0) return;
        if (!ClientPlayNetworking.canSend(DmgplusClient.COWSTRIKE_SHOOT_ID)) return;

        fire(client);
        localCooldownTicks = LOCAL_COOLDOWN_TICKS;
    }

    private static void fire(Minecraft client) {
        AbstractClientPlayer player = client.player;
        Vec3 eye = player.getEyePosition();
        Vec3 dir = player.getViewVector(1.0f);
        Vec3 farEnd = eye.add(dir.scale(RANGE));

        BlockHitResult blockHit = client.level.clip(new ClipContext(
                eye, farEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double beamLength = blockHit.getType() == HitResult.Type.BLOCK
                ? eye.distanceTo(blockHit.getLocation())
                : RANGE;

        Vec3 beamEnd = eye.add(dir.scale(beamLength));

        List<UUID> hits = new ArrayList<>();
        for (AbstractClientPlayer other : client.level.players()) {
            if (other == player) continue;
            if (other.isSpectator()) continue;
            AABB box = other.getBoundingBox();
            if (box.clip(eye, beamEnd).isPresent()) {
                hits.add(other.getUUID());
            }
        }

        drawBeam(client, eye, dir, beamLength);
        playShotSound(client, player);
        CowStrikeState.predictLocalShotFired();

        ClientPlayNetworking.send(new DmgplusClient.ShootPayload(
                eye.x, eye.y, eye.z, dir.x, dir.y, dir.z, hits));
    }

    private static void drawBeam(Minecraft client, Vec3 eye, Vec3 dir, double length) {
        for (double d = 0; d <= length; d += PARTICLE_STEP) {
            Vec3 p = eye.add(dir.scale(d));
            client.level.addParticle(ParticleTypes.CRIT, p.x, p.y, p.z, 0, 0, 0);
        }
    }

    private static void playShotSound(Minecraft client, AbstractClientPlayer player) {
        client.getSoundManager().play(new SimpleSoundInstance(
                SoundEvents.ARROW_SHOOT, SoundSource.AMBIENT,
                3.0f, 2.0f, SoundInstance.createUnseededRandom(),
                player.getX(), player.getY(), player.getZ()
        ));
    }
}
