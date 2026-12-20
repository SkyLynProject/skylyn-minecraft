package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

public final class ReturnJourneySmoke {
 public static void main(String[] args){
   var anchor=new Cell(0,64,0);var start=new Cell(1,59,0);
   var a=start.offset(1,0,0);var b=a.offset(1,-1,0);var c=b.offset(1,1,0);
   assert ReturnJourney.needed(anchor,start)&&!ReturnJourney.needed(anchor,anchor.offset(0,-3,0));
   var r=new ReturnJourney(anchor,start);assert !r.arrived(start);
   assert !r.begin(start,a,p->false)&&!r.begin(start,c,p->true);
   assert r.begin(start,a,p->true)&&!r.begin(start,b,p->true);
   assert !r.observe(b,true)&&!r.observe(a,false)&&r.observe(a,true);
   assert !r.begin(start,b,p->true)&&!r.begin(a,start,p->true);
   assert r.begin(a,b,p->true)&&r.observe(b,true); // route may initially descend
   assert r.begin(b,c,p->true)&&r.observe(c,true);
   assert r.arrived(anchor.offset(10,-1,10))&&!r.arrived(anchor.offset(13,0,0));
   var trail=new TravelMemory<Cell>(64,4);
   trail.traveled(start,a,20);trail.traveled(a,b,21);trail.traveled(b,c,22);
   assert trail.route(start,c::equals,p->true,25,16).equals(List.of(a,b,c));
   assert trail.route(start,c::equals,p->true,19,16).isEmpty();
   trail.failed(a,b,26);assert trail.route(start,c::equals,p->true,27,16).isEmpty();
   assert trail.route(start,c::equals,p->!p.equals(b),300,16).isEmpty();
   var longJourney=new ReturnJourney(anchor,start);var from=start;
   for(int i=0;i<ReturnJourney.MAX_LEGS;i++){var next=from.offset(1,0,0);assert longJourney.begin(from,next,p->true)&&longJourney.observe(next,true);from=next;}
   assert !longJourney.begin(from,from.offset(1,0,0),p->true);
   System.out.println("PASS: bounded return legs, real endpoint, scope, failed history and non-monotonic ascent");
 }
}
