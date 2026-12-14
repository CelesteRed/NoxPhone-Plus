package dev.phonemod.phone.mixin;

import dev.phonemod.phone.render.SelfieCam;
import dev.phonemod.phone.render.SelfieView;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
   @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"), require = 0)
   private void phone$selfieArm(HumanoidRenderState state, CallbackInfo ci) {
      if (state instanceof AvatarRenderState a && a.id == -2147483641) {
         HumanoidModel<?> m = (HumanoidModel<?>)(Object)this;
         boolean left = SelfieView.phoneLeft();
         ModelPart arm = left ? m.leftArm : m.rightArm;
         if (SelfieCam.inPass()) {
            arm.xRot = (float) (-Math.PI / 2) + SelfieCam.armDown();
            arm.yRot = m.head.yRot + (left ? -SelfieCam.armOut() : SelfieCam.armOut());
            arm.yScale = SelfieCam.passFov > 85.0F ? SelfieCam.WIDE_STRETCH : 1.0F;
         } else {
            arm.yScale = 1.0F;
            arm.xRot = SelfieView.ARM_X;
            arm.yRot = (left ? 1 : -1) * SelfieView.ARM_Y;
         }

         arm.zRot = 0.0F;
      }
   }
}
