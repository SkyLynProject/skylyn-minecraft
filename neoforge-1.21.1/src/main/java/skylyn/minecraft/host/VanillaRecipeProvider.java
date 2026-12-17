package skylyn.minecraft.host;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.*;
import net.minecraft.core.registries.BuiltInRegistries;
import skylyn.minecraft.core.RuleCatalog;
/** Capture on server thread only; analysis consumes detached values.
 * Conservative subset: ordinary shaped/shapeless recipes with plain item ingredients.
 */
final class VanillaRecipeProvider {
 static RuleCatalog capture(MinecraftServer server,String revision){
   var result=new ArrayList<RuleCatalog.Recipe>();
   for(var holder:server.getRecipeManager().getRecipes()){
     var recipe=holder.value();
     if(!(recipe instanceof ShapedRecipe)&&!(recipe instanceof ShapelessRecipe))continue;
     // Exclude subclasses with potentially overridden semantics.
     if(recipe.getClass()!=ShapedRecipe.class&&recipe.getClass()!=ShapelessRecipe.class)continue;
     var inputs=new ArrayList<RuleCatalog.Ingredient>();
     boolean supported=true;
     for(var ingredient:recipe.getIngredients()){
       if(ingredient.isEmpty())continue;
       var keys=new HashSet<String>();
       for(var stack:ingredient.getItems()){
         if(!stack.getComponentsPatch().isEmpty()){supported=false;break;}
         keys.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
       }
       if(keys.isEmpty()){supported=false;break;}
       inputs.add(new RuleCatalog.Ingredient(keys,1));
     }
     var output=recipe.getResultItem(server.registryAccess());
     if(!supported||inputs.isEmpty()||output.isEmpty()||!output.getComponentsPatch().isEmpty())continue;
     // All recipes conservatively require a crafting table; no assumption of 2x2 fit.
     result.add(new RuleCatalog.Recipe(holder.id().toString(),inputs,BuiltInRegistries.ITEM.getKey(output.getItem()).toString(),output.getCount(),"minecraft:crafting_table"));
   }
   return new RuleCatalog(revision,result);
 }
}
