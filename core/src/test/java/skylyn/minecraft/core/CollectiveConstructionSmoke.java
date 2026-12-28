package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class CollectiveConstructionSmoke {
 static UUID id(){return UUID.randomUUID();}
 public static void main(String[] args){
   var board=new MaterialDemandBoard();var m=id();var requester=id();var donor=id();var store=id();
   var n=new MaterialDemandBoard.Need(m,requester,store,"stone","minerals",4,10,210);
   assert board.request(n);
   var effect=id();
   assert board.received(m,requester,effect,store,"stone",2,2,11,x->true)==0;
   assert board.deposited(m,donor,store,"stone","minerals",2,2,12,x->true)==2;
   assert board.received(m,donor,effect,store,"stone",2,2,13,x->true)==0;
   assert board.received(m,requester,effect,id(),"stone",2,2,13,x->true)==0;
   assert board.received(m,requester,effect,store,"stone",2,1,13,x->true)==0;
   assert board.received(m,requester,effect,store,"stone",2,2,13,x->true)==2;
   assert board.deposited(m,donor,store,"stone","minerals",2,2,14,x->true)==2;
   assert !board.canRequest(m);
   assert board.received(m,requester,effect,store,"stone",2,2,15,x->true)==0;
   assert board.received(m,requester,id(),store,"stone",2,2,15,x->true)==2;
   assert board.canRequest(m);
   for(int round=2;round<=4;round++){
     var next=new MaterialDemandBoard.Need(m,requester,store,"wood","materials",1,20+round,210);
     assert board.request(next);
     assert board.deposited(m,donor,store,"wood","materials",1,1,30,x->true)==1;
     assert board.received(m,requester,id(),store,"wood",1,1,31,x->true)==1;
   }
   assert !board.canRequest(m);
   board.close(m);assert board.canRequest(m);
   var project=new EngineeringProject(List.of(
     new EngineeringProject.Work(new Cell(0,64,0),"air","stone","stone"),
     new EngineeringProject.Work(new Cell(1,64,0),"air","stone","stone"),
     new EngineeringProject.Work(new Cell(2,64,0),"air","wood","wood")));
   assert project.batchQuantity(4)==3&&project.materialTarget("stone",4)==2;
   assert !project.observed(project.id(),new Cell(0,64,0),"air","stone",0);
   assert project.observed(project.id(),new Cell(0,64,0),"air","stone",1);
   assert project.batchQuantity(4)==2&&project.materialTarget("stone",4)==1;
   assert project.block(project.id(),new Cell(1,64,0),EngineeringProject.State.UNCONFIRMED);
   assert project.materialTarget("stone",4)==0&&project.batchQuantity(4)==1;
   assert project.observed(project.id(),new Cell(2,64,0),"air","wood",1);
   assert project.terminal()&&!project.accepted()&&project.batchQuantity(4)==0;
   System.out.println("PASS: actual matching receipts, deduplication, bounded successive demands, exact construction material and remaining work");
 }
}
