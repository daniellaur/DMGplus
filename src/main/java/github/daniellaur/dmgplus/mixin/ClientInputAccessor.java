package github.daniellaur.dmgplus.mixin;

import net.minecraft.client.player.ClientInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * keyPresses/moveVector are declared on ClientInput itself, not on its KeyboardInput
 * subclass - @Shadow-ing them directly from a mixin targeting KeyboardInput fails at
 * class-load time ("not located in the target class"), crashing the client the moment
 * it enters a world. An accessor mixin on the class that actually declares them, used
 * via this interface from a KeyboardInput instance (which inherits it), avoids that.
 */
@Mixin(ClientInput.class)
public interface ClientInputAccessor {

    @Accessor("keyPresses")
    void setKeyPresses(Input value);

    @Accessor("moveVector")
    void setMoveVector(Vec2 value);
}
