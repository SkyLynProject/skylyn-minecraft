package skylyn.minecraft.core;
import java.util.*;
public final class EquipmentAdvisorSmoke {
 static EquipmentAdvisor.Weapon w(int slot,String item,int remaining,int max){return new EquipmentAdvisor.Weapon(slot,"minecraft:"+item,remaining,max);}
 public static void main(String[] args){
  var wood=w(0,"wooden_sword",59,59);
  var stone=w(1,"stone_sword",40,131);
  var iron=w(2,"iron_sword",20,250);
  var worn=w(3,"diamond_sword",2,1561);
  assert EquipmentAdvisor.choose(List.of(wood,stone,iron,worn)).orElseThrow().equals(iron);
  assert EquipmentAdvisor.choose(List.of(worn,stone)).orElseThrow().equals(stone);
  assert EquipmentAdvisor.choose(List.of(worn)).orElseThrow().equals(worn);
  assert EquipmentAdvisor.choose(List.of(w(0,"wooden_sword",0,59),w(1,"unknown_sword",10,20))).isEmpty();
  assert EquipmentAdvisor.choose(List.of(w(-1,"stone_sword",40,131),stone)).orElseThrow().slot()==-1;
  assert !EquipmentAdvisor.ready(7)&&EquipmentAdvisor.ready(8);
  assert EquipmentAdvisor.coverage(16,0,false).shields()==0;
  assert EquipmentAdvisor.coverage(16,0,true).shields()==2;
  assert EquipmentAdvisor.coverage(16,2,true).chestArmor()==3;
  assert EquipmentAdvisor.defenseSlot(1,2,16);
  assert !EquipmentAdvisor.defenseSlot(2,2,16);
  assert !EquipmentAdvisor.defenseSlot(0,4,16);
  assert !EquipmentAdvisor.defenseSlot(1,1,1);
  assert EquipmentAdvisor.defenseSlot(0,0,1);
  System.out.println("PASS: melee quality and durability, bounded protection coverage, defense concurrency");
 }
}
