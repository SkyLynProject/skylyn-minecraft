package skylyn.minecraft.core;
import static skylyn.minecraft.core.SurvivalPolicy.*;
public class SurvivalSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
 check(choose(true,true,false,true,10,true,0,false)==Action.WAIT);
 check(choose(false,true,true,true,10,true,0,false)==Action.RETREAT);
 check(choose(false,true,false,true,10,true,0,false)==Action.FIGHT);
 check(choose(false,false,false,false,14,true,0,false)==Action.EAT);
 check(choose(false,false,false,false,14,false,0,false)==Action.FOOD);
 check(choose(false,false,false,false,20,false,0,false)==Action.WOOD);
 check(choose(false,false,false,false,20,false,1,false)==Action.PRODUCE);
 check(eat(18,5)==20);check(eat(0,5)==5);
 System.out.println("SurvivalSmoke OK (9 checks)");
 }
}
