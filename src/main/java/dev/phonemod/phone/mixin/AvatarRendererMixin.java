package dev.phonemod.phone.mixin;

import dev.phonemod.phone.net.PhoneSeen;
import dev.phonemod.phone.render.SelfieCam;
import dev.phonemod.phone.render.SelfieView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
   @Inject(
      method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
      at = @At("TAIL"),
      require = 0
   )
   private void phone$holdPhone(Avatar entity, AvatarRenderState state, float partialTick, CallbackInfo ci) {
      try {
         if (SelfieCam.inPass() && entity == Minecraft.getInstance().player) {
            if (SelfieView.phoneLeft()) {
               state.leftArmPose = ArmPose.EMPTY;
            } else {
               state.rightArmPose = ArmPose.EMPTY;
            }

            if (!SelfieCam.passFlat && !entity.isPassenger()) {
               // face the phone like a real selfie: turn the body to where the head looks, so the holding shoulder
               // stays beside the face and its arm never crosses it (a rider keeps the mount's body turn)
               float head = state.isUpsideDown ? -state.yRot : state.yRot;
               state.bodyRot += head;
               state.yRot = 0.0F;
            }

            state.id = -2147483641;
            state.nameTag = null;
            return;
         }

         PhoneSeen.Holding h = PhoneSeen.of(entity.getUUID());
         PhoneSeen.rememberEntity(state.id, h);
         if (h == null) {
            return;
         }

         ArmPose pose = ArmPose.SPYGLASS;
         if (state.mainArm == HumanoidArm.RIGHT) {
            state.leftArmPose = pose;
         } else {
            state.rightArmPose = pose;
         }
      } catch (Throwable var7) {
      }
   }
}
