package dev.phonemod.phone.apps;

import dev.phonemod.phone.data.Json;
import dev.phonemod.phone.map.TerrainMap;
import java.util.ArrayList;

public final class WaypointsChecks {
   public static void run() {
      assert WaypointsApp.waypointName("  Base  ", 1).equals("Base");
      assert WaypointsApp.waypointName("", 3).equals("Waypoint 3");
      int[] calls = {0};
      var map = new TerrainMap((world, x, z) -> {
         calls[0]++;
         return (x * 31) ^ z;
      });
      map.center(-10.25, -2.75);
      for (int i = 0; i < 24; i++) map.tick(null);
      assert calls[0] == 192 * 192;
      assert map.colorAt(-11, -3) == ((-11 * 31) ^ -3);
      assert map.colorAt(-200, 0) == TerrainMap.UNKNOWN;
      map.tick(null);
      assert calls[0] == 192 * 192;
      map.center(-21, 14);
      map.tick(null);
      assert map.colorAt(-11, -3) == ((-11 * 31) ^ -3);
      map.center(24, -12);
      map.tick(null);
      assert map.colorAt(-11, -3) == ((-11 * 31) ^ -3);
      map.zoom(10, 24, 0);
      assert map.scale == 8 && map.x == 29;
      map.zoom(-10, 0, 0);
      assert map.scale == 0.25F;
      map.zoom(1, 0, 0);
      assert map.scale == 0.5F;
      map.close();
      try {
         var dir = java.nio.file.Files.createTempDirectory("tiles");
         int[] pixels = new int[192 * 192];
         java.util.Arrays.fill(pixels, TerrainMap.UNKNOWN);
         pixels[0] = 0xff011223;
         pixels[pixels.length - 1] = 0xff993344;
         var cache = dev.phonemod.phone.map.Exploration.open(dir, "A").join();
         pixels[7 * 192 + 1] = 0xff123456;
         cache.copy(pixels, -65, -63, true);
         int[] overview = new int[pixels.length];
         cache.overview(overview, -128, -128, 8);
         assert overview[9 * 192 + 8] == 0xff123456;
         assert overview[9 * 192 + 7] == TerrainMap.UNKNOWN;
         cache.finish(false).join();
         java.util.Arrays.fill(pixels, TerrainMap.UNKNOWN);
         dev.phonemod.phone.map.Exploration.open(dir, "B").join().copy(pixels, -65, -63, false);
         assert pixels[0] == TerrainMap.UNKNOWN;
         cache = dev.phonemod.phone.map.Exploration.open(dir, "A").join();
         cache.copy(pixels, -65, -63, false);
         assert pixels[0] == 0xff011223 && pixels[pixels.length - 1] == 0xff993344;
         for (int i = 0; i < 80; i++) cache.copy(pixels, 256 * i, 0, true);
         cache.finish(false).join();
         try (var files = java.nio.file.Files.list(dir)) {
            assert java.nio.file.Files.size(files.findFirst().orElseThrow()) == 4 + 64 * (8 + 4096 * 4);
         }
         cache.finish(true).join();
         java.nio.file.Files.delete(dir);
         System.out.println("PASS local terrain persistence, isolation, eviction and deletion");
      } catch (java.io.IOException e) {
         throw new AssertionError(e);
      }
      System.out.println("PASS terrain cache, negative coordinates, pan reuse, zoom anchor and bounds");
      assert WaypointsApp.waypointName("x".repeat(41), 1) == null;
      assert WaypointsApp.waypointName("bad\nname", 1) == null;
      WaypointsApp.Waypoint waypoint = new WaypointsApp.Waypoint("Base", -12, 72, 48, "overworld", 123L);
      assert WaypointsApp.coordinates(waypoint).equals("-12, 72, 48");
      assert WaypointsApp.dimensionName("the_nether").equals("The Nether");
      WaypointsApp.Waypoint overworld = new WaypointsApp.Waypoint("Edge", -1, 80, 16, "minecraft:overworld", 0);
      assert WaypointsApp.convertedCoordinates(overworld).equals("-1, 80, 2");
      WaypointsApp.Waypoint nether = new WaypointsApp.Waypoint("Portal", -2, 68, 4, "minecraft:the_nether", 0);
      assert WaypointsApp.convertedCoordinates(nether).equals("-16, 68, 32");
      WaypointsApp.Waypoint custom = new WaypointsApp.Waypoint("Moon", 0, 0, 0, "example:moon", 0);
      assert WaypointsApp.convertedCoordinates(custom) == null;
      assert WaypointsApp.conversionLabel(custom).equals("No dimension conversion");
      WaypointsApp.Waypoint invalidNether = new WaypointsApp.Waypoint("Invalid", Integer.MAX_VALUE, 0, 0, "the_nether", 0);
      assert WaypointsApp.convertedCoordinates(invalidNether) == null;
      assert WaypointsApp.conversionLabel(invalidNether).equals("Conversion out of range");

      assert WaypointsApp.distance(0, 0).equals("0 m");
      assert WaypointsApp.distance(0, 142).equals("142 m");
      assert WaypointsApp.distance(-30, 40).equals("50 m");
      assert WaypointsApp.distance(3000, 4000).equals("5.0 km");
      assert WaypointsApp.bearing(0, -10).equals("N");
      assert WaypointsApp.bearing(10, -10).equals("NE");
      assert WaypointsApp.bearing(10, 0).equals("E");
      assert WaypointsApp.bearing(10, 10).equals("SE");
      assert WaypointsApp.bearing(0, 10).equals("S");
      assert WaypointsApp.bearing(-10, 10).equals("SW");
      assert WaypointsApp.bearing(-10, 0).equals("W");
      assert WaypointsApp.bearing(-10, -10).equals("NW");
      assert WaypointsApp.bearing(3, -10).equals("N");

      WaypointsApp.Waypoint saved = Json.GSON.fromJson(Json.GSON.toJson(waypoint), WaypointsApp.Waypoint.class);
      assert saved.x == -12 && saved.dimension.equals("overworld");

      var entries = new ArrayList<WaypointsApp.Waypoint>();
      entries.add(null);
      entries.add(new WaypointsApp.Waypoint("", 0, 0, 0, "overworld", 0));
      entries.add(new WaypointsApp.Waypoint("Bad\nname", 0, 0, 0, "overworld", 0));
      entries.add(new WaypointsApp.Waypoint("Missing dimension", 0, 0, 0, " ", 0));
      for (int i = 0; i < 130; i++) entries.add(new WaypointsApp.Waypoint("Point " + i, i, 64, 0, "overworld", i));
      var normalized = WaypointsApp.normalize(entries);
      assert normalized.size() == 128 && normalized.getFirst().name.equals("Point 0");
      assert WaypointsApp.normalize(null).isEmpty();
      System.out.println("PASS local waypoint validation, serialization and load bounds");
   }
}
