#!/usr/bin/env python3
"""Prepare the pinned Nox relay checkout for private testing. Never deploys or pushes."""
import argparse
import pathlib
import subprocess

PIN = 'b51c79996dc6275a9612f78452292d9686c2a796'
HERE = pathlib.Path(__file__).resolve().parent

def replace(source, old, new):
    if source.count(old) != 1:
        raise SystemExit('Unexpected upstream source; refusing to modify: ' + old[:100])
    return source.replace(old, new, 1)

def prepare(conn, server):
    conn = replace(conn, '   String uuid;','   volatile boolean plusGroupCap;\n   long lastPlusInvite;\n   String uuid;')
    conn = replace(conn, '   private final Semaphore pending = new Semaphore(0);', '''   private final Semaphore pending = new Semaphore(0);
   private final LinkedBlockingDeque<Out> plusVoice = new LinkedBlockingDeque<>(128);
   private final LinkedBlockingDeque<Out> plusScreen = new LinkedBlockingDeque<>(2);

   void sendPlus(JsonObject json, byte[] data, java.util.function.BooleanSupplier allowed) {
      if (allowed == null || !allowed.getAsBoolean() || socket.isClosed()) return;
      var queue = "pg_audio".equals(json.get("t").getAsString()) ? plusVoice : plusScreen;
      Out frame = new Out(json,data,allowed);
      if (queue.offer(frame)) pending.release();
      else {
         Out dropped = queue.pollFirst();
         if (queue.offer(frame) && dropped == null) pending.release();
      }
   }''')
    conn = replace(conn, '''            if (o == null) {
               o = this.video.poll();
            }''', '''            if (o == null) o = plusVoice.poll();
            if (o == null) o = plusScreen.poll();
            if (o == null) o = this.video.poll();''')
    conn = replace(conn, 'if (this.out != null) {\n                     Frames.write(this.out, o.json(), o.data());', 'if (this.out != null && o.valid()) {\n                     Frames.write(this.out, o.json(), o.data());')
    conn = replace(conn, '         if (this.relay.udp != null) this.relay.udp.forget(this);','         this.relay.plusGroups.disconnect(this);\n         if (this.relay.udp != null) this.relay.udp.forget(this);')
    conn = replace(conn, '               this.status = hello.str("status");','               this.plusGroupCap = this.relay.plusGroups.enabled() && hello.bool("plusGroupCalls");\n               this.status = hello.str("status");')
    conn = replace(conn, '               w.addProperty("relayVersion", "1.10.2");','               w.addProperty("relayVersion", "1.10.2");\n               if (plusGroupCap) w.addProperty("plusGroupCalls", true);')
    conn = replace(conn, '         String var3 = f.type();\n         switch (var3) {','         if (this.relay.plusGroups.handle(this,f)) continue;\n         String var3 = f.type();\n         switch (var3) {')
    conn = replace(conn, '         if (!this.relay.store.areContacts(this.uuid, to)) {\n            fail.addProperty("reason", "not_contact");', '''         if (this.relay.plusGroups.busy(this) || this.relay.plusGroups.busy(this.relay.online.get(to))) {
            fail.addProperty("reason", "busy"); this.send(fail,null);
         } else if (!this.relay.store.areContacts(this.uuid, to)) {
            fail.addProperty("reason", "not_contact");''')
    conn = replace(conn, 'if (this.relay.activeCallOf(to) != null) { fail.addProperty("reason", "busy"); this.send(fail, null); return; }','if (this.relay.activeCallOf(to) != null || this.relay.plusGroups.busy(this.relay.online.get(to))) { fail.addProperty("reason", "busy"); this.send(fail, null); return; }')
    conn = replace(conn, '''   private record Out(JsonObject json, byte[] data) {
   }''', '''   private record Out(JsonObject json, byte[] data, java.util.function.BooleanSupplier allowed) {
      Out(JsonObject json, byte[] data) { this(json,data,null); }
      boolean valid() { return allowed == null || allowed.getAsBoolean(); }
   }''')
    server = replace(server,'    final Map<String, Call> calls = new ConcurrentHashMap<>();','    final Map<String, Call> calls = new ConcurrentHashMap<>();\n    final PlusGroups plusGroups = new PlusGroups(this);')
    server = replace(server,'''        udp = new Udp(this, Integer.parseInt(config.getProperty("udp-port", String.valueOf(port)).trim()));
        udp.start();''','''        if (!plusGroups.requested()) {
            udp = new Udp(this, Integer.parseInt(config.getProperty("udp-port", String.valueOf(port)).trim()));
            udp.start();
        }''')
    server = replace(server, 'try (ServerSocket server = new ServerSocket(port)) {', '''try (ServerSocket server = plusGroups.requested()
                ? new ServerSocket(port, 50, java.net.InetAddress.getLoopbackAddress())
                : new ServerSocket(port)) {''')
    server = replace(server, '            long now = System.currentTimeMillis();\n            for (Call c : calls.values()) {','            plusGroups.reap();\n            long now = System.currentTimeMillis();\n            for (Call c : calls.values()) {')
    return conn, server

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('checkout',type=pathlib.Path)
    parser.add_argument('--apply',action='store_true',help='modify the separate clean pinned checkout; otherwise only validate')
    args=parser.parse_args()
    root=args.checkout.resolve()
    def git(*cmd): return subprocess.check_output(['git','-C',str(root),*cmd],text=True).strip()
    if git('rev-parse','HEAD') != PIN or git('status','--porcelain'):
        raise SystemExit('Requires a separate clean checkout at '+PIN)
    target=root/'relay/src/main/java/dev/phonemod/relay'
    conn, server=prepare((target/'Conn.java').read_text(encoding="utf-8"),(target/'RelayServer.java').read_text(encoding="utf-8"))
    files={'Conn.java':conn,'RelayServer.java':server,'PlusGroups.java':(HERE/'PlusGroups.java').read_text(encoding="utf-8")}
    for name in ('GroupConsent','GroupRoute'):
        original=HERE.parent/'relay-lab/src/dev/phonemod/lab'/f'{name}.java'
        files[name+'.java']=original.read_text(encoding="utf-8").replace('package dev.phonemod.lab;', 'package dev.phonemod.relay;',1)
    if any((target/n).exists() for n in ('PlusGroups.java','GroupConsent.java','GroupRoute.java')):
        raise SystemExit('Target group files already exist')
    if args.apply:
        for name, text in files.items(): (target/name).write_text(text,encoding='utf-8')
        print('Source changes prepared. Review git diff and compile relay locally. No deployment performed.')
    else: print('Pinned checkout and all transformation anchors verified; rerun with --apply to prepare source.')
if __name__=='__main__': main()
