package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecipeNeedAdvisor.*;
/** Ranking of already validated L0 alternatives, not plan execution or authorization. */
public final class ProductionContinuity {
 private ProductionContinuity(){}
 public static Advice prefer(Advice a,Advice b){
  if(a.status()!=b.status())return a.status()==Status.FOUND?a:b;
  // An immediately executable craft/heat step uses stock already in hand.
  // Compare only alternatives for the same delegated goal after native revalidation.
  boolean x=a.first().map(s->s.mode()!=Mode.ACQUIRE).orElse(false);
  boolean y=b.first().map(s->s.mode()!=Mode.ACQUIRE).orElse(false);
  if(x!=y)return x?a:b;
  return a.steps().size()<=b.steps().size()?a:b;
 }
}
