package dev.phonemod.phone.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Window;
import dev.phonemod.phone.render.PhoneScreenTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
   @Redirect(
      method = "draw",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;getMainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;")
   )
   private RenderTarget phone$target(Minecraft mc) {
      RenderTarget t = PhoneScreenTexture.passTarget();
      return t != null ? t : mc.getMainRenderTarget();
   }

   @Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getWidth()I"))
   private int phone$width(Window w) {
      RenderTarget t = PhoneScreenTexture.passTarget();
      return t != null ? t.width : w.getWidth();
   }

   @Redirect(method = {"draw", "enableScissor"}, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getHeight()I"))
   private int phone$height(Window w) {
      RenderTarget t = PhoneScreenTexture.passTarget();
      return t != null ? t.height : w.getHeight();
   }

   @Redirect(method = {"draw", "enableScissor"}, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getGuiScale()I"))
   private int phone$scale(Window w) {
      return PhoneScreenTexture.passTarget() != null ? PhoneScreenTexture.passScale() : w.getGuiScale();
   }
}
