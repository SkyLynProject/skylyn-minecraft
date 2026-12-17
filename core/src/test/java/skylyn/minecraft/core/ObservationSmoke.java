package skylyn.minecraft.core;
import java.util.*;
public class ObservationSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var s=new Knowledge.Scope("r","w",UUID.randomUUID(),1);
  var pos=new ObservedStructure.Pos(1,2,3);
  var f=new ObservationFrame(s,10,List.of(new ObservedStructure.Cell(pos,Set.of("wood"))),true);
  check(f.applicable(s,12,2));check(!f.applicable(s,13,2));check(!f.applicable(s,9,2));
  check(!f.applicable(new Knowledge.Scope("r","w",s.observer(),2),12,2));
  var region=new SpatialProtection.Region("w",pos,pos);
  var natural=SpatialProtection.Origin.NATURAL_CONFIRMED;
  check(SpatialProtection.assess("w",pos,natural,true,false,List.of(region))==SpatialProtection.Advice.PROTECT);
  check(SpatialProtection.assess("other",pos,natural,true,false,List.of(region))==SpatialProtection.Advice.ELIGIBLE_FOR_AUTHORITY_CHECK);
  check(SpatialProtection.assess("w",pos,SpatialProtection.Origin.UNKNOWN,true,false,List.of())==SpatialProtection.Advice.REVIEW);
  check(SpatialProtection.assess("w",pos,natural,false,false,List.of())==SpatialProtection.Advice.REVIEW);
  check(SpatialProtection.assess("w",pos,natural,true,true,List.of())==SpatialProtection.Advice.REVIEW);
  check(SpatialProtection.assess("w",pos,SpatialProtection.Origin.HUMAN_MODIFIED,true,false,List.of())==SpatialProtection.Advice.PROTECT);
  System.out.println("ObservationSmoke OK");
 }
}
