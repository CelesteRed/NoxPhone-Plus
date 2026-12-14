package com.google.gson;
import java.util.*;
public class JsonArray extends JsonElement implements Iterable<JsonElement> { final List<JsonElement> values=new ArrayList<>(); public void add(JsonElement e){values.add(e);} public void add(String e){add(new JsonPrimitive(e));} public boolean isEmpty(){return values.isEmpty();} public int size(){return values.size();} public Iterator<JsonElement> iterator(){return values.iterator();} }
