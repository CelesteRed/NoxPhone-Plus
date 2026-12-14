package dev.phonemod.phone.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.phonemod.phone.Ids;
import dev.phonemod.phone.data.Settings;
import dev.phonemod.phone.media.DynImage;
import dev.phonemod.phone.media.Images;
import dev.phonemod.phone.mixin.GameRendererAccessor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.fog.FogRenderer.FogMode;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class SelfieView {
   public static final Identifier ID = Ids.of("dyn/selfie");
   public static volatile boolean camera;
   public static volatile boolean call;
   public static final int STATE_ID = -2147483641;
   public static float TURN = 22.0F;
   public static float TILT = 10.0F;
   public static float ARM_X = -1.25F;
   public static float ARM_Y = -0.45F;
   public static float TX = 0.0F;
   private static TextureTarget target;
   private static SelfieView.Tex tex;
   private static final DynImage background = new DynImage("selfie_bg", true);
   private static volatile Images.Pixels pendingBg;
   private static boolean warned, valid;

   public static boolean phoneLeft() {
      return !Settings.get().rightHand;
   }

   private SelfieView() {
   }

   public static boolean real() {
      return SelfieCam.usable();
   }

   public static boolean active() {
      return (camera || call) && Minecraft.getInstance().level != null;
   }

   static void invalidate() { valid = false; }

   public static RenderTarget target() {
      return target;
   }

   public static boolean ready() {
      return active() && valid && target != null;
   }

   public static int width() {
      return target == null ? 9 : target.width;
   }

   public static int height() {
      return target == null ? 16 : target.height;
   }

   public static void setBackground(Images.Pixels px) {
      pendingBg = px;
   }

   static void update(GameRenderer gameRenderer, DeltaTracker delta) {
      valid = false;
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer player = mc.player;
      if (player != null) {
         float pt = delta.getGameTimeDeltaPartialTick(false);
         if (SelfieCam.usable()) try {
            RenderTarget main = mc.getMainRenderTarget();
            int ph = main.height;
            int pw = main.width;
            ensure(pw, ph);
            if (SelfieCam.render(gameRenderer, delta, target, pw, ph)) {
               valid = true;
               return;
            }
         } catch (RuntimeException | LinkageError e) {
            SelfieCam.disablePass();
         }

         try {
            RenderTarget main = mc.getMainRenderTarget();
            int gs = mc.getWindow().getGuiScale();
            int ph = Math.min(1920, main.height);
            int pw = Math.min(main.width, Math.round(ph * 9.0F / 16.0F));
            int bw = Math.max(9, pw / gs);
            int bh = Math.max(16, Math.round(bw * 16.0F / 9.0F));
            pw = bw * gs;
            ph = bh * gs;
            if (ph > main.height || pw > main.width) {
               return;
            }

            ensure(pw, ph);
            Images.Pixels p = pendingBg;
            if (p != null) {
               pendingBg = null;
               background.set(p.argb(), p.w(), p.h());
            }

            GameRendererAccessor acc = (GameRendererAccessor)gameRenderer;
            GuiRenderState state = acc.phone$guiRenderState();
            state.reset();
            GuiGraphics gg = new GuiGraphics(mc, state, -1, -1);
            if (background.ready()) {
               gg.blit(background.id, 0, 0, bw, bh, 1.0F, 0.0F, 0.0F, 1.0F);
               gg.fill(0, 0, bw, bh, 570425344);
            } else {
               gg.fillGradient(0, 0, bw, bh, -8410920, -4600352);
            }

            EntityRenderer<? super LocalPlayer, ?> renderer = mc.getEntityRenderDispatcher().getRenderer(player);
            EntityRenderState rs = renderer.createRenderState(player, pt);
            rs.lightCoords = 15728880;
            rs.shadowPieces.clear();
            rs.outlineColor = 0;
            boolean phoneLeft = !Settings.get().rightHand;
            float side = phoneLeft ? 1.0F : -1.0F;
            long t = System.currentTimeMillis();
            float sway = (float)Math.sin(t / 900.0) * 1.5F;
            float bob = (float)Math.sin(t / 1300.0) * 1.0F;
            if (rs instanceof AvatarRenderState a) {
               if (phoneLeft) {
                  a.leftArmPose = ArmPose.EMPTY;
               } else {
                  a.rightArmPose = ArmPose.EMPTY;
               }

               a.id = -2147483641;
            }

            if (rs instanceof LivingEntityRenderState l) {
               float headYaw = Mth.wrapDegrees(player.getYHeadRot() - player.yBodyRot);
               l.bodyRot = 180.0F + side * (TURN + sway);
               l.yRot = -side * (TURN + sway) * 0.8F + Mth.clamp(-headYaw * 0.3F, -12.0F, 12.0F);
               l.xRot = Mth.clamp(player.getXRot() * 0.25F, -10.0F, 10.0F) - 6.0F;
               l.boundingBoxWidth = l.boundingBoxWidth / l.scale;
               l.boundingBoxHeight = l.boundingBoxHeight / l.scale;
               l.scale = 1.0F;
            }

            float scale = bw * 1.0F;
            float eye = player.getEyeHeight() / Math.max(0.01F, player.getScale());
            Vector3f translate = new Vector3f(side * TX, eye - 0.12F, 0.0F);
            Quaternionf look = new Quaternionf().rotateX((float)Math.toRadians(TILT + bob));
            gg.submitEntityRenderState(rs, scale, translate, new Quaternionf().rotateZ((float) Math.PI).mul(look), look, 0, 0, bw, bh);
            acc.phone$guiRenderer().render(acc.phone$fogRenderer().getBuffer(FogMode.NONE));
            state.reset();
            CommandEncoder enc = RenderSystem.getDevice().createCommandEncoder();
            enc.copyTextureToTexture(main.getColorTexture(), target.getColorTexture(), 0, 0, 0, 0, main.height - ph, pw, ph);
            enc.clearColorAndDepthTextures(main.getColorTexture(), 0, main.getDepthTexture(), 1.0);
            valid = true;
         } catch (Throwable var28) {
            valid = false;
            if (!warned) {
               warned = true;
               System.err.println("[phone] selfie failed: " + var28);
               var28.printStackTrace();
            }
         }
      }
   }

   private static void ensure(int w, int h) {
      if (target == null || target.width != w || target.height != h) {
         valid = false;
         if (target != null) {
            target.destroyBuffers();
            target = null;
         }

         SelfieCam.resetSelfie();
         target = new TextureTarget("Phone selfie", w, h, false);
         if (tex == null) {
            tex = new SelfieView.Tex();
            Minecraft.getInstance().getTextureManager().register(ID, tex);
         }

         tex.point(target);
      }
   }

   private static final class Tex extends AbstractTexture {
      void point(RenderTarget t) {
         this.texture = t.getColorTexture();
         this.textureView = t.getColorTextureView();
         this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
      }

      @Override
      public void close() {
         this.texture = null;
         this.textureView = null;
      }
   }
}
