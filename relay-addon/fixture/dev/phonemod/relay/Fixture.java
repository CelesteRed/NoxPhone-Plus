package dev.phonemod.relay;
import com.google.gson.*; import java.util.*;
public class Fixture {
 static String id=UUID.randomUUID().toString();
 static JsonObject packet(String t){var j=Conn.msg(t);j.addProperty("callId",id);j.addProperty("rev",1);return j;}
 static void send(PlusGroups g,Conn c,JsonObject j,byte[] b){assert g.handle(c,new Frames.Frame(j,b));}
 public static void main(String[] args){
  RelayServer r=new RelayServer(); r.config.setProperty("plus-group-calls","true"); PlusGroups g=new PlusGroups(r);
  Conn a=new Conn(), b=new Conn(), c=new Conn(), stranger=new Conn(); for(Conn p:List.of(a,b,c,stranger)) r.online.put(p.uuid,p);
  var invite=packet("pg_invite"); var names=new JsonArray(); names.add(b.uuid); names.add(c.uuid); invite.add("members",names); send(g,a,invite,new byte[0]);
  assert a.count("pg_offer")==1 && b.count("pg_offer")==1 && c.count("pg_offer")==1 && stranger.count("pg_offer")==0;
  send(g,a,packet("pg_accept"),new byte[0]); send(g,b,packet("pg_accept"),new byte[0]);
  var audio=packet("pg_audio");audio.addProperty("seq",0);send(g,a,audio,new byte[]{1}); assert b.count("pg_audio")==0;
  send(g,c,packet("pg_accept"),new byte[0]); assert a.count("pg_ready")==1 && b.count("pg_ready")==1 && c.count("pg_ready")==1;
  send(g,stranger,audio,new byte[]{9}); assert b.count("pg_audio")==0;
  send(g,a,audio,new byte[]{1}); assert b.count("pg_audio")==1 && c.count("pg_audio")==1;
  var queued=b.events.getLast();assert queued.guard().getAsBoolean();
  send(g,a,packet("pg_offer_screen"),new byte[0]); var offer=b.events.getLast().j();long stream=Long.parseLong(offer.get("stream").getAsString());
  var screen=packet("pg_screen");screen.addProperty("stream",stream);screen.addProperty("seq",0);send(g,a,screen,new byte[]{2});assert b.count("pg_screen")==0;
  var view=packet("pg_view_screen");view.addProperty("owner",a.uuid);view.addProperty("stream",stream);send(g,b,view,new byte[0]);send(g,a,screen,new byte[]{2});assert b.count("pg_screen")==1 && c.count("pg_screen")==0;
  var picture=b.events.getLast();assert picture.guard().getAsBoolean();
  var unview=packet("pg_unview_screen");unview.addProperty("owner",a.uuid);unview.addProperty("stream",stream);send(g,b,unview,new byte[0]);assert !picture.guard().getAsBoolean();
  send(g,c,packet("pg_leave"),new byte[0]);assert !queued.guard().getAsBoolean() && !g.busy(a) && a.count("pg_end")==1;
  System.out.println("PASS adapter fixture: three-party offer/accept, guarded Opus fan-out, screen opt-in/revocation, unknown peer, leave and queued delivery cancellation (stub upstream API, not a live relay)");
 }
}
