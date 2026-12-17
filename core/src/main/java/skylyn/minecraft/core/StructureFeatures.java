package skylyn.minecraft.core;
import java.util.*;
/** Generic local relations. Missing observations never imply absence. */
public final class StructureFeatures {
 public static SemanticInterpreter.Feature adjacent(ObservationFrame frame,ObservedStructure.Pos origin,String property){
  var graph=frame.structure();boolean unknown=false;
  for(int[] d:new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}}){
   long x=(long)origin.x()+d[0],y=(long)origin.y()+d[1],z=(long)origin.z()+d[2];
   if(x<Integer.MIN_VALUE||x>Integer.MAX_VALUE||y<Integer.MIN_VALUE||y>Integer.MAX_VALUE||z<Integer.MIN_VALUE||z>Integer.MAX_VALUE){unknown=true;continue;}
   var cell=graph.at(new ObservedStructure.Pos((int)x,(int)y,(int)z));
   if(cell.isEmpty()){unknown=true;continue;}
   if(cell.get().properties().contains(property))return feature(frame,origin,property,SemanticInterpreter.Truth.PRESENT);
  }
  return feature(frame,origin,property,unknown?SemanticInterpreter.Truth.UNKNOWN:SemanticInterpreter.Truth.ABSENT);
 }
 private static SemanticInterpreter.Feature feature(ObservationFrame f,ObservedStructure.Pos p,String property,SemanticInterpreter.Truth truth){
  return new SemanticInterpreter.Feature("adjacent:"+property,truth,truth==SemanticInterpreter.Truth.UNKNOWN?List.of():List.of(new Knowledge.Evidence("frame:"+f.scope()+":"+p,Knowledge.Kind.INFERENCE,"adjacent:"+property+"="+truth,f.tick())));
 }
}
