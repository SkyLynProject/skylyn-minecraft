package skylyn.minecraft.core;
import java.util.*;
public class SpatialAuthoritySmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var a=UUID.randomUUID();var p=new ObservedStructure.Pos(0,0,0);
  var r=new SpatialProtection.Region("w",p,p);
  var g=new SpatialAuthority.Grant(a,r,Set.of(SpatialAuthority.Operation.BREAK),1,10);
  var op=SpatialAuthority.Operation.BREAK;
  check(SpatialAuthority.evaluate(a,"w",p,op,1,10,false,List.of(),List.of(g))==SpatialAuthority.Decision.GRANTED);
  check(SpatialAuthority.evaluate(a,"w",p,op,1,11,false,List.of(),List.of(g))==SpatialAuthority.Decision.NOT_AUTHORIZED);
  check(SpatialAuthority.evaluate(a,"w",p,op,2,10,false,List.of(),List.of(g))==SpatialAuthority.Decision.NOT_AUTHORIZED);
  check(SpatialAuthority.evaluate(a,"w",p,op,1,10,true,List.of(),List.of(g))==SpatialAuthority.Decision.PROTECTED);
  check(SpatialAuthority.evaluate(a,"w",p,op,1,10,false,List.of(r),List.of(g))==SpatialAuthority.Decision.PROTECTED);
  check(SpatialAuthority.evaluate(a,"w",p,SpatialAuthority.Operation.PLACE,1,10,false,List.of(),List.of(g))==SpatialAuthority.Decision.NOT_AUTHORIZED);
  var scope=new Knowledge.Scope("r","w",a,1);
  var f=new ObservationFrame(scope,1,List.of(new ObservedStructure.Cell(new ObservedStructure.Pos(1,0,0),Set.of("wood"))),true);
  check(StructureFeatures.adjacent(f,p,"wood").truth()==SemanticInterpreter.Truth.PRESENT);
  check(StructureFeatures.adjacent(f,p,"stone").truth()==SemanticInterpreter.Truth.UNKNOWN);
  System.out.println("SpatialAuthoritySmoke OK");
 }
}
