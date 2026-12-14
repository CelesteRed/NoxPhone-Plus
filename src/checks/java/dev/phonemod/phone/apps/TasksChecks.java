package dev.phonemod.phone.apps;

import dev.phonemod.phone.data.Json;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

public class TasksChecks {
   public static TasksApp empty(java.nio.file.Path path) {
      TasksApp app = new TasksApp();
      app.load(path);
      return app;
   }

   public static void run() throws Exception {
      TasksApp layout = new TasksApp();
      assert layout.supportsTablet() && layout.supportsLandscape() && !layout.animates();
      layout.viewTop = 80;
      layout.viewBottom = 140;
      layout.listHit(0, 40, 22, 20, () -> {});
      layout.listHit(0, 65, 22, 20, () -> {});
      layout.listHit(0, 135, 22, 20, () -> {});
      assert layout.hits.size() == 2 && layout.hits.getFirst().y() == 80;
      assert layout.hits.getFirst().h() == 5 && layout.hits.getLast().h() == 5;
      layout.contentHeight = 500;
      layout.mouseScrolled(10, 110, -0.5);
      assert layout.animates() && layout.scrollTarget == 12;
      System.out.println("PASS clipped controls, settled tasks, fractional scroll wake");
      var note = new NotesApp.Note();
      note.text = "Beacon and 4 stacks";
      assert NotesApp.matches(note, "");
      assert NotesApp.matches(note, "BEACON");
      assert !NotesApp.matches(note, "shulker");
      var dir = Files.createTempDirectory("phone-tasks");
      var path = dir.resolve("tasks.json");
      TasksApp app = new TasksApp();
      app.load(path);
      app.saveTask(" ");
      assert app.typing() && !Files.exists(path);
      app.saveTask("x".repeat(121));
      app.saveTask("  Build roof ");
      app.saveTask("Build roof");
      app.toggle(1);
      app.remove(0);
      app.undo();
      Json.IO.submit(() -> {}).get(2, TimeUnit.SECONDS);
      TasksApp.Task[] tasks = Json.GSON.fromJson(Files.readString(path), TasksApp.Task[].class);
      assert tasks.length == 2 && tasks[0].title().equals("Build roof");
      assert !tasks[0].done() && tasks[1].done();
      app.load(path);
      app.remove(0);
      Json.IO.submit(() -> {}).get(2, TimeUnit.SECONDS);
      assert Json.GSON.fromJson(Files.readString(path), TasksApp.Task[].class)[0].done();
      Files.delete(path);
      Files.delete(dir);
      System.out.println("PASS local tasks, validation, duplicate titles, completion, undo and persistence");
   }
}
