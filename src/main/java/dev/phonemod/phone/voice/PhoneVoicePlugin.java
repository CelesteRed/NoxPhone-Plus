package dev.phonemod.phone.voice;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientVoicechatInitializationEvent;
import de.maxhenkel.voicechat.api.events.MicrophoneMuteEvent;
import de.maxhenkel.voicechat.api.events.VoicechatDisableEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;

public final class PhoneVoicePlugin implements VoicechatPlugin {
   @Override
   public String getPluginId() {
      return "phone";
   }

   @Override
   public void registerEvents(EventRegistration registration) {
      registration.registerEvent(ClientVoicechatInitializationEvent.class, e -> {
         VoiceBridge.mute(e.getVoicechat().isMuted());
         VoiceBridge.disable(e.getVoicechat().isDisabled());
      });
      registration.registerEvent(MicrophoneMuteEvent.class, e -> VoiceBridge.mute(e.isDisabled()));
      registration.registerEvent(VoicechatDisableEvent.class, e -> VoiceBridge.disable(e.isDisabled()));
      registration.registerEvent(ClientSoundEvent.class, e -> {
         if (!e.isCancelled() && !e.getVoicechat().isMuted() && !e.getVoicechat().isDisabled()) {
            VoiceBridge.micAudio(e.getRawAudio());
         }
      });
   }
}
