package skylyn.minecraft.core;
import java.util.*;
/** Local evidence about approach outcomes, not resource ownership or permanent exclusion. */
public final class DirectedWorkMemory {
 private record Failure(int count,long until){}
 private final Map<String,Failure> failures=new LinkedHashMap<>();
 public boolean allowed(String lead,long now){
   failures.entrySet().removeIf(e->e.getValue().until()<=now);
   var f=failures.get(lead);return f==null||f.count()<2;
 }
 public boolean observe(String lead,long now,boolean progress){
   if(lead==null||lead.isBlank()||now<0)return false;
   if(progress){failures.remove(lead);return false;}
   allowed(lead,now);
   if(!failures.containsKey(lead)&&failures.size()>=32)return false;
   var old=failures.get(lead);int n=Math.min(2,old==null?1:old.count()+1);
   failures.put(lead,new Failure(n,now+200));return n>=2;
 }
}
