package skylyn.minecraft.core;
import java.util.*;
/** L0: bounded expansion advice from L2 confirmed observations. No placement authority. */
public final class WarehouseNetwork {
 private WarehouseNetwork(){}
 public static final List<String> CATEGORIES=List.of("food","materials","minerals","general");
 public static String category(String role){
  int i=role.indexOf('#');return i<0?role:role.substring(0,i);
 }
 public static boolean storageRole(String role){return role!=null&&CATEGORIES.contains(category(role));}
 public record Store(String role,boolean fresh,boolean saturated){
  public Store{if(!storageRole(role))throw new IllegalArgumentException();}
 }
 /** One overflow store per category in this research snapshot. Unknown capacity is not full. */
 public static List<String> expansion(Collection<Store> stores,Set<String> cargo){
  var result=new ArrayList<String>();
  for(String c:CATEGORIES){
   var group=stores.stream().filter(s->category(s.role()).equals(c)).toList();
   if(cargo.contains(c)&&group.size()==1&&group.get(0).role().equals(c)&&group.get(0).fresh()&&group.get(0).saturated())result.add(c+"#2");
  }
  return List.copyOf(result);
 }
 public static Set<String> categories(Set<String> roles){
  var out=new HashSet<String>(roles);
  for(String role:roles)if(storageRole(role))out.add(category(role));
  return Set.copyOf(out);
 }
}
