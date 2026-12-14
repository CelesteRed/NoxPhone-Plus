package dev.phonemod.phone.apps;

public final class StatsChecks {
   public static void run() {
      assert "https://discord.gg/abc".equals(DiscordApp.url("https://discord.com/invite/abc?test"));
      assert DiscordApp.url("https://discord.gg.evil.invalid/abc") == null;
      assert DiscordApp.url("file:///tmp/test") == null;
      assert WeatherApp.fahrenheit(0.15F) == 32;
      assert WeatherApp.fahrenheit(0.8F) == 71;
      assert WeatherApp.fahrenheit(2F) == 107;
      assert StatsApp.count(null).equals("—");
      assert StatsApp.count(-1L).equals("—");
      assert StatsApp.count(0).equals("0");
      assert StatsApp.count(3000000000L).equals("3000000000");
      assert StatsApp.duration(0).equals("0m");
      assert StatsApp.duration(1200).equals("1m");
      assert StatsApp.duration(72000).equals("1h 0m");
      assert StatsApp.duration(1728000).equals("1d 0h");
      assert StatsApp.duration(-1).equals("0m");
      assert StatsApp.distance(0).equals("0 m");
      assert StatsApp.distance(123400).equals("1.2 km");
      assert StatsApp.distance(-10).equals("0 m");
      assert StatsApp.hearts(null).equals("—");
      assert StatsApp.hearts(0).equals("0.0 hp");
      assert StatsApp.hearts(75).equals("7.5 hp");
      System.out.println("PASS local Minecraft statistics formatting");
   }
}
