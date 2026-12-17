package skylyn.minecraft.core;
public class AidCommitmentSmoke{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var a=new AidCommitment();check(!a.submit(false,true));check(!a.submit(true,false));check(a.submit(true,true));check(!a.submit(true,true));check(a.finish(true,false));check(a.state()==AidCommitment.State.OBSERVED);check(!a.submit(true,true));check(!a.finish(false,true));
  var b=new AidCommitment();check(b.submit(true,true));check(b.finish(false,false));check(b.state()==AidCommitment.State.UNCONFIRMED);check(!b.submit(true,true));
  var c=new AidCommitment();check(c.submit(true,true));check(c.finish(false,true));check(c.state()==AidCommitment.State.REJECTED);
 }
}
