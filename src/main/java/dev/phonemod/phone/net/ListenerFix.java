package dev.phonemod.phone.net;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.function.Consumer;

public final class ListenerFix {
   private static Field listenerField;

   private ListenerFix() {
   }

   public static void set(RelayClient var0, Consumer<Frames.Frame> var1) {
      try {
         Field var2 = listenerField();
         Consumer var3 = (Consumer)var2.get(var0);
         if (var1 == null || isHook(var1) || var3 == null || !isHook(var3)) {
            var2.set(var0, var1);
            return;
         }

         Object var4 = var3;

         for (int var5 = 0; var5 < 64; var5++) {
            Field var6 = nextField(var4.getClass());
            Object var7 = var6.get(var4);
            if (var7 == var1) {
               return;
            }

            if (var7 == null || !isHook(var7)) {
               var6.set(var4, var1);
               return;
            }

            var4 = var7;
         }

         var2.set(var0, var1);
      } catch (Throwable var9) {
         try {
            listenerField().set(var0, var1);
         } catch (Throwable var8) {
         }
      }
   }

   private static Field listenerField() throws NoSuchFieldException {
      Field var0 = listenerField;
      if (var0 == null) {
         var0 = RelayClient.class.getDeclaredField("listener");
         var0.setAccessible(true);
         listenerField = var0;
      }

      return var0;
   }

   private static boolean isHook(Object var0) {
      return nextField(var0.getClass()) != null;
   }

   private static Field nextField(Class<?> var0) {
      if (!var0.isSynthetic() && !var0.isHidden()) {
         for (Field var4 : var0.getDeclaredFields()) {
            if (!Modifier.isStatic(var4.getModifiers()) && Consumer.class.isAssignableFrom(var4.getType())) {
               try {
                  var4.setAccessible(true);
                  return var4;
               } catch (Throwable var6) {
                  return null;
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }
}
