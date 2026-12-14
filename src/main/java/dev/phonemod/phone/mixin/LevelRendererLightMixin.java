package dev.phonemod.phone.mixin;

import dev.phonemod.phone.render.Flashlight;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelRenderer.BrightnessGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererLightMixin {
   @Inject(
      method = "getLightColor(Lnet/minecraft/client/renderer/LevelRenderer$BrightnessGetter;Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
      at = @At("RETURN"),
      cancellable = true,
      require = 0
   )
   private static void phone$flashlight(BrightnessGetter getter, BlockAndTintGetter level, BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
      int extra = Flashlight.levelAt(pos);
      if (extra > 0) {
         cir.setReturnValue(Flashlight.brighten(cir.getReturnValueI(), extra));
      }
   }
}
