package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
public final class BalancedProductionRootsSmoke {
 public static void main(String[] args){
  var roots=new ArrayList<Root>();
  for(int i=0;i<8;i++)roots.add(new Root("EQUIP:pick","pick_"+i,1,100));
  var hoe=new Root("CULTIVATE:food","hoe",1,90);
  var bread=new Root("SUPPLY:food","bread",1,80);
  roots.add(hoe);roots.add(bread);
  var out=balancedRoots(roots,4);
  assert out.size()==4&&out.contains(hoe)&&out.contains(bread);
  assert out.get(0).goal().equals("EQUIP:pick");
  assert balancedRoots(roots,0).isEmpty();
  assert balancedRoots(List.of(hoe,hoe),8).size()==1;
  System.out.println("PASS: bounded production roots, goal coverage, deduplication");
 }
}
