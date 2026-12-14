package dev.phonemod.phone.call;

import io.github.jaredmdobson.concentus.*;
import java.util.Set;
import java.util.Arrays;

public final class GroupAudioChecks {
   public static void main(String[] args) throws Exception { run(); }
   public static void run() throws Exception {
      var mix = new GroupAudioMixer(Set.of("alice", "bob"));
      var a = new OpusEncoder(48000,1,OpusApplication.OPUS_APPLICATION_VOIP);
      var b = new OpusEncoder(48000,1,OpusApplication.OPUS_APPLICATION_VOIP);
      long now = 1_000_000_000L;
      short[] frame = new short[960], out = new short[960]; byte[] buf = new byte[1275];
      for (int seq=0; seq<4; seq++) {
         for (int i=0; i<frame.length; i++) frame[i]=(short)(5000*Math.sin(i*.12));
         int n = a.encode(frame,0,960,buf,0,buf.length);
         assert mix.offer("alice",seq,Arrays.copyOf(buf,n),now);
         assert !mix.offer("alice",seq,Arrays.copyOf(buf,n),now);
         for (int i=0; i<frame.length; i++) frame[i]=(short)(5000*Math.sin(i*.21));
         n = b.encode(frame,0,960,buf,0,buf.length);
         assert mix.offer("bob",seq,Arrays.copyOf(buf,n),now);
         assert !mix.offer("stranger",seq,Arrays.copyOf(buf,n),now);
      }
      assert mix.mix(out,now);
      assert mix.mix(out,now+20_000_000L);
      long energy = 0; for (short s:out) energy += (long)s*s;
      assert energy > 0;
      assert !mix.offer("alice",0,new byte[]{1},now+20_000_000L);
      assert mix.mix(out,now+40_000_000L);
      System.out.println("PASS independent group Opus streams, simultaneous mix, duplicate/replay and unknown-sender rejection");
   }
}
