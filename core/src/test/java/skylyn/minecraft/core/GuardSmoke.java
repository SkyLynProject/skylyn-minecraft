package skylyn.minecraft.core;
import static skylyn.minecraft.core.GuardPolicy.*;
public class GuardSmoke {
 static void check(State expected,State actual){if(expected!=actual)throw new AssertionError(actual);}
 public static void main(String[] args){
  check(State.UNAUTHORIZED,assess(false,true,false,1,0,false));
  check(State.UNAVAILABLE,assess(true,false,false,0,0,false));
  check(State.SUSPENDED,assess(true,true,true,1,1,true));
  check(State.WATCHING,assess(true,true,false,0,0,false));
  check(State.ALERT,assess(true,true,false,1,0,false));
  check(State.ALERT,assess(true,true,false,0,1,false));
  check(State.UNKNOWN,assess(true,true,false,0,0,true));
  check(State.UNKNOWN,assess(true,true,false,-1,0,false));
  System.out.println("GuardSmoke OK (8 checks)");
 }
}
