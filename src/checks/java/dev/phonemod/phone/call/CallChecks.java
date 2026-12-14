package dev.phonemod.phone.call;

import static dev.phonemod.phone.call.CallManager.State.*;
import io.github.jaredmdobson.concentus.*;

public class CallChecks {
   public static void run() throws Exception {
      var members = com.google.gson.JsonParser.parseString("[{\"uuid\":\"peer\"}]").getAsJsonArray();
      assert CallManager.directMembers(members, "peer");
      assert !CallManager.directMembers(members, "other");
      members.add(members.get(0));
      assert !CallManager.directMembers(members, "peer");
      assert !CallManager.allowVideo(true, true, false);
      assert !CallManager.allowVideo(true, false, true);
      assert !CallManager.allowVideo(false, true, true);
      assert CallManager.allowVideo(true, true, true);
      assert CallManager.allowVideo(false, false, false);
      assert AudioIO.startupWait(0, 3, 0) == 100_000_000L;
      assert AudioIO.startupWait(1, 3, 20_000_000L) == 40_000_000L;
      assert AudioIO.startupWait(1, 3, 60_000_000L) == 0;
      assert AudioIO.startupWait(3, 3, 0) == 0;
      System.out.println("PASS speaker idle, short burst deadline and full jitter target");
      for (CallManager.State state : CallManager.State.values()) {
         assert !CallManager.mayStart(state, true, "id", "wrong");
         assert CallManager.mayStart(state, false, "id", "id") == (state == OUTGOING);
         assert CallManager.mayStart(state, true, "id", "id") == (state == INCOMING || state == OUTGOING);
      }
      OpusEncoder enc = new OpusEncoder(48000, 1, OpusApplication.OPUS_APPLICATION_VOIP);
      OpusDecoder dec = new OpusDecoder(48000, 1);
      short[] pcm = new short[960];
      for (int i = 0; i < pcm.length; i++) pcm[i] = (short)(8000 * Math.sin(i * 0.1));
      byte[] data = new byte[1275];
      int n = enc.encode(pcm, 0, pcm.length, data, 0, data.length);
      assert n > 0 && dec.decode(data, 0, n, pcm, 0, pcm.length, false) == 960;
      enc.setBitrate(40000);
      enc.setSignalType(OpusSignal.OPUS_SIGNAL_VOICE);
      enc.setComplexity(5);
      enc.setUseInbandFEC(true);
      enc.setPacketLossPercent(8);
      short[] output = new short[960];
      long bytes = 0;
      long start = System.nanoTime();
      for (int i = 0; i < 1500; i++) {
         if (i == 750) {
            enc.resetState();
            dec.resetState();
         }
         int size = enc.encode(pcm, 0, 960, data, 0, data.length);
         assert size > 0 && size <= 1275;
         bytes += size;
         boolean lost = i % 50 == 49;
         int samples = dec.decode(lost ? null : data, 0, lost ? 0 : size, output, 0, 960, false);
         assert samples == 960;
      }
      long elapsed = (System.nanoTime() - start) / 1_000_000;
      System.out.println("PASS call authorization and 48 kHz mono Opus round trip");
      System.out.println("Synthetic codec only, 1500 frames, 30 concealed losses, one reset, "
         + bytes + " payload bytes in " + elapsed + " ms wall time");
   }
}
