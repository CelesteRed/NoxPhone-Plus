package dev.phonemod.relay;
import java.util.*;
final class RelayServer { final Properties config=new Properties(); boolean onlineMode=true; final Map<String,Conn> online=new HashMap<>(); final Store store=new Store(); Object activeCallOf(String u){return null;} static final class Store { boolean areContacts(String a,String b){return !a.equals(b);} } }
