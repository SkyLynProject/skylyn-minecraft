package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
import static skylyn.minecraft.core.LocalTargetClaims.Kind.*;
public final class LocalTargetClaimsSmoke {
 public static void main(String[] args){
  var c=new LocalTargetClaims();var a=UUID.randomUUID();var b=UUID.randomUUID();var t=UUID.randomUUID();var u=UUID.randomUUID();
  var root=new Cell(0,64,0);var top=root.offset(0,4,0);var distant=root.offset(8,0,0);
  assert c.claim(a,t,TREE,Set.of(root),0);
  assert !c.claim(b,u,TREE,Set.of(top),1);
  assert c.claim(b,u,TREE,Set.of(distant),1);
  assert !c.extend(a,t,distant,1);
  assert c.extend(a,t,top,1)&&c.owns(a,t,top);
  assert !c.owns(a,u,top);
  c.release(a);assert c.claim(a,t,SURVEY,Set.of(root),2);
  c.release(b);assert !c.claim(b,u,SURVEY,Set.of(root.offset(3,0,3)),2);
  assert c.claim(b,u,SURVEY,Set.of(distant),2);
  c.release(a);c.release(b);
  c.failed(root,10);assert !c.retryResource(root,11)&&c.retryResource(root,310);
  assert !c.claim(a,t,TREE,Set.of(root),11);
  assert c.claim(a,t,TREE,Set.of(root),310);
  var connected=LocalTargetClaims.tree(root,Set.of(root,root.offset(0,1,0),root.offset(1,2,0),distant));
  assert connected.size()==3&&!connected.contains(distant);
  System.out.println("PASS: separate actors, connected tree footprint, target admission/release, survey separation and cooldown");
 }
}
