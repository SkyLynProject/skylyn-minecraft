package skylyn.minecraft.core;
import java.util.*;
/** Single-use admission tickets. Admission is not execution or observed effect. */
public final class ActionGate {
 public record Ticket(UUID actor,UUID task,long epoch,long sequence,long expires){}
 private final Thread owner=Thread.currentThread();
 private final Map<UUID,Ticket> current=new HashMap<>();private long sequence;
 private void check(){if(Thread.currentThread()!=owner)throw new IllegalStateException();}
 public Ticket issue(UUID actor,UUID task,long epoch,long expires){check();var t=new Ticket(actor,task,epoch,++sequence,expires);current.put(actor,t);return t;}
 public boolean admit(Ticket t,long epoch,long now){check();if(t.epoch!=epoch||now>t.expires)return false;return current.remove(t.actor,t);}
 public void revoke(UUID actor){check();current.remove(actor);}
}
