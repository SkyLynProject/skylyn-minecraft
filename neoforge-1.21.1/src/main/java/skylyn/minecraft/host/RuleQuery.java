package skylyn.minecraft.host;
import net.minecraft.server.MinecraftServer;
import skylyn.minecraft.core.RecipeKnowledge;
/** Server-thread diagnostic only. Captures current supported recipe subset on demand. */
final class RuleQuery {
 static String describe(MinecraftServer server,String output){
  var catalog=VanillaRecipeProvider.capture(server,"query-tick:"+server.getTickCount());
  var result=RecipeKnowledge.expand(catalog,output,16);
  var text=new StringBuilder("Supported crafting subset; query=").append(result.revision())
    .append(" candidates=").append(result.mechanisms().size()).append(" enumerationComplete=").append(result.complete());
  for(var m:result.mechanisms())text.append("\n").append(m.id()).append(" ").append(m.inputs()).append(" -> ").append(m.outputs()).append(" ").append(m.conditions());
  return text.toString();
 }

 static String solve(SkyLynMod.Actor actor,net.minecraft.server.level.ServerLevel level,String output,int quantity,net.minecraft.core.BlockPos station){
  var catalog=VanillaRecipeProvider.capture(level.getServer(),"query-tick:"+level.getServer().getTickCount());
  var expanded=skylyn.minecraft.core.CatalogDependency.expand(catalog,output,128);
  var stock=new java.util.TreeMap<String,Integer>();
  var staged=actor.inventory().stage();
  for(int i=0;i<staged.getContainerSize();i++){
   var stack=staged.getItem(i);
   if(!stack.isEmpty()&&stack.getComponentsPatch().isEmpty())stock.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),stack.getCount(),Integer::sum);
  }
  var conditions=station!=null&&CraftBackend.station(actor,level,station)?java.util.Set.of("station:minecraft:crafting_table"):java.util.Set.<String>of();
  var result=skylyn.minecraft.core.ConditionSolver.solve(expanded.mechanisms(),java.util.Map.of(output,quantity),java.util.Set.of(),stock,conditions,512,12,3);
  return "ADVISORY ONLY actor="+actor.getUUID()+" world="+level.dimension().location()+" capture="+expanded.revision()+" subsetComplete="+expanded.complete()+" searchLimited="+result.limited()+" candidates="+result.candidates().stream().map(x->x.steps().toString()).toList()+" encounteredMissing="+result.missingConditions();
 }
}
