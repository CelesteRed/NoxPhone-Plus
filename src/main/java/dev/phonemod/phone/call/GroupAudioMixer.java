package dev.phonemod.phone.call;

import io.github.jaredmdobson.concentus.OpusDecoder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** A fixed group has one receive decoder and bounded jitter buffer per consenting peer. */
final class GroupAudioMixer {
   private final Map<String, Stream> streams;
   private final int[] mix = new int[960];
   GroupAudioMixer(Set<String> peers) {
      if (peers.isEmpty() || peers.size() > 7) throw new IllegalArgumentException("Group size");
      Map<String, Stream> map = new HashMap<>();
      for (String p:peers) map.put(p,new Stream());
      streams=Map.copyOf(map);
   }
   boolean offer(String from, int seq, byte[] data, long now) {
      Stream s = streams.get(from);
      return s != null && s.jitter.offer(seq,data,now);
   }
   int buffered() { return streams.values().stream().mapToInt(s->s.jitter.size()).max().orElse(0); }
   // Only the single speaker thread invokes mix; the network thread only offers packets.
   boolean mix(short[] out, long now) {
      Arrays.fill(mix,0);
      int active=0;
      for (Stream s:streams.values()) {
         int n=s.decode(now);
         if (n==0) continue;
         active++;
         for(int i=0;i<n;i++) mix[i]+=s.pcm[i];
      }
      if(active==0) return false;
      double gain=1.0/Math.sqrt(active);
      for(int i=0;i<960;i++) out[i]=(short)Math.clamp(Math.round(mix[i]*gain),Short.MIN_VALUE,Short.MAX_VALUE);
      return true;
   }
   private static final class Stream {
      final OpusPacketBuffer jitter = new OpusPacketBuffer();
      final short[] pcm = new short[5760];
      OpusDecoder decoder;
      Long next;
      int concealed;
      int decode(long now) {
         try {
            if(next==null) {
               Integer first=jitter.first();
               if(first==null || jitter.size()<3 && now-jitter.lastArrival()<60_000_000L) return 0;
               next=first.longValue(); concealed=0;
               if(decoder==null) decoder=new OpusDecoder(48000,1); else decoder.resetState();
            }
            Integer first=jitter.first();
            if(first!=null && ((long)first-next>8 || jitter.size()>8)) {
               while(jitter.size()>3) jitter.dropOldest();
               first=jitter.first(); if(first==null) return 0;
               next=first.longValue(); decoder.resetState(); concealed=0;
            }
            if(jitter.size()==0 && concealed>=3 && now-jitter.lastArrival()>120_000_000L) { next=null; return 0; }
            byte[] pkt=jitter.consume(next++);
            int n;
            if(pkt!=null) { n=decoder.decode(pkt,0,pkt.length,pcm,0,5760,false); concealed=0; }
            else {
               byte[] after=jitter.peek(next);
               n=decoder.decode(after,0,after==null?0:after.length,pcm,0,960,after!=null); concealed++;
            }
            n=Math.clamp(n,0,960);
            if(concealed>0) for(int i=0;i<n;i++) pcm[i]=(short)(pcm[i]*Math.max(0f,1f-.25f*concealed));
            return n;
         } catch(Exception invalid) { next=null; decoder=null; return 0; }
      }
   }
}
