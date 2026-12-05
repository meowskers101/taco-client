package net.tacoplus.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Accessor("rightClickDelay")
    int tacoplus$getRightClickDelay();

    @Accessor("rightClickDelay")
    void tacoplus$setRightClickDelay(int value);
}
