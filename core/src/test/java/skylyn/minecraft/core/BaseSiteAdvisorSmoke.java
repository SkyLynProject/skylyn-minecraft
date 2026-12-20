package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class BaseSiteAdvisorSmoke {
 public static void main(String[] args){
  var a=new Cell(0,0,0);var b=new Cell(4,0,0);
  var dry=new BaseSiteAdvisor.Site(a,3,0,false,true);
  var wet=new BaseSiteAdvisor.Site(b,3,4,true,true);
  var unsafe=new BaseSiteAdvisor.Site(a,4,0,true,false);
  assert BaseSiteAdvisor.select(List.of(dry,wet,unsafe)).orElseThrow().equals(wet);
  assert BaseSiteAdvisor.select(List.of(unsafe)).isEmpty();
  assert BaseSiteAdvisor.inDistrict(a,b,8);
  assert !BaseSiteAdvisor.inDistrict(a,a.offset(8,0,8),8);
  assert !BaseSiteAdvisor.inDistrict(a,a.offset(0,4,0),8);
  System.out.println("PASS: safe site, water preference, bounded district");
 }
}
