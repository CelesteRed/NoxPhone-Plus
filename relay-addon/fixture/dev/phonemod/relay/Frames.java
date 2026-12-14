package dev.phonemod.relay;
import com.google.gson.*;
final class Frames { record Frame(JsonObject json,byte[] data) { String str(String k){return json.has(k)?json.get(k).getAsString():null;} String type(){return str("t");} } }
