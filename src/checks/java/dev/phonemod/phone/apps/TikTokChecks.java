package dev.phonemod.phone.apps;

import java.nio.charset.StandardCharsets;

public final class TikTokChecks {
   public static void run() throws Exception {
      for (String ours : new String[]{"https://www.tiktok.com/foryou", "https://tiktok.com", "https://m.tiktok.com/@a/video/1"}) {
         assert TikTokApp.tikTok(ours) : ours;
      }
      for (String other : new String[]{null, "", "about:blank", "http://www.tiktok.com", "https://tiktok.com.evil.example", "https://eviltiktok.com",
            "https://accounts.google.com/x?u=tiktok.com", "javascript:alert(1)", "https://www.tiktok.com@evil.example/"}) {
         assert !TikTokApp.tikTok(other) : other;
      }

      var page = TikTokApp.Page.parse("{\"v\":1,\"view\":\"feed\",\"ready\":true,\"prompt\":false,\"typing\":false,\"back\":true,\"copy\":null,\"act\":\"logout\"}");
      assert page.feed() && page.ready() && page.back() && !page.typing() && !page.light() && !page.plays() && page.copy() == null && page.act().equals("logout");
      for (String bad : new String[]{null, "", "null", "[]", "5", "{\"ready\":", "{\"ready\":{}".concat("x"), "x".repeat(5000)}) {
         assert TikTokApp.Page.parse(bad) == null : bad;
      }
      assert !TikTokApp.Page.parse("{}").ready() && !TikTokApp.Page.parse("{\"ready\":{}}").ready();

      // the page script: present, only for TikTok's top page, talks to nobody and never turns text into HTML
      String script;
      try (var in = TikTokApp.class.getResourceAsStream("/assets/phone/web/tiktok.js")) {
         script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      }
      assert script.contains("window.top !== window || window.__np") && script.contains("tiktok\\.com$/.test(location.hostname)");
      for (String no : new String[]{"fetch(", "XMLHttpRequest", "sendBeacon", "WebSocket", "innerHTML", "outerHTML", "insertAdjacentHTML", "document.write",
            "eval(", "new Function", "document.cookie", "localStorage", ".password"}) {
         assert !script.contains(no) : no;
      }
      for (String call : new String[]{"state:", "step:", "side:", "toggle:", "like:", "back:", "volume:", "park:"}) assert script.contains(call) : call;
      for (String icon : new String[]{"tiktok.png", "tiktok.png.mcmeta"}) assert TikTokApp.class.getResource("/assets/phone/textures/app/" + icon) != null : icon;
      System.out.println("PASS TikTok page state, address checks and page script limits");
   }
}
