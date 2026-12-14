package dev.phonemod.phone.api;

import dev.phonemod.phone.ui.G;
import dev.phonemod.phone.ui.Theme;
import java.util.List;
import net.minecraft.resources.Identifier;

public abstract class App {
   public static final int STATUS = 18;

   public abstract String id();

   public abstract String name();

   public abstract Identifier icon();

   public String description() {
      return "";
   }

   public String developer() {
      return "Phone";
   }

   /** Human-readable App Store category. */
   public String category() {
      return "Other";
   }

   public String version() {
      return "Not declared";
   }

   public List<String> permissions() {
      return List.of();
   }

   public void onOpen() {
   }

   public void onClose() {
   }

   public void tick() {
   }

   public abstract void render(G var1, int var2, int var3, float var4);

   public boolean mouseClicked(double x, double y, int button) {
      return false;
   }

   public boolean mouseDragged(double x, double y, double dx, double dy) {
      return false;
   }

   public boolean mouseReleased(double x, double y, int button) {
      return false;
   }

   public boolean mouseScrolled(double x, double y, double amount) {
      return false;
   }

   public boolean keyPressed(int key, int modifiers) {
      return false;
   }

   public boolean charTyped(char c) {
      return false;
   }

   public boolean back() {
      return false;
   }

   public boolean lightStatusBar() {
      return Theme.dark();
   }

   public int splashColor() {
      return Theme.bg();
   }

   public boolean fullscreen() {
      return false;
   }

   public boolean typing() {
      return false;
   }

   /** Content keeps changing without input while this app is visible. */
   public boolean animates() {
      return true;
   }

   public boolean takesAudioFocus() { return false; }

   public boolean supportsTablet() {
      return false;
   }

   public boolean supportsLandscape() {
      return false;
   }

   public boolean wantsHeldKeys() {
      return false;
   }

   public void heldKey(int key) {
   }
}
