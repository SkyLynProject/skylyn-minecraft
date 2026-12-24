package skylyn.minecraft.core;
public final class FacilitySitePlanSmoke{
 public static void main(String[] args){
   var p=new FacilitySitePlan<String>();
   assert p.assign("table","a");assert p.assign("table","a");
   assert !p.assign("table","b");assert !p.assign("minerals","a");
   assert p.assign("minerals","b");assert p.site("table").orElseThrow().equals("a");
   var board=new SharedFacilityBoard<String>();var a=java.util.UUID.randomUUID();
   assert board.reserve("table",a,0,20);board.releaseActor(a);
   assert p.site("table").orElseThrow().equals("a");assert !p.allows("table","c");
   assert !p.releaseUnbuilt("minerals","b",30,false,false,false);
   assert !p.releaseUnbuilt("minerals","b",30,true,true,false);
   assert !p.releaseUnbuilt("minerals","b",30,true,false,true);
   assert !p.releaseUnbuilt("minerals","wrong",30,true,false,false);
   assert p.releaseUnbuilt("minerals","b",30,true,false,false);
   assert p.site("minerals").isEmpty()&&!p.mayRetry("minerals","b",30);
   assert p.assign("minerals","c")&&p.site("table").orElseThrow().equals("a");
   System.out.println("PASS: stable group site, no relocation on task release, no overlapping sites");
 }
}
