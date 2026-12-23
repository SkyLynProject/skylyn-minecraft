package skylyn.minecraft.core;

import java.util.*;
import static skylyn.minecraft.core.PlacementInteraction.*;

public final class PlacementInteractionSmoke {
 static final String TABLE="minecraft:crafting_table", AIR="minecraft:air", RULES="test-rules";
 static final UUID ACTOR=UUID.randomUUID(),SESSION=UUID.randomUUID();
 static Scope scope(){return new Scope(SESSION,"test-world",ACTOR,UUID.randomUUID(),UUID.randomUUID(),Optional.of(UUID.randomUUID()),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());}
 static final class Mock implements Port {
   Scope live=scope(),issued=live;
   Site site=new Site("test-world",4,64,0);
   String block=AIR,denial=null,version=VERSION,rules=RULES;
   int stock=1,calls=0;
   long tick=10;
   boolean missingObservation,missingEffect,throwNative,changeAuthorityAtDeny,mutateOnReject,skipApply;
   NativeStatus next=NativeStatus.APPLIED;
   Runnable during=()->{},afterApply=()->{};
   public Profile profile(){return new Profile(version,"mock","test",rules,Set.of(MECHANISM),Set.of(TABLE),Set.of(TABLE));}
   public Optional<Scope> current(){return Optional.ofNullable(live);}
   Observation read(){return new Observation(issued,site,block,TABLE,stock,tick);}
   public Optional<Observation> observe(){return missingObservation?Optional.empty():Optional.of(read());}
   public Optional<String> deny(Proposal p){if(changeAuthorityAtDeny)live=scope();return Optional.ofNullable(denial);}
   public NativeResult place(Proposal p){
     calls++;during.run();
     if(!Objects.equals(live,issued))return new NativeResult(NativeStatus.REJECTED,"mock_revoked_before_commit");
     if(throwNative)throw new IllegalStateException("injected");
     if(next==NativeStatus.APPLIED&&!skipApply){block=TABLE;stock--;afterApply.run();}
     if(mutateOnReject)block=TABLE;
     return new NativeResult(next,"mock_"+next);
   }
   public Optional<Observation> observeEffect(){return missingEffect?Optional.empty():Optional.of(read());}
   Proposal proposal(){return new Proposal(issued.lease(),VERSION,RULES,read(),TABLE);}
 }
 static void noSubmit(PlacementInteraction gate,Mock m,Proposal p,String why){
   var r=gate.execute(p,m);assert r.admission()==Admission.NOT_ADMITTED:r;assert r.reason().equals(why):r;assert m.calls==0;
 }
 public static void main(String[] args){
   var gate=new PlacementInteraction(16);var m=new Mock();var p=m.proposal();
   var ok=gate.execute(p,m);
   assert ok.confirmed()&&ok.nativeStatus()==NativeStatus.APPLIED&&ok.after().orElseThrow().available()==0;
   assert gate.execute(p,m).reason().equals("DUPLICATE_OPERATION")&&m.calls==1;
   var stale=new Mock();var old=stale.proposal();stale.live=scope();noSubmit(gate,stale,old,"STALE_AUTHORITY");
   var revoke=new Mock();var old2=revoke.proposal();revoke.live=null;noSubmit(gate,revoke,old2,"STALE_AUTHORITY");
   var changed=new Mock();var before=changed.proposal();changed.stock=0;noSubmit(gate,changed,before,"STALE_OBSERVATION");
   var external=new Mock();var prior=external.proposal();external.block=TABLE;noSubmit(gate,external,prior,"STALE_OBSERVATION");
   var denied=new Mock();denied.denial="PROTECTED";noSubmit(gate,denied,denied.proposal(),"PROTECTED");
   var mismatch=new Mock();mismatch.version="2";noSubmit(gate,mismatch,mismatch.proposal(),"UNSUPPORTED_PROFILE");
   var rule=new Mock();rule.rules="new";noSubmit(gate,rule,rule.proposal(),"UNSUPPORTED_PROFILE");
   var missing=new Mock();missing.missingObservation=true;noSubmit(gate,missing,missing.proposal(),"STALE_OBSERVATION");
   var recheck=new Mock();recheck.changeAuthorityAtDeny=true;noSubmit(gate,recheck,recheck.proposal(),"STALE_AUTHORITY");
   var cancel=new Mock();cancel.next=NativeStatus.REJECTED;
   var rejection=gate.execute(cancel.proposal(),cancel);
   assert rejection.admission()==Admission.ADMITTED&&rejection.effect()==Effect.NO_CHANGE&&!rejection.confirmed()&&cancel.stock==1&&cancel.block.equals(AIR);
   var callback=new Mock();callback.during=()->callback.live=null;
   assert gate.execute(callback.proposal(),callback).effect()==Effect.NO_CHANGE;
   var acceptedThenRevoked=new Mock();acceptedThenRevoked.afterApply=()->acceptedThenRevoked.live=null;
   assert gate.execute(acceptedThenRevoked.proposal(),acceptedThenRevoked).confirmed(); // actual prior effect, NOT new organizational authority
   var unknown=new Mock();unknown.throwNative=true;
   assert gate.execute(unknown.proposal(),unknown).effect()==Effect.UNKNOWN&&gate.fenced(unknown.site);
   var other=new Mock();noSubmit(gate,other,other.proposal(),"UNCERTAIN_SITE_REQUIRES_RECONCILIATION");
   var falseSuccess=new Mock();falseSuccess.next=NativeStatus.REJECTED;falseSuccess.mutateOnReject=true;
   var freshGate=new PlacementInteraction(3);
   assert freshGate.execute(falseSuccess.proposal(),falseSuccess).effect()==Effect.UNKNOWN;
   var unsupported=new Mock();var req=unsupported.proposal();noSubmit(new PlacementInteraction(2),unsupported,new Proposal(req.operation(),VERSION,RULES,req.before(),"minecraft:chest"),"UNSUPPORTED_PROFILE");
   var absentChange=new Mock();absentChange.skipApply=true;
   assert new PlacementInteraction(2).execute(absentChange.proposal(),absentChange).effect()==Effect.UNKNOWN;
   var absent=new Mock();absent.missingEffect=true;
   assert new PlacementInteraction(3).execute(absent.proposal(),absent).effect()==Effect.UNKNOWN;
   var reentrant=new Mock();var nested=new Mock();var g2=new PlacementInteraction(2);
   reentrant.during=()->noSubmit(g2,nested,nested.proposal(),"REENTRANT_OPERATION");
   assert g2.execute(reentrant.proposal(),reentrant).confirmed();
   var small=new PlacementInteraction(1);var first=new Mock();assert small.execute(first.proposal(),first).confirmed();
   var second=new Mock();noSubmit(small,second,second.proposal(),"OPERATION_JOURNAL_CAPACITY");
   System.out.println("PASS: version/scope, stale state, no-submit, native rejection, effect proof, unknown quarantine, duplicate and reentrant gates");
 }
}
