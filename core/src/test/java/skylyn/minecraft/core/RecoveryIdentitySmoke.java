package skylyn.minecraft.core;
import java.util.*;
import static skylyn.minecraft.core.RecoveryRecord.*;
public class RecoveryIdentitySmoke {
 public static void main(String[] args){
  UUID a=UUID.randomUUID(),owner=UUID.randomUUID(),group=UUID.randomUUID(),token=UUID.randomUUID();
  var home=new WorldMemory.Pos(10,64,10);var anchor=new WorldMemory.Pos(9,64,9);String dim="minecraft:overworld";
  var identity=new Identity(a,owner,group,dim,DelegationProfile.PRODUCTION,home,anchor);
  assert identity.admits(a,owner,dim,home,true,true);
  assert !identity.admits(a,owner,dim,home,false,true); // persisted identity never activates itself
  assert !identity.admits(a,owner,dim,home,true,false);
  assert !identity.admits(UUID.randomUUID(),owner,dim,home,true,true);
  assert !identity.admits(a,UUID.randomUUID(),dim,home,true,true);
  assert !identity.admits(a,owner,"minecraft:the_nether",home,true,true);
  assert identity.contains(new WorldMemory.Pos(34,-32,34));
  assert !identity.contains(new WorldMemory.Pos(35,64,10));
  assert !identity.contains(new WorldMemory.Pos(10,77,10));
  assert !identity.contains(new WorldMemory.Pos(10,-33,10));
  assert !identity.contains(new WorldMemory.Pos(Integer.MIN_VALUE,64,10));
  var peer=new Identity(UUID.randomUUID(),owner,group,dim,DelegationProfile.PRODUCTION,new WorldMemory.Pos(11,64,10),anchor);
  assert identity.sameGroup(peer);
  assert !identity.sameGroup(new Identity(peer.actor(),owner,group,dim,DelegationProfile.FULL,home,anchor));
  assert !identity.sameGroup(new Identity(peer.actor(),owner,group,dim,DelegationProfile.PRODUCTION,home,home));
  var chest=new WorldMemory.Pos(12,64,10);
  var marker=new Facility(group,owner,token,dim,chest,"minerals#2");
  assert marker.matches(identity,dim,chest);
  assert !marker.matches(identity,dim,new WorldMemory.Pos(13,64,10));
  assert !marker.matches(identity,"minecraft:the_nether",chest);
  assert !marker.matches(new Identity(a,owner,UUID.randomUUID(),dim,DelegationProfile.PRODUCTION,home,anchor),dim,chest);
  try{new Facility(group,owner,token,dim,chest,"minerals#99");throw new AssertionError("invalid role");}catch(IllegalArgumentException expected){}
  var c=new Checkpoint("mission","haul","RELAY_TRANSIT","minecraft:raw_iron",9,4,CargoState.IN_TRANSIT,null,20);
  assert review(c,9)==Disposition.COUNT_MATCH;
  assert review(c,5)==Disposition.COUNT_CHANGED;
  assert review(new Checkpoint("mission","haul","START","minecraft:raw_iron",5,0,CargoState.RESERVED,null,20),5)==Disposition.NO_CARGO;
  assert review(new Checkpoint("mission","haul","START","minecraft:raw_iron",5,0,CargoState.UNKNOWN,null,20),5)==Disposition.UNKNOWN;
  System.out.println("RecoveryIdentitySmoke OK");
 }
}
