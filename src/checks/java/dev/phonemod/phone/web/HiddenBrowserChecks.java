package dev.phonemod.phone.web;

import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public final class HiddenBrowserChecks {
   public static void run() {
      // where browsers are looked for: Chrome first, then Edge, which Windows comes with
      var windows = HiddenBrowser.candidates("Windows 11", Map.of("ProgramFiles", "C:\\Program Files", "ProgramFiles(x86)", "C:\\Program Files (x86)", "LOCALAPPDATA", " "));
      assert windows.size() == 6 && windows.get(0).name().equals("Google Chrome") && windows.get(2).name().equals("Microsoft Edge") : windows;
      assert windows.stream().anyMatch(a -> a.file().toString().equals("C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"));
      assert HiddenBrowser.candidates("Windows 11", Map.of()).isEmpty();
      assert HiddenBrowser.candidates("Mac OS X", Map.of()).get(0).file().equals(Path.of("/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"));
      var linux = HiddenBrowser.candidates("Linux", Map.of("PATH", "/a" + java.io.File.pathSeparator + java.io.File.pathSeparator + "/b"));
      assert linux.get(0).file().equals(Path.of("/a", "google-chrome-stable")) && linux.get(1).file().equals(Path.of("/b", "google-chrome-stable")) && linux.size() == 12;
      assert HiddenBrowser.profileDir("tiktok").endsWith(Path.of("NoxPhonePlus", "tiktok"));

      // only a complete, well-formed port file is used
      assert List.of(HiddenBrowser.address("50321\n/devtools/browser/0a1b-2c")).equals(List.of("50321", "/devtools/browser/0a1b-2c"));
      for (String bad : new String[]{"", "50321", "50321\n", "0\n/devtools/browser/a", "123456\n/devtools/browser/a", "80\n@evil.example/", "80\n/devtools/browser/a\nmore", "x\n/devtools/browser/a"}) {
         assert HiddenBrowser.address(bad) == null : bad;
      }

      assert HiddenBrowser.text(JsonParser.parseString("{\"result\":{\"type\":\"string\",\"value\":\"{}\"}}").getAsJsonObject()).equals("{}");
      for (String none : new String[]{"{}", "{\"result\":{}}", "{\"result\":{\"type\":\"undefined\"}}", "{\"result\":{\"type\":\"number\",\"value\":1}}"}) {
         assert HiddenBrowser.text(JsonParser.parseString(none).getAsJsonObject()) == null : none;
      }
      System.out.println("PASS hidden browser search order, port file and page answers");
   }
}
