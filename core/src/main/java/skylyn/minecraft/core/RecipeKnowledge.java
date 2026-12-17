package skylyn.minecraft.core;
import java.util.*;
/** L0 recipe alternatives; bounded enumeration, never a task or permission. */
public final class RecipeKnowledge {
 public record Result(String revision,List<CapabilityKnowledge.Mechanism> mechanisms,boolean complete){
  public Result {mechanisms=List.copyOf(mechanisms);}
 }
 public static Result expand(RuleCatalog catalog,String output,int budget){
  if(budget<1)throw new IllegalArgumentException("budget");
  var out=new ArrayList<CapabilityKnowledge.Mechanism>();
  boolean complete=true;
  for(var r:catalog.recipes()){
   if(!r.output().equals(output))continue;
   var choices=r.inputs().stream().map(i->i.alternatives().stream().sorted().toList()).toList();
   int[] cursor=new int[choices.size()];long variant=0;
   while(true){
    if(out.size()==budget){complete=false;break;}
    var inputs=new TreeMap<String,Integer>();
    for(int i=0;i<cursor.length;i++)inputs.merge(choices.get(i).get(cursor[i]),r.inputs().get(i).count(),Math::addExact);
    out.add(new CapabilityKnowledge.Mechanism(r.id()+"#"+variant++,inputs,Map.of(r.output(),r.count()),Set.of("station:"+r.station()),"craft"));
    int i=cursor.length-1;
    while(i>=0&&++cursor[i]==choices.get(i).size()){cursor[i]=0;i--;}
    if(i<0)break;
   }
   if(!complete)break;
  }
  return new Result(catalog.revision(),out,complete);
 }
}
