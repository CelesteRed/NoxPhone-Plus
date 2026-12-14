package com.google.gson;
public class JsonPrimitive extends JsonElement { final Object value; public JsonPrimitive(Object x){value=x;} public boolean isString(){return value instanceof String;} public String getAsString(){return value.toString();} }
