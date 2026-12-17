package skylyn.minecraft.core;
import java.util.*;
/** Rule evidence, not authorization or execution capability. */
public record RuleCatalog(String revision,List<Recipe> recipes) {
 public record Ingredient(Set<String> alternatives,int count){
   public Ingredient{alternatives=Set.copyOf(alternatives);if(alternatives.isEmpty()||count<1)throw new IllegalArgumentException();}
 }
 public record Recipe(String id,List<Ingredient> inputs,String output,int count,String station){
   public Recipe{Objects.requireNonNull(id);Objects.requireNonNull(output);Objects.requireNonNull(station);inputs=List.copyOf(inputs);if(count<1||inputs.isEmpty())throw new IllegalArgumentException();}
 }
 public RuleCatalog{Objects.requireNonNull(revision);recipes=List.copyOf(recipes);var ids=new HashSet<String>();for(var recipe:recipes)if(!ids.add(recipe.id()))throw new IllegalArgumentException("duplicate recipe");}
 public interface Provider {RuleCatalog capture();}
}
