package github.daniellaur.dmgplus.client.microgame;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import github.daniellaur.dmgplus.client.DmgplusClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft side of the microgame "console": a full-screen Screen that forwards time, input
 * and drawing to {@link MicrogameController}. Stays open across rounds; the plugin closes it
 * (microgame:stop) when the session ends or the player is out.
 */
public final class MicrogameScreen extends Screen implements MicrogameController.Listener {

    private final MicrogameController controller = new MicrogameController(this);

    MicrogameScreen() {
        super(Component.literal("Super Steve"));
    }

    void beginRound(DmgplusClient.MicrogameStartPayload payload, Microgame game) {
        controller.beginRound(payload.round(), payload.totalRounds(), game, payload.seed(), payload.speed(),
                payload.introMs(), payload.durationMs(), payload.score(),
                payload.teamName(), payload.teamColor(), System.currentTimeMillis());
    }

    void updateTeams(DmgplusClient.MicrogameTeamStatePayload payload) {
        List<TeamBoard.Standing> teams = new ArrayList<>(payload.teams().size());
        for (DmgplusClient.TeamEntry e : payload.teams()) {
            teams.add(new TeamBoard.Standing(e.name(), e.color(), e.progress(), e.goal(), e.place(), e.mine()));
        }
        controller.updateTeams(payload.round(), new TeamBoard(List.copyOf(teams)));
    }

    void roundScored(DmgplusClient.MicrogameScorePayload payload) {
        controller.roundScored(payload.round(), payload.points(), payload.total(), payload.placement());
    }

    void showPage(github.daniellaur.dmgplus.client.screen.EventPage page) {
        controller.showPage(page, System.currentTimeMillis());
    }

    // ---------------------------------------------------------------- controller callbacks

    @Override
    public void onResult(int round, boolean success, int timeMs) {
        MicrogameClient.sendResult(round, success, timeMs);
    }

    @Override
    public void onScore(int round, int score) {
        MicrogameClient.sendScore(round, score);
    }

    @Override
    public void onSound(Sfx sfx) {
        switch (sfx) {
            case INTRO -> play(SoundEvents.NOTE_BLOCK_BELL, 1.2f, 0.7f);
            case SPEED_UP -> play(SoundEvents.NOTE_BLOCK_BELL, 1.8f, 0.9f);
            case TICK -> play(SoundEvents.NOTE_BLOCK_HAT, 1.4f, 0.6f);
            case WIN -> play(SoundEvents.PLAYER_LEVELUP, 1.6f, 0.5f);
            case LOSE -> play(SoundEvents.VILLAGER_NO, 1f, 0.7f);
            case GAME_OVER -> play(SoundEvents.PLAYER_DEATH, 1f, 1f);
            case HURT -> play(SoundEvents.PLAYER_HURT, 1f, 0.9f);
            case LAND_GRAVEL -> play(SoundEvents.GRAVEL_BREAK, varied(1f), 0.35f);
            case LAND_ANVIL -> play(SoundEvents.ANVIL_LAND, varied(1.2f), 0.3f);
            case BOW -> play(SoundEvents.ARROW_SHOOT, varied(1.1f), 0.7f);
            case ARROW_HIT -> play(SoundEvents.ARROW_HIT_PLAYER, 1f, 0.8f);
            case ARROW_MISS -> play(SoundEvents.ARROW_HIT, varied(1f), 0.5f);
            case DIG -> play(SoundEvents.STONE_HIT, varied(0.9f), 0.8f);
            case BREAK -> play(SoundEvents.STONE_BREAK, 1f, 1f);
            case XP -> play(SoundEvents.EXPERIENCE_ORB_PICKUP, varied(1f), 0.6f);
            case JUMP -> play(SoundEvents.GRASS_STEP, varied(1.1f), 0.6f);
            case LAVA -> play(SoundEvents.LAVA_POP, 1f, 1f);
            case CLICK -> play(SoundEvents.UI_BUTTON_CLICK, 1f, 0.4f);
            case CRAFT -> play(SoundEvents.ITEM_PICKUP, 1f, 0.8f);
            case WRONG -> play(SoundEvents.NOTE_BLOCK_BASS, 0.6f, 1f);
            case DIG_HARD -> play(SoundEvents.NETHERITE_BLOCK_HIT, varied(0.8f), 0.6f);
            case BREAK_HARD -> play(SoundEvents.ANCIENT_DEBRIS_BREAK, 0.9f, 1f);
            case PLACE -> play(SoundEvents.WOOL_PLACE, varied(1f), 0.9f);
            case TOPPLE -> play(SoundEvents.WOOL_BREAK, varied(0.8f), 0.7f);
            case CATCH -> play(SoundEvents.ITEM_PICKUP, varied(1.2f), 0.6f);
            case EXPLODE -> play(SoundEvents.GENERIC_EXPLODE, varied(1.3f), 0.35f);
            case CAST -> play(SoundEvents.FISHING_BOBBER_THROW, varied(1f), 0.7f);
            case BITE -> play(SoundEvents.FISHING_BOBBER_SPLASH, 1f, 0.9f);
            case REEL -> play(SoundEvents.FISHING_BOBBER_RETRIEVE, 1f, 0.9f);
            case BREW_STEP -> play(SoundEvents.NOTE_BLOCK_PLING, varied(1.4f), 0.5f);
            case BREW -> play(SoundEvents.BREWING_STAND_BREW, 1f, 0.9f);
            case NOTE_1, NOTE_2, NOTE_3, NOTE_4, NOTE_5, NOTE_6, NOTE_7, NOTE_8, NOTE_9, NOTE_10 ->
                    play(SoundEvents.NOTE_BLOCK_HARP, notePitch(sfx.ordinal() - Sfx.NOTE_1.ordinal()), 0.9f);
            case MOB_HIT -> play(SoundEvents.ZOMBIE_HURT, varied(1f), 0.6f);
            case MOB_DIE -> play(SoundEvents.ZOMBIE_DEATH, varied(1f), 0.6f);
            case SKELETON_HIT -> play(SoundEvents.SKELETON_HURT, varied(1f), 0.6f);
            case SPIDER_DIE -> play(SoundEvents.SPIDER_DEATH, varied(1f), 0.6f);
            case CREEPER_FUSE -> play(SoundEvents.CREEPER_PRIMED, 1f, 0.7f);
            case ROCKET -> play(SoundEvents.FIREWORK_ROCKET_LAUNCH, varied(1f), 0.7f);
            case WHOOSH -> play(SoundEvents.PHANTOM_FLAP, varied(1.2f), 0.5f);
            case SLIME -> play(SoundEvents.SLIME_JUMP, varied(1f), 0.6f);
            case MINECART -> play(SoundEvents.ANVIL_USE, varied(1.6f), 0.25f);
            case CHEST -> play(SoundEvents.CHEST_OPEN, varied(1f), 0.6f);
            case BUTTON -> play(SoundEvents.STONE_BUTTON_CLICK_ON, varied(1f), 0.5f);
        }
    }

