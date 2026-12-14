package dev.phonemod.phone.net;

import com.google.gson.JsonObject;
import dev.phonemod.phone.media.Images;
import dev.phonemod.phone.data.PhoneData;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import io.github.jaredmdobson.concentus.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class NetworkChecks {
   private static void invalid(int total, int length, byte[] input) throws IOException {
      ByteArrayOutputStream raw = new ByteArrayOutputStream();
      DataOutputStream out = new DataOutputStream(raw);
      out.writeInt(total);
      out.writeInt(length);
      out.write(input);
      try {
         Frames.read(new DataInputStream(new ByteArrayInputStream(raw.toByteArray())));
         throw new AssertionError("Accepted malformed frame");
      } catch (IOException expected) {
      }
   }

   private static void page(int first, int count, int... videos) {
      var j = RelayClient.msg("g_feed");
      j.addProperty("tab", "all");
      var posts = new com.google.gson.JsonArray();
      for (int i = first; i < first + count; i++) {
         var p = new com.google.gson.JsonObject();
         p.addProperty("id", "post" + i);
         p.addProperty("ts", 1000 - i);
         p.addProperty("story", false);
         p.addProperty("likes", 0);
         p.addProperty("liked", false);
         p.addProperty("comments", 0);
         for (int video : videos) if (video == i) p.addProperty("video", "video" + i);
         posts.add(p);
      }
      j.add("posts", posts);
      GramClient.handle(j, null, "g_feed");
   }

   private static void retryChecks() throws Exception {
      var folder = java.nio.file.Files.createTempDirectory("phone-retry");
      var m = new dev.phonemod.phone.data.PhoneData.Message();
      m.id = java.util.UUID.randomUUID().toString();
      m.image = m.id + ".jpg";
      var file = folder.resolve(m.image);
      try {
         assert Net.readRetry(folder, m) == null;
         java.nio.file.Files.write(file, new byte[]{42});
         assert Arrays.equals(Net.readRetry(folder, m), new byte[]{42});
         m.image = "../" + m.image;
         assert Net.readRetry(folder, m) == null;
         m.image = file.getFileName().toString();
         java.nio.file.Files.write(file, new byte[Frames.MAX_FRAME]);
         assert Net.readRetry(folder, m) == null;
      } finally {
         java.nio.file.Files.deleteIfExists(file);
         java.nio.file.Files.deleteIfExists(folder);
      }
      System.out.println("PASS bounded local attachment retry and missing-file rejection");
   }

   private static void uploadOrder() throws Exception {
      var online = new java.util.concurrent.atomic.AtomicBoolean(true);
      RelayClient client = new RelayClient(online::get);
      JsonObject joined = RelayClient.msg("joined");
      joined.addProperty("callId", "first");
      client.groupJoined(new Frames.Frame(joined, null));
      joined.addProperty("callId", "second");
      client.groupJoined(new Frames.Frame(joined, null));
      assert !client.mediaAllowed("first") && !client.mediaAllowed("second") && client.mediaAllowed("direct");
      for (String name : new String[]{"out", "state"}) {
         var field = RelayClient.class.getDeclaredField(name);
         field.setAccessible(true);
         field.set(client, name.equals("out") ? new DataOutputStream(OutputStream.nullOutputStream()) : RelayClient.State.CONNECTED);
      }
      for (int i = 0; i < 2; i++) {
         var packet = RelayClient.msg("up");
         packet.addProperty("idx", i);
         assert client.send(packet, new byte[i == 0 ? 32768 : 1]);
      }
      assert client.send(RelayClient.msg("call"), null);
      var urgent = RelayClient.class.getDeclaredField("urgent");
      urgent.setAccessible(true);
      var queue = (java.util.Queue<?>)urgent.get(client);
      assert queue.size() == 1 && ((RelayClient.Out)queue.remove()).json().get("t").getAsString().equals("call");
      var poll = RelayClient.class.getDeclaredMethod("pollBulk");
      poll.setAccessible(true);
      for (int i = 0; i < 2; i++)
         assert ((RelayClient.Out)poll.invoke(client)).json().get("idx").getAsInt() == i;
      online.set(false);
      assert !client.connected() && !client.send(RelayClient.msg("ping"), null);
   }

   private static void udpCall() throws Exception {
      InetAddress local = InetAddress.getLoopbackAddress();
      try (DatagramSocket relay = new DatagramSocket(0, local)) {
         relay.setSoTimeout(2000);
         var received = new java.util.concurrent.ArrayBlockingQueue<Frames.Frame>(4);
         CallUdp client = new CallUdp(local, relay.getLocalPort(), 123, received::offer);
         try {
            byte[] buf = new byte[1500];
            DatagramPacket packet = new DatagramPacket(buf, buf.length);
            relay.receive(packet);
            assert UdpWire.kind(buf, packet.getLength()) == UdpWire.HELLO;
            assert !client.ready();
            relay.send(packet);
            for (int i = 0; i < 200 && !client.ready(); i++) Thread.sleep(5);
            assert client.ready();
            var encoder = new OpusEncoder(48000, 1, OpusApplication.OPUS_APPLICATION_VOIP);
            short[] pcm = new short[960];
            for (int i = 0; i < pcm.length; i++) pcm[i] = (short)(6000 * Math.sin(i * 0.1));
            byte[] encoded = new byte[1275];
            int n = encoder.encode(pcm, 0, pcm.length, encoded, 0, encoded.length);
            JsonObject audio = RelayClient.msg("a");
            audio.addProperty("c", "o");
            audio.addProperty("s", 0);
            assert client.send(audio, Arrays.copyOf(encoded, n));
            packet.setLength(buf.length);
            relay.receive(packet);
            assert UdpWire.kind(buf, packet.getLength()) == UdpWire.CHUNK && UdpWire.token(buf) == 123;
            var wire = UdpWire.decode(new UdpWire.Assembler().add(relay, buf, packet.getLength()));
            assert Arrays.equals(wire.data(), Arrays.copyOf(encoded, n));
            var peer = packet.getSocketAddress();
            for (byte[] part : UdpWire.chunks(999, 2, UdpWire.encode(audio, new byte[]{1})))
               relay.send(new DatagramPacket(part, part.length, peer));
            relay.send(packet);
            var frame = received.poll(2, java.util.concurrent.TimeUnit.SECONDS);
            assert frame != null && Arrays.equals(frame.data(), wire.data());
            assert new OpusDecoder(48000, 1).decode(frame.data(), 0, n, pcm, 0, pcm.length, false) == pcm.length;
            byte[] video = new byte[3000];
            video[2999] = 42;
            var parts = UdpWire.chunks(123, 3, UdpWire.encode(RelayClient.msg("v"), video));
            for (int i : new int[]{2, 1, 1, 0}) {
               byte[] part = parts.get(i);
               relay.send(new DatagramPacket(part, part.length, peer));
            }
            frame = received.poll(2, java.util.concurrent.TimeUnit.SECONDS);
            assert frame != null && Arrays.equals(frame.data(), video);
         } finally {
            client.close();
         }
         assert !client.ready();
         System.out.println("PASS UDP loopback, Opus round trip, wrong token, reordered video fragments and shutdown");
      }
   }

   public static void run() throws Exception {
      udpCall();
      String sender = "11111111-1111-1111-1111-111111111111";
      String self = "22222222-2222-2222-2222-222222222222";
      var roster = new com.google.gson.JsonArray();
      roster.add(sender);
      roster.add(sender);
      roster.add(self);
      var group = new JsonObject();
      group.add("members", roster);
      assert Net.groupMembers(group, sender, self).equals(java.util.List.of(sender));
      roster.add("invalid");
      assert Net.groupMembers(group, sender, self) == null;
      roster.remove(3);
      while (roster.size() < 33) roster.add(sender);
      assert Net.groupMembers(group, sender, self) == null;
      String roleId = "00000000-0000-0000-0000-000000000123";
      JsonObject roles = new JsonObject();
      JsonObject tags = new JsonObject();
      roles.add("roles", tags);
      roles.addProperty("discord", "abc");
      tags.add(roleId, com.google.gson.JsonParser.parseString("[null,{\"n\":\"Creator\",\"c\":123}]"));
      Roles.handle(new Frames.Frame(roles, null));
      assert Roles.of(roleId).size() == 1 && Roles.of(roleId).getFirst().color() == 0xff00007b;
      roles.addProperty("one", true);
      tags.add(roleId, new com.google.gson.JsonArray());
      Roles.handle(new Frames.Frame(roles, null));
      assert Roles.of(roleId).isEmpty();
      Roles.clear();
      assert Roles.discord.isEmpty();
      uploadOrder();
      retryChecks();
      var malformedPresence = RelayClient.msg("pscreen");
      malformedPresence.addProperty("uuid", "not-a-uuid");
      Nearby.handle(new Frames.Frame(malformedPresence, new byte[0]));
      var thread = new PhoneData.Thread();
      var existing = new PhoneData.Message();
      existing.id = "duplicate-message-id";
      thread.messages.add(existing);
      assert Net.duplicate(thread, "duplicate-message-id");
      assert !Net.duplicate(thread, "new-message-id");
      assert !Net.duplicate(thread, null);
      existing.ts = 30;
      assert !Net.acknowledge(thread, existing.id, true, null);
      var mine = new PhoneData.Message();
      mine.id = "outbound";
      mine.mine = true;
      mine.state = 0;
      mine.ts = 40;
      thread.messages.add(mine);
      assert Net.acknowledge(thread, mine.id, true, null);
      assert !Net.acknowledge(thread, mine.id, false, "late") && mine.state == 1;
      var earlier = new PhoneData.Message();
      earlier.ts = 30;
      Net.insertReceived(thread, earlier);
      assert thread.messages.equals(java.util.List.of(existing, earlier, mine));
      var history = new PhoneData.Thread();
      int[] reads = {0};
      history.messages = new java.util.ArrayList<>() {
         @Override public PhoneData.Message get(int index) {
            reads[0]++;
            return super.get(index);
         }
      };
      for (int i = 0; i < 9999; i++) history.messages.add(existing);
      mine.state = 0;
      history.messages.add(mine);
      assert Net.acknowledge(history, mine.id, true, null);
      assert reads[0] == 1;
      System.out.println("PASS newest outbound ACK in 10000 rows, inspected " + reads[0]);
      System.out.println("PASS stable late arrival, outbound ACK scope and late rejection");
      assert !GramClient.feedRequest(false).has("before");
      page(0, 20, 2, 19);
      assert GramClient.reels().size() == 2;
      assert GramClient.feedRequest(true).get("before").getAsLong() == 981;
      assert GramClient.feedRequest(true) == null;
      page(19, 20, 19);
      assert GramClient.reels().size() == 2 && GramClient.everyone.size() == 39;
      assert GramClient.feedRequest(true).get("before").getAsLong() == 962;
      page(39, 3, 40, 41);
      assert GramClient.reels().size() == 4 && GramClient.reels().get(3).video.equals("video41");
      assert GramClient.feedRequest(true) != null;
      page(39, 3, 40, 41);
      assert GramClient.feedRequest(true) == null && GramClient.reels().size() == 4;
      assert GramClient.feedRequest(false) != null;
      GramClient.disconnect();
      page(0, 0);
      assert GramClient.reels().size() == 4;
      System.out.println("PASS mixed feed, overlap, older reels, repeated cursor and disconnect");
      var msg = RelayClient.msg("a");
      msg.addProperty("s", 42);
      msg.addProperty("callId", "fixture");
      byte[] data = {1, 2, 3};
      ByteArrayOutputStream raw = new ByteArrayOutputStream();
      Frames.write(new DataOutputStream(raw), msg, data);
      var packet = Frames.read(new DataInputStream(new ByteArrayInputStream(raw.toByteArray())));
      assert packet.type().equals("a") && packet.str("callId").equals("fixture") && Arrays.equals(packet.data(), data);
      invalid(-1, 1, data);
      invalid(Frames.MAX_FRAME + 1, 2, data);
      invalid(16, 13, data);
      invalid(16, -1, data);
      invalid(20, 16, data);
      invalid(5, 1, new byte[]{(byte)255});
      for (String bad : new String[]{"", "[]", "null", "{", "{}", "{t:'x'}", "{\"t\":[]}", "{\"t\":false}"}) {
         byte[] b = bad.getBytes(StandardCharsets.UTF_8);
         invalid(b.length + 4, b.length, b);
      }
      try {
         Frames.write(new DataOutputStream(raw), msg, new byte[Frames.MAX_FRAME]);
         throw new AssertionError("Oversized write");
      } catch (IOException expected) {
      }
      assert !new RelayClient.Out(msg, data, () -> false).valid();
      assert !new RelayClient.Out(msg, data, () -> true, System.nanoTime() - 300_000_000L).valid();
      assert new RelayClient.Out(msg, data, () -> true).valid();
      for (int chunk : new int[]{32768, 512 * 1024}) {
         byte[] payload = new byte[chunk];
         payload[0] = 42;
         raw.reset();
         Frames.write(new DataOutputStream(raw), RelayClient.msg("media"), payload);
         byte[] received = Frames.read(new DataInputStream(new ByteArrayInputStream(raw.toByteArray()))).data();
         var buf = new MediaClient.Download();
         assert !buf.append(1, 2, data);
         assert !buf.append(0, 999999, received);
         assert !buf.append(0, 2, data);
         assert buf.append(0, 2, received);
         assert !buf.append(0, 2, received) && !buf.append(1, 3, received);
         assert buf.append(1, 2, data) && buf.complete() && buf.size() == chunk + data.length;
         var file = java.nio.file.Files.createTempFile("phone-cache-", ".pvid");
         try {
            MediaClient.writeCache(file, buf);
            try {
               MediaClient.writeCache(file, new MediaClient.Download());
               throw new AssertionError("Incomplete download replaced cache");
            } catch (IOException expected) {
            }
            assert Arrays.equals(java.nio.file.Files.readAllBytes(file), buf.toByteArray());
         } finally {
            java.nio.file.Files.deleteIfExists(file);
         }
         assert new MediaClient.Download().append(0, 1, received);
      }
      raw.reset();
      Frames.write(new DataOutputStream(raw), RelayClient.msg("media"), new byte[524289]);
      try {
         Frames.read(new DataInputStream(new ByteArrayInputStream(raw.toByteArray())));
         throw new AssertionError("Oversized media");
      } catch (IOException expected) {
      }
      assert !new MediaClient.Download().append(0, 1, new byte[524289]);
      assert !new MediaClient.Download().append(0, 2, new byte[8192]);
      ReelTransferChecks.run();
      System.out.println("PASS 32 and 512 KiB media frames, ordered assembly, duplicate and size rejection");
      MediaClient.select("one");
      var loading = MediaClient.begin("one", true);
      var ahead = MediaClient.begin("two", true);
      var message = MediaClient.begin("message", false);
      assert MediaClient.get("two") == null;
      // Return to the same reel after an in-app tab switch: don't cancel its transfer or next prefetch.
      assert loading.receive(0, 2, new byte[32 * 1024]) == MediaDownloadBuffer.Result.ACCEPT;
      MediaClient.resumeReel("one");
      assert !loading.cancelled && !ahead.cancelled && loading.next == 1;
      assert loading.receive(1, 2, new byte[]{1}) == MediaDownloadBuffer.Result.ACCEPT;
      assert loading.complete();
      // A complete transfer is kept until its cache write finishes; a different active reel is cancelled.
      MediaClient.disconnect();
      assert loading.cancelled && ahead.cancelled && message.cancelled;
      MediaClient.select("one");
      loading = MediaClient.begin("one", true);
      ahead = MediaClient.begin("two", true);
      message = MediaClient.begin("message", false);
      MediaClient.select("two");
      assert loading.cancelled && !ahead.cancelled && !message.cancelled;
      assert !ahead.expired(System.nanoTime()) && ahead.expired(System.nanoTime() + MediaClient.TIMEOUT);
      MediaClient.select(null);
      assert ahead.cancelled && !message.cancelled;
      MediaClient.disconnect();
      var dir = java.nio.file.Files.createTempDirectory("reel-cache");
      for (int i = 0; i < 15; i++) java.nio.file.Files.createFile(dir.resolve("media_" + i + ".pvid"));
      java.nio.file.Files.createFile(dir.resolve("private.pvid"));
      MediaClient.trim(dir, "0");
      assert java.nio.file.Files.exists(dir.resolve("media_0.pvid")) && java.nio.file.Files.exists(dir.resolve("private.pvid"));
      try (var stream = java.nio.file.Files.list(dir)) {
         var files = stream.toList();
         assert files.size() == 13;
         for (var file : files) java.nio.file.Files.delete(file);
      }
      java.nio.file.Files.delete(dir);
      System.out.println("PASS reel cancellation, promotion, timeout and bounded cache");
      var jpg = Images.jpeg(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), 0.8F);
      assert Images.decode(jpg).getWidth() == 8;
      byte[] large = Images.jpeg(new BufferedImage(2048, 1024, BufferedImage.TYPE_INT_RGB), 0.85F);
      var sampled = Images.decode(large, 256);
      assert sampled.getWidth() == 512 && sampled.getHeight() == 256;
      var preview = Images.fit(sampled, 256);
      assert preview.getWidth() == 256 && preview.getHeight() == 128;
      assert Images.decode(large).getWidth() == 2048;
      System.out.println("PASS thumbnail decode 2048x1024 -> 512x256 -> 256x128 and full-size original");
      try {
         Images.decode(Images.jpeg(new BufferedImage(8193, 1, BufferedImage.TYPE_INT_RGB), 0.8F));
         throw new AssertionError("Image width");
      } catch (IOException expected) {
      }
      System.out.println("PASS framing, malformed packets, queue expiry, chunk bounds and image dimensions");
   }
}
