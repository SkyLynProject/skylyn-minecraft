package skylyn.minecraft.core;
public class AcquisitionSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
   check(AcquisitionRules.matches("minecraft:raw_iron","minecraft:deepslate_iron_ore"));
   check(AcquisitionRules.matches("minecraft:cobblestone","minecraft:stone"));
   check(!AcquisitionRules.matches("minecraft:coal","minecraft:iron_ore"));
   check(!AcquisitionRules.supported("minecraft:diamond"));
   var f=new GatherFlow(64,0);
   for(int i=0;i<11;i++){long t=i*1100;check(f.advance(f.revision(),GatherFlow.Phase.MINE,t));check(f.advance(f.revision(),GatherFlow.Phase.PICKUP,t));check(f.advance(f.revision(),GatherFlow.Phase.FIND,t));}
   f.checkTimeout(12001);check(f.phase()==GatherFlow.Phase.BLOCKED);
   System.out.println("PASS: resource mapping, unsupported resource rejection, total objective timeout");
 }
}
