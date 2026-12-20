package skylyn.minecraft.core;
import java.util.*;
public final class MaterialDemandBoardSmoke {
 public static void main(String[] args){
   var board=new MaterialDemandBoard();var m=UUID.randomUUID();var requester=UUID.randomUUID();var donor=UUID.randomUUID();var store=UUID.randomUUID();
   var n=new MaterialDemandBoard.Need(m,requester,store,"iron","minerals",3,10,210);
   assert board.request(n)&&!board.request(n);
   assert board.match(requester,store,"iron","minerals",11,x->true).isEmpty();
   assert board.match(donor,UUID.randomUUID(),"iron","minerals",11,x->true).isEmpty();
   assert board.match(donor,store,"coal","minerals",11,x->true).isEmpty();
   assert board.match(donor,store,"iron","minerals",11,x->true).orElseThrow().equals(n);
   assert board.deposited(m,donor,store,"iron","minerals",2,1,12,x->true)==0;
   assert board.deposited(m,donor,store,"iron","minerals",2,2,12,x->true)==2;
   assert board.match(donor,store,"iron","minerals",13,x->true).orElseThrow().quantity()==1;
   assert board.deposited(m,donor,store,"iron","minerals",2,2,14,x->true)==1;
   assert !board.waiting(m,15,x->true)&&!board.request(n);
   board.close(m);assert board.request(n);
   assert board.active(211,x->true).isEmpty();
   board.close(m);assert board.request(n);
   assert board.active(15,x->false).isEmpty();
   board.close(m);assert board.request(n);
   assert board.active(9,x->true).isEmpty();
   System.out.println("PASS: exact item/store, requester isolation, deposit debit/credit, partial quantity, mission closure and expiry");
 }
}
