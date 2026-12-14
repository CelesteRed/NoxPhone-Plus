package dev.phonemod.phone.web;

public final class BrowserChecks {
   public static void run() throws Exception {
      for (String url : new String[]{"file:///secret", "javascript:alert(1)", "http://localhost",
            "https://youtube.com.evil.example/", "https://user@youtube.com", "https://youtube.com:8080",
            "https://youtube.com\\@example.org", "a".repeat(1025)}) assert Web.toUrl(url) == null;
      assert Web.toUrl("test & video").endsWith("search_query=test+%26+video");
      assert Web.toUrl("youtu.be/test").equals("https://youtu.be/test");
      String fixture = BrowserChecks.class.getName();
      var engine = new ChromiumBridge(fixture, fixture);
      assert engine.ready() && !engine.open();
      engine.resize(810, 960);
      engine.load("https://m.youtube.com");
      assert engine.open() && engine.width() == 810 && engine.height() == 960;
      engine.load("https://vimeo.com");
      assert engine.url().equals("https://vimeo.com") && created == 1;
      engine.close();
      engine.close();
      assert closed == 1 && !engine.open();
      engine.load("https://youtu.be/test");
      assert created == 2;
      engine.resize(180, 380);
      assert !engine.open() && closed == 2 && !engine.ready();
      System.out.println("PASS video URL policy, simulated browser reuse, cleanup and resize failure");
   }

   private static int created, closed;
   private String url;
   public static boolean isInitialized() { return true; }
   public static BrowserChecks createBrowser(String url, boolean transparent, int w, int h) {
      created++;
      var browser = new BrowserChecks();
      browser.url = url;
      return browser;
   }
   public void loadURL(String url) { this.url = url; }
   public void close() { closed++; }
   public String getURL() { return url; }
   public void resize(int w, int h) { throw new IllegalStateException(); }
   public void setFocus(boolean focus) {}
   public boolean isTextureReady() { return false; }
   public Object getTextureIdentifier() { return null; }
   public boolean isLoading() { return false; }
   public boolean canGoBack() { return false; }
   public void goBack() {}
   public void reload() {}
   public void executeJavaScript(String code, String origin, int line) {}
   public void sendMouseMove(int x, int y) {}
   public void sendMousePress(int x, int y, int button) {}
   public void sendMouseRelease(int x, int y, int button) {}
   public void sendMouseWheel(int x, int y, double amount, int mods) {}
   public void sendKeyPress(int key, long scan, int mods) {}
   public void sendKeyRelease(int key, long scan, int mods) {}
   public void sendKeyTyped(char c, int mods) {}
}
