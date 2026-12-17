package skylyn.minecraft.core;
import java.util.UUID;
public class OutcomeSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var m=new OutcomeMailbox(1);var a=UUID.randomUUID();var b=UUID.randomUUID();
  check(m.reserve(a));check(!m.reserve(b));check(!m.publish(b,"WRONG"));check(m.consume(a).isEmpty());
  check(m.publish(a,"ARRIVAL"));check(!m.publish(a,"WRONG"));check(!m.reserve(b));
  check(m.consume(a).orElseThrow().equals("ARRIVAL"));check(m.consume(a).isEmpty());
  check(m.reserve(b));m.release(b);check(!m.publish(b,"LATE"));check(m.reserve(a));
  System.out.println("OutcomeSmoke OK (12 checks)");
 }
}
