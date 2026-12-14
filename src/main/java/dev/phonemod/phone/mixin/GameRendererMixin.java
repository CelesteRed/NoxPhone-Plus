package dev.phonemod.phone.mixin;

import dev.phonemod.phone.media.ViewCapture;
import dev.phonemod.phone.render.PhoneScreenTexture;
import dev.phonemod.phone.render.SelfieCam;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
   @Inject(
      method = "render(Lnet/minecraft/client/DeltaTracker;Z)V",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V")
   )
   private void phone$drawScreen(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
      PhoneScreenTexture.update((GameRenderer)(Object)this, delta);
   }

   @Inject(method = "renderItemInHand(FZLorg/joml/Matrix4f;)V", at = @At("HEAD"), cancellable = true, require = 0)
   private void phone$capture(float partialTick, boolean sleeping, Matrix4f projection, CallbackInfo ci) {
      if (SelfieCam.inPass()) {
         ci.cancel();
      } else {
         ViewCapture.frame();
      }
   }

   @Inject(method = "getFov(Lnet/minecraft/client/Camera;FZ)F", at = @At("HEAD"), cancellable = true, require = 0)
   private void phone$selfieFov(Camera camera, float partialTick, boolean useFovSetting, CallbackInfoReturnable<Float> cir) {
      if (SelfieCam.inPass()) {
         cir.setReturnValue(SelfieCam.passFov);
      }
   }
}
