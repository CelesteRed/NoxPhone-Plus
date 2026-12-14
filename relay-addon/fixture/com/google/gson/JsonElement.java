package com.google.gson;
public class JsonElement { public boolean isJsonPrimitive(){return this instanceof JsonPrimitive;} public boolean isJsonArray(){return this instanceof JsonArray;} public JsonPrimitive getAsJsonPrimitive(){return (JsonPrimitive)this;} public String getAsString(){return toString();} }