    /** Major pentatonic steps on the note block's two-octave range (pitch 0.5 .. 2.0). */
    private static final int[] PENTATONIC = {0, 2, 4, 7, 9, 12, 14, 16, 19, 21};

    private static float notePitch(int index) {
        return (float) Math.pow(2, (PENTATONIC[Math.max(0, Math.min(9, index))] - 12) / 12.0);
    }

    /** A little pitch variation so repeated sounds don't feel robotic. */
    private static float varied(float pitch) {
        return pitch * (0.9f + (float) Math.random() * 0.2f);
    }

    private void play(Holder<SoundEvent> sound, float pitch, float volume) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound.value(), pitch, volume));
    }

    private void play(SoundEvent sound, float pitch, float volume) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    // ---------------------------------------------------------------- logic & input

    @Override
    public void tick() {
        controller.tick(pollInput(), System.currentTimeMillis());
    }

    private MicrogameInput pollInput() {
        Window window = minecraft.getWindow();
        return new MicrogameInput(
                down(window, Keys.A) || down(window, Keys.LEFT),
                down(window, Keys.D) || down(window, Keys.RIGHT),
                down(window, Keys.W) || down(window, Keys.UP),
                down(window, Keys.S) || down(window, Keys.DOWN));
    }

    private static boolean down(Window window, int key) {
        return InputConstants.isKeyDown(window, key);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        controller.keyPressed(event.key());
        // Swallow everything: no inventory, chat or escape mid-game.
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        controller.keyReleased(event.key());
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT || event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            controller.mousePressed(event.x(), event.y(), event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT || event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            controller.mouseReleased(event.x(), event.y(), event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        }
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // The controller paints its own backdrop; skipping vanilla's blur keeps the world hidden.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        // Exact (fractional) cursor position for aiming games.
        var mouse = minecraft.mouseHandler;
        var window = minecraft.getWindow();
        controller.mouseMoved(mouse.xpos() * width / window.getScreenWidth(), mouse.ypos() * height / window.getScreenHeight());
        GuiPainter painter = new GuiPainter(g, font);
        controller.render(painter, width, height, minecraft.getWindow().getGuiScale(),
                Math.clamp(partialTick, 0f, 1f), System.currentTimeMillis());
        painter.flush();
    }
}
