package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
/** L2 bounded excavation intent. Future cells are proposals, not observed geology. */
public final class MineSitePlan {
 private final UUID id=UUID.randomUUID();
 private final Cell entrance;private List<Cell> cells;private final boolean descending;private int progress,removed;private boolean blocked,sealed;
 private final Set<Cell> abandoned=new HashSet<>();private int replans;
 public MineSitePlan(Cell entrance,int dx,int dz){this(entrance,dx,dz,false);}
 public MineSitePlan(Cell entrance,int dx,int dz,boolean descending){
   if(Math.abs(dx)+Math.abs(dz)!=1)throw new IllegalArgumentException();
   this.entrance=Objects.requireNonNull(entrance);this.descending=descending;
   cells=EngineeringTemplates.mineCells(entrance,dx,dz,descending);
 }
 /** A bounded extension preserves the entire audited return route and the same project identity.
  * The caller must validate the proposed next section; this method grants no world authority. */
 public static final int MAX_SECTIONS=9;
 public List<Cell> extension(int dx,int dz){
   if(sealed||!terminal()||Math.abs(dx)+Math.abs(dz)!=1||completedStands().size()-1>=MAX_SECTIONS
       ||blocked&&(replans>=3||completedStands().size()<2))return List.of();
   var from=service();int dy=descending?-1:0;
   var next=from.offset(dx,dy,dz);
   var proposal=new ArrayList<Cell>();
   if(descending)proposal.add(next.offset(0,2,0));
   proposal.add(next.offset(0,1,0));proposal.add(next);
   if(proposal.stream().anyMatch(c->reserves(c)||cells.contains(c)||abandoned.contains(c)))return List.of();
   return List.copyOf(proposal);
 }
 public boolean extend(UUID project,int dx,int dz,List<Cell> verifiedProposal){
   if(!id.equals(project))return false;
   var proposed=extension(dx,dz);
   if(proposed.isEmpty()||!proposed.equals(verifiedProposal))return false;
   int prefix=(completedStands().size()-1)*(descending?3:2);
   if(blocked){
     // Preserve actual removal count as historical evidence, but never count
     // the unfinished column as usable return geometry. Retire the old intent.
     abandoned.addAll(cells.subList(prefix,cells.size()));replans++;progress=prefix;blocked=false;
   }
   var all=new ArrayList<>(cells.subList(0,prefix));all.addAll(proposed);cells=List.copyOf(all);return true;
 }
 /** A bounded return-to-service opportunity, not a route or permission grant.
  * A completed/blocked shaft may still have an unused geometric extension. */
 public static final long CONTINUATION_TICKS=1200;
 public boolean continuationPending(long now,long terminalAt){
   return terminal()&&terminalAt>=0&&now>=terminalAt&&now-terminalAt<CONTINUATION_TICKS
       &&completedStands().size()>=2
       &&(!extension(1,0).isEmpty()||!extension(-1,0).isEmpty()||!extension(0,1).isEmpty()||!extension(0,-1).isEmpty());
 }
 public boolean serviceMatches(UUID project,Cell destination,long now,long terminalAt){
   return id.equals(project)&&service().equals(destination)&&(!terminal()||continuationPending(now,terminalAt));
 }
 public boolean descending(){return descending;}
 public int removed(){return removed;}
 public Cell sectionStand(){int stride=descending?3:2;return cells.get(Math.min(cells.size()-1,(progress/stride+1)*stride-1));}
 public UUID id(){return id;} public Cell entrance(){return entrance;}
 public List<Cell> cells(){return cells;}public int progress(){return progress;}
 public boolean terminal(){return blocked||progress==cells.size();}
 public Optional<Cell> next(){return terminal()?Optional.empty():Optional.of(cells.get(progress));}
 public List<Cell> completedStands(){
   int stride=descending?3:2;var result=new ArrayList<Cell>();result.add(entrance);
   for(int i=stride-1;i<progress;i+=stride)result.add(cells.get(i));
   return List.copyOf(result);
 }
 public Cell service(){int stride=descending?3:2;return progress<stride?entrance:cells.get((progress/stride)*stride-1);}
 public boolean observed(UUID project,Cell cell,boolean removed){if(!id.equals(project)||!removed||!next().filter(cell::equals).isPresent())return false;progress++;this.removed++;return true;}
 /** The next planned cell is actually observed air. Not a removal receipt. */
 public boolean observedAir(UUID project,Cell cell,boolean visibleAir){
   if(!id.equals(project)||!visibleAir||!next().filter(cell::equals).isPresent())return false;
   progress++;return true;
 }
 public boolean ownsIncompleteColumn(Cell cell){
   return next().filter(cell::equals).isPresent()&&cells.contains(cell.offset(0,1,0))&&
     completedStands().stream().noneMatch(c->c.offset(0,-1,0).equals(cell));
 }
 /** Active unbuilt intent and actual completed return geometry differ.
  * A stopped project must not fence untouched mineral sources forever. */
 public boolean reserves(Cell cell){
   return !terminal()&&cells.contains(cell)
     ||EngineeringKnowledge.returnClearance(completedStands()).contains(cell)
     ||completedStands().stream().anyMatch(p->p.offset(0,-1,0).equals(cell));
 }
 /** Ordered completed stands are L2 geometry, never navigation permission. */
 public int serviceDistance(Cell at){var stands=completedStands();int i=stands.indexOf(at);return i<0?-1:stands.size()-1-i;}
 public Optional<Cell> nextServiceStand(Cell at){var stands=completedStands();int i=stands.indexOf(at);return i<0||i+1>=stands.size()?Optional.empty():Optional.of(stands.get(i+1));}
 public Optional<Cell> nextReturnStand(Cell at){var stands=completedStands();int i=stands.indexOf(at);return i<=0?Optional.empty():Optional.of(stands.get(i-1));}
 /** A completed reverse sequence from native confirmed edges is historical
  * traversal evidence only; it is never a permission or resource receipt. */
 public boolean returnTraversed(List<Cell> observed){
   var stands=completedStands();int n=stands.size();
   if(n<2||observed.size()<n)return false;
   int offset=observed.size()-n;
   for(int i=0;i<n;i++)if(!stands.get(n-1-i).equals(observed.get(offset+i)))return false;
   return true;
 }
 public boolean completed(){return !blocked&&progress==cells.size();}
 public void block(){blocked=true;}
 /** Unknown native effects must not reopen this project. */
 public void seal(){blocked=true;sealed=true;}
}
