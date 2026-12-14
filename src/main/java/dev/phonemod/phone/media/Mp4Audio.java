package dev.phonemod.phone.media;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public record Mp4Audio(byte[] config, long[] offsets, int[] sizes) {
   public static Mp4Audio read(Path file) throws IOException {
      Mp4Audio var9;
      try (RandomAccessFile f = new RandomAccessFile(file.toFile(), "r")) {
         Mp4Audio.Track best = null;
         long[] moov = find(f, 0L, f.length(), "moov");
         if (moov == null) {
            throw new IOException("no movie box (is this an MP4?)");
         }

         for (long[] trak : all(f, moov[0], moov[1], "trak")) {
            Mp4Audio.Track t = track(f, trak);
            if (t != null && best == null) {
               best = t;
            }
         }

         if (best == null) {
            throw new IOException("no AAC sound track");
         }

         var9 = best.layout();
      }

      return var9;
   }

   private static Mp4Audio.Track track(RandomAccessFile f, long[] trak) throws IOException {
      long[] mdia = find(f, trak[0], trak[1], "mdia");
      if (mdia == null) {
         return null;
      } else {
         long[] hdlr = find(f, mdia[0], mdia[1], "hdlr");
         if (hdlr == null) {
            return null;
         } else {
            f.seek(hdlr[0] + 8L);
            byte[] type = new byte[4];
            f.readFully(type);
            if (!new String(type, StandardCharsets.ISO_8859_1).equals("soun")) {
               return null;
            } else {
               long[] minf = find(f, mdia[0], mdia[1], "minf");
               long[] stbl = minf == null ? null : find(f, minf[0], minf[1], "stbl");
               if (stbl == null) {
                  return null;
               } else {
                  Mp4Audio.Track t = new Mp4Audio.Track();
                  long[] stsd = find(f, stbl[0], stbl[1], "stsd");
                  if (stsd == null) {
                     return null;
                  } else {
                     long[] mp4a = find(f, stsd[0] + 8L, stsd[1], "mp4a");
                     if (mp4a == null) {
                        return null;
                     } else {
                        f.seek(mp4a[0] + 8L);
                        int version = f.readUnsignedShort();
                        long entries = mp4a[0] + 28L + (version == 1 ? 16 : (version == 2 ? 36 : 0));
                        long[] esds = find(f, entries, mp4a[1], "esds");
                        if (esds == null) {
                           esds = deepFind(f, mp4a[0] + 28L, mp4a[1], "esds");
                        }

                        if (esds == null) {
                           return null;
                        } else {
                           t.config = decoderConfig(f, esds);
                           if (t.config == null) {
                              return null;
                           } else {
                              long[] stsz = find(f, stbl[0], stbl[1], "stsz");
                              if (stsz == null) {
                                 return null;
                              } else {
                                 f.seek(stsz[0] + 4L);
                                 int fixed = f.readInt();
                                 int count = f.readInt();
                                 t.sampleCount = count;
                                 if (fixed == 0) {
                                    t.sizes = new int[count];

                                    for (int i = 0; i < count; i++) {
                                       t.sizes[i] = f.readInt();
                                    }
                                 } else {
                                    t.fixedSize = fixed;
                                 }

                                 long[] stco = find(f, stbl[0], stbl[1], "stco");
                                 boolean big = false;
                                 if (stco == null) {
                                    stco = find(f, stbl[0], stbl[1], "co64");
                                    big = true;
                                 }

                                 if (stco == null) {
                                    return null;
                                 } else {
                                    f.seek(stco[0] + 4L);
                                    int nc = f.readInt();
                                    t.chunkOffsets = new long[nc];

                                    for (int i = 0; i < nc; i++) {
                                       t.chunkOffsets[i] = big ? f.readLong() : f.readInt() & 4294967295L;
                                    }

                                    long[] stsc = find(f, stbl[0], stbl[1], "stsc");
                                    if (stsc == null) {
                                       return null;
                                    } else {
                                       f.seek(stsc[0] + 4L);
                                       int ne = f.readInt();
                                       t.stsc = new long[ne][];

                                       for (int i = 0; i < ne; i++) {
                                          long first = f.readInt() & 4294967295L;
                                          long per = f.readInt() & 4294967295L;
                                          f.readInt();
                                          t.stsc[i] = new long[]{first, per};
                                       }

                                       return t;
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static byte[] decoderConfig(RandomAccessFile f, long[] esds) throws IOException {
      f.seek(esds[0] + 4L);
      long end = esds[1];

      while (f.getFilePointer() < end) {
         int tag = f.readUnsignedByte();
         int len = 0;

         for (int i = 0; i < 4; i++) {
            int b = f.readUnsignedByte();
            len = len << 7 | b & 127;
            if ((b & 128) == 0) {
               break;
            }
         }

         switch (tag) {
            case 3:
               f.readUnsignedShort();
               int flags = f.readUnsignedByte();
               if ((flags & 128) != 0) {
                  f.readUnsignedShort();
               }

               if ((flags & 64) != 0) {
                  f.skipBytes(f.readUnsignedByte());
               }

               if ((flags & 32) != 0) {
                  f.readUnsignedShort();
               }
               break;
            case 4:
               f.skipBytes(13);
               break;
            case 5:
               byte[] b = new byte[len];
               f.readFully(b);
               return b;
            default:
               f.skipBytes(len);
         }
      }

      return null;
   }

   private static long[] find(RandomAccessFile f, long from, long to, String type) throws IOException {
      List<long[]> l = boxes(f, from, to, type, true);
      return l.isEmpty() ? null : l.get(0);
   }

   private static List<long[]> all(RandomAccessFile f, long from, long to, String type) throws IOException {
      return boxes(f, from, to, type, false);
   }

   private static List<long[]> boxes(RandomAccessFile f, long from, long to, String type, boolean first) throws IOException {
      List<long[]> out = new ArrayList<>();
      long p = from;
      byte[] t = new byte[4];

      while (p + 8L <= to) {
         f.seek(p);
         long size = f.readInt() & 4294967295L;
         f.readFully(t);
         int head = 8;
         if (size == 1L) {
            size = f.readLong();
            head = 16;
         } else if (size == 0L) {
            size = to - p;
         }

         if (size < head || p + size > to + 8L) {
            break;
         }

         if (new String(t, StandardCharsets.ISO_8859_1).equals(type)) {
            out.add(new long[]{p + head, Math.min(to, p + size)});
            if (first) {
               break;
            }
         }

         p += size;
      }

      return out;
   }

   private static long[] deepFind(RandomAccessFile f, long from, long to, String type) throws IOException {
      byte[] want = type.getBytes(StandardCharsets.ISO_8859_1);

      for (long p = from; p + 8L <= to; p++) {
         f.seek(p + 4L);
         byte[] t = new byte[4];
         f.readFully(t);
         if (Arrays.equals(t, want)) {
            f.seek(p);
            long size = f.readInt() & 4294967295L;
            if (size >= 8L && p + size <= to) {
               return new long[]{p + 8L, p + size};
            }
         }
      }

      return null;
   }

   private static final class Track {
      byte[] config;
      int[] sizes;
      int fixedSize;
      long sampleCount;
      long[] chunkOffsets;
      long[][] stsc;

      Mp4Audio layout() throws IOException {
         int n = (int)(this.sizes != null ? this.sizes.length : this.sampleCount);
         long[] off = new long[n];
         int[] sz = new int[n];
         int s = 0;

         for (int c = 0; c < this.chunkOffsets.length && s < n; c++) {
            int per = 0;

            for (long[] e : this.stsc) {
               if (e[0] <= c + 1) {
                  per = (int)e[1];
               }
            }

            long o = this.chunkOffsets[c];

            for (int k = 0; k < per && s < n; s++) {
               int size = this.sizes != null ? this.sizes[s] : this.fixedSize;
               off[s] = o;
               sz[s] = size;
               o += size;
               k++;
            }
         }

         if (s < n) {
            off = Arrays.copyOf(off, s);
            sz = Arrays.copyOf(sz, s);
         }

         return new Mp4Audio(this.config, off, sz);
      }
   }
}
