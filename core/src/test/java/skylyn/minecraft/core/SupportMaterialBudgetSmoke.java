package skylyn.minecraft.core;

import java.util.*;

/** Independent ordered-stock oracle for L0 support-material advice. */
public final class SupportMaterialBudgetSmoke {
 private static final List<String> ORDER=List.of("minecraft:coarse_dirt","minecraft:dirt",
     "minecraft:netherrack","minecraft:cobblestone","minecraft:cobbled_deepslate","minecraft:end_stone");
 private static final int[] COST={1,1,2,4,5,5};
 private static final String OTHER="minecraft:sand";
 private static final String UNKNOWN="other:material";
 private static final int TARGET=8;
 private static int checked;
 private static void check(Map<String,Integer> actual){
   long total=0;
   int remain=TARGET,retained=0;
   for(String key:ORDER){
     int held=Math.max(0,actual.getOrDefault(key,0));
     total+=held;
     int expected=Math.min(remain,held);
     int result=SupportMaterialAdvisor.retain(key,actual);
     assert result==expected : key+" expected "+expected+" got "+result+" stock="+actual;
     retained+=result;
     remain-=expected;
   }
   int expected=(int)Math.min(Integer.MAX_VALUE,total);
   assert SupportMaterialAdvisor.stock(actual)==expected : actual;
   assert SupportMaterialAdvisor.deficit(actual)==Math.max(0,TARGET-expected);
   assert retained==Math.min(TARGET,expected);
   assert SupportMaterialAdvisor.retain(OTHER,actual)==0;
   assert SupportMaterialAdvisor.retain(UNKNOWN,actual)==0;
   assert SupportMaterialAdvisor.retain(null,actual)==0;
   checked++;
 }
 public static void main(String[] args){
   assert SupportMaterialAdvisor.materials().equals(ORDER);
   for(int i=0;i<ORDER.size();i++){
     assert SupportMaterialAdvisor.supported(ORDER.get(i));
     assert SupportMaterialAdvisor.preference(ORDER.get(i))==COST[i];
   }
   assert SupportMaterialAdvisor.preference(OTHER)==Integer.MAX_VALUE;
   boolean immutable=false;
   try{SupportMaterialAdvisor.materials().add(OTHER);}catch(UnsupportedOperationException expected){immutable=true;}
   assert immutable&&SupportMaterialAdvisor.materials().equals(ORDER);
   check(Map.of());
   check(Map.of(OTHER,Integer.MAX_VALUE,UNKNOWN,500));
   check(Map.of(ORDER.get(0),Integer.MAX_VALUE,ORDER.get(1),Integer.MAX_VALUE));
   check(Map.of(ORDER.get(0),-7,ORDER.get(5),Integer.MAX_VALUE));
   for(String key:ORDER)for(int n=-2;n<=64;n++)check(Map.of(key,n));
   var random=new Random(19970823L);
   for(int n=0;n<5000;n++){
     Map<String,Integer> actual=new HashMap<>();
     for(String key:ORDER)if(random.nextBoolean())
       actual.put(key,random.nextInt(8)==0?Integer.MAX_VALUE:random.nextInt(70)-5);
     actual.put(OTHER,64);
     actual.put(UNKNOWN,64);
     check(actual);
   }
   // An inventory change after a previous query must still affect the next one.
   var change=new HashMap<String,Integer>();
   change.put(ORDER.get(0),2);change.put(ORDER.get(1),8);check(change);
   change.put(ORDER.get(0),8);check(change);
   change.clear();check(change);
   System.out.println("SupportMaterialBudgetSmoke OK: "+checked+" differential stock cases");
 }
}
