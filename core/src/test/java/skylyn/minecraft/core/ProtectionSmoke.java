package skylyn.minecraft.core;
public class ProtectionSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var l=new ProtectionLedger(2);
  var a=new ProtectionLedger.Cell("a",1,2,3);var b=new ProtectionLedger.Cell("b",1,2,3);
  check(!l.protectedAt(a));l.touch(a);check(l.protectedAt(a));check(!l.protectedAt(b));
  l.touch(a);check(l.snapshot().size()==1);l.touch(b);check(!l.saturated());
  l.touch(new ProtectionLedger.Cell("a",2,2,3));check(l.saturated());check(l.protectedAt(new ProtectionLedger.Cell("c",0,0,0)));
  var m=new ProtectionLedger(2);m.failClosed();check(m.protectedAt(a));
  System.out.println("ProtectionSmoke OK");
 }
}
