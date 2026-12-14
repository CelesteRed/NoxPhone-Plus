package dev.phonemod.lab;

import com.google.gson.JsonObject;
import dev.phonemod.lab.LoopbackRelay.Link;
import dev.phonemod.phone.net.Frames;
import io.github.jaredmdobson.concentus.*;
import java.util.Arrays;
import java.util.UUID;
import static dev.phonemod.lab.LoopbackRelay.packet;

public final class LoopbackChecks {
   private static JsonObject signal(String type, String id) {
      JsonObject o = packet(type);
      o.addProperty("callId", id);
      return o;
   }

   private static String dial(Link from, Link to, String peer) throws Exception {
      String id = UUID.randomUUID().toString();
      JsonObject call = signal("call", id);
      call.addProperty("to", peer);
      from.send(call, null);
      assert id.equals(from.expect("ringing").str("callId"));
      assert id.equals(to.expect("ring").str("callId"));
      return id;
   }

   private static void audio(Link from, Link to, String id, int frequency) throws Exception {
      OpusEncoder enc = new OpusEncoder(48000, 1, OpusApplication.OPUS_APPLICATION_VOIP);
      OpusDecoder dec = new OpusDecoder(48000, 1);
      short[] samples = new short[960];
      byte[] out = new byte[1275];
      JsonObject a = signal("a", id);
      a.addProperty("c", "o");
      long energy = 0;
      for (int seq = 0; seq < 50; seq++) {
         for (int i = 0; i < samples.length; i++) samples[i] = (short)(6000 * Math.sin(2 * Math.PI * i * frequency / 48000));
         int n = enc.encode(samples, 0, 960, out, 0, out.length);
         a.addProperty("s", seq);
         from.send(a, Arrays.copyOf(out, n));
         Frames.Frame received = to.expect("a");
         assert id.equals(received.str("callId")) && received.json().get("s").getAsInt() == seq;
         assert dec.decode(received.data(), 0, n, samples, 0, 960, false) == 960;
         for (short sample : samples) energy += Math.abs(sample);
      }
      assert energy > 1_000_000;
      from.send(a, new byte[]{1});
      from.expect("error");
   }

   private static void checklist(LoopbackRelay relay, Link a, Link b) throws Exception {
      JsonObject invite = packet("list_invite");
      invite.addProperty("to", relay.id(1));
      a.send(invite, null);
      String id = a.expect("list_invite").str("list");
      Frames.Frame invitation = b.expect("list_invite");
      assert id.equals(invitation.str("list")) && relay.id(0).equals(invitation.str("from"));
      JsonObject add = packet("list_add");
      add.addProperty("list", id);
      add.addProperty("title", "Build a bridge");
      add.addProperty("rev", 0);
      a.send(add, null);
      a.expect("error");
      JsonObject accept = packet("list_accept");
      accept.addProperty("list", id);
      a.send(accept, null);
      a.expect("error");
      b.send(accept, null);
      assert "0".equals(b.expect("list_state").str("rev"));
      a.expect("list_state");
      a.send(add, null);
      assert "1".equals(a.expect("list_state").str("rev"));
      assert "Build a bridge".equals(b.expect("list_state").json().getAsJsonArray("items")
         .get(0).getAsJsonObject().get("title").getAsString());
      b.send(add, null);
      b.expect("error");
      JsonObject mark = packet("list_mark");
      mark.addProperty("list", id);
      mark.addProperty("rev", 1);
      mark.addProperty("index", 0);
      mark.addProperty("done", true);
      b.send(mark, null);
      assert "2".equals(b.expect("list_state").str("rev"));
      assert a.expect("list_state").json().getAsJsonArray("items").get(0).getAsJsonObject().get("done").getAsBoolean();
      JsonObject close = packet("list_close");
      close.addProperty("list", id);
      b.send(close, null);
      a.expect("list_closed");
      b.expect("list_closed");
      add.addProperty("rev", 2);
      a.send(add, null);
      a.expect("error");
   }

   public static void main(String[] args) throws Exception {
      if (!LoopbackChecks.class.desiredAssertionStatus()) throw new AssertionError("Enable assertions");
      try (LoopbackRelay relay = new LoopbackRelay(); Link a = relay.connect(0, true); Link legacy = relay.connect(1, false)) {
         JsonObject invite = packet("list_invite");
         invite.addProperty("to", relay.id(1));
         a.send(invite, null);
         a.expect("error");
         legacy.send(packet("ping"), null);
         legacy.expect("pong");
      }
      try (LoopbackRelay relay = new LoopbackRelay(); Link a = relay.connect(0, true); Link b = relay.connect(1, true)) {
         checklist(relay, a, b);
         System.out.println("PASS loopback checklist, legacy isolation, invitation, consent, edits, stale revision and closure");
         a.send(packet("ping"), null);
         a.expect("pong");
         JsonObject msg = packet("msg");
         msg.addProperty("to", relay.id(1));
         msg.addProperty("from", "invalid");
         msg.addProperty("id", "test");
         msg.addProperty("text", "synthetic");
         a.send(msg, null);
         Frames.Frame delivered = b.expect("msg");
         assert relay.id(0).equals(delivered.str("from")) && "synthetic".equals(delivered.str("text"));
         assert a.expect("sent").bool("ok");

         String id = dial(a, b, relay.id(1));
         b.send(signal("decline_call", id), null);
         assert "declined".equals(a.expect("hangup").str("reason"));
         id = dial(a, b, relay.id(1));
         JsonObject voice = signal("a", id);
         voice.addProperty("c", "o");
         voice.addProperty("s", 50);
         a.send(voice, new byte[]{1});
         a.expect("error");
         a.send(signal("answer", id), null);
         a.expect("error");
         b.send(signal("answer", id), null);
         assert id.equals(a.expect("answered").str("callId"));
         b.expect("answered");
         b.send(signal("answer", id), null);
         b.expect("error");
         audio(a, b, id, 450);
         audio(b, a, id, 650);
         JsonObject mute = signal("cstate", id);
         mute.addProperty("mute", true);
         a.send(mute, null);
         assert b.expect("cstate").bool("mute");
         a.send(voice, new byte[]{1});
         a.expect("error");
         a.send(signal("hangup", id), null);
         b.expect("hangup");
         a.send(voice, new byte[]{1});
         a.expect("error");

         String fresh = dial(b, a, relay.id(0));
         a.send(signal("answer", fresh), null);
         a.expect("answered");
         b.expect("answered");
         a.send(voice, new byte[]{1});
         a.expect("error");
         b.close();
         assert "disconnected".equals(a.expect("hangup").str("reason"));
      }
      System.out.println("PASS loopback TCP, two simulated clients, message receipt, calls, 100 Opus packets, mute, replay, hangup and peer exit");
   }
}
