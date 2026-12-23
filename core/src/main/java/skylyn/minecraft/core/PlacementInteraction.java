package skylyn.minecraft.core;

import java.util.*;

/** First versioned Host slice. No native types, no task creation or strategy.
 * The calling owner supplies live authority; this gate is single-threaded and
 * does not treat an admission or native return as proof of a world effect. */
public final class PlacementInteraction {
 public static final String VERSION="0.2.0";
 public static final String MECHANISM="place.single_block";
 public record Profile(String contractVersion,String adapterVersion,String host,String rules,Set<String> mechanisms,Set<String> supportedItems,Set<String> supportedBlocks){
   public Profile {Objects.requireNonNull(contractVersion);Objects.requireNonNull(adapterVersion);Objects.requireNonNull(host);Objects.requireNonNull(rules);mechanisms=Set.copyOf(mechanisms);supportedItems=Set.copyOf(supportedItems);supportedBlocks=Set.copyOf(supportedBlocks);}
 }
 public record Scope(UUID session,String world,UUID actor,UUID generation,UUID authorityEpoch,Optional<UUID> sponsor,UUID organizationTask,UUID mission,UUID intent,UUID lease){
   public Scope {Objects.requireNonNull(session);Objects.requireNonNull(world);Objects.requireNonNull(actor);Objects.requireNonNull(generation);Objects.requireNonNull(authorityEpoch);Objects.requireNonNull(sponsor);Objects.requireNonNull(organizationTask);Objects.requireNonNull(mission);Objects.requireNonNull(intent);Objects.requireNonNull(lease);}
 }
 public record Site(String world,int x,int y,int z){public Site{Objects.requireNonNull(world);}}
 public record Observation(Scope scope,Site site,String block,String item,int available,long tick){
   public Observation{Objects.requireNonNull(scope);Objects.requireNonNull(site);Objects.requireNonNull(block);Objects.requireNonNull(item);if(available<0||tick<0||!scope.world().equals(site.world()))throw new IllegalArgumentException("invalid observation");}
 }
 public record Proposal(UUID operation,String version,String rules,Observation before,String resultBlock){
   public Proposal{Objects.requireNonNull(operation);Objects.requireNonNull(version);Objects.requireNonNull(rules);Objects.requireNonNull(before);Objects.requireNonNull(resultBlock);}
 }
 public enum Admission { NOT_ADMITTED, ADMITTED }
 public enum NativeStatus { NOT_SUBMITTED, REJECTED, APPLIED, UNKNOWN }
 public enum Effect { NOT_OBSERVED, NO_CHANGE, CONFIRMED, UNKNOWN }
 public enum Attribution { NONE, EXACT_OPERATION, UNKNOWN }
 public record NativeResult(NativeStatus status,String reason){
   public NativeResult{Objects.requireNonNull(status);Objects.requireNonNull(reason);}
 }
 public record Receipt(UUID operation,Admission admission,NativeStatus nativeStatus,Effect effect,Attribution attribution,
                       Optional<Observation> after,String reason){
   public Receipt{Objects.requireNonNull(after);Objects.requireNonNull(reason);}
   public boolean confirmed(){return effect==Effect.CONFIRMED&&attribution==Attribution.EXACT_OPERATION;}
 }
 public interface Port {
   Profile profile();
   Optional<Scope> current();
   Optional<Observation> observe();
   /** No mutation. Return a denial reason, or empty for admissible. */
   Optional<String> deny(Proposal p);
   /** Must recheck current authorization and host state at mutation and inside reentrant callbacks. */
   NativeResult place(Proposal p);
   /** Restricted reconciliation of the already attempted effect, not a new planning observation. */
   Optional<Observation> observeEffect();
 }
 private final Thread owner=Thread.currentThread();
 private final Set<UUID> submitted=new HashSet<>();
 private final Set<Site> uncertainSites=new HashSet<>();
 private boolean inFlight;
 private final int capacity;
 public PlacementInteraction(int capacity){if(capacity<1)throw new IllegalArgumentException();this.capacity=capacity;}
 public boolean fenced(Site site){checkThread();return uncertainSites.contains(site);}
 public boolean reconcileAbsent(Site site,boolean explicit,boolean actualAir){
   checkThread();return !inFlight&&explicit&&actualAir&&uncertainSites.remove(site);
 }
 private void checkThread(){if(Thread.currentThread()!=owner)throw new IllegalStateException("host owner thread required");}
 private static Receipt denied(Proposal p,String reason){return new Receipt(p.operation(),Admission.NOT_ADMITTED,NativeStatus.NOT_SUBMITTED,Effect.NOT_OBSERVED,Attribution.NONE,Optional.empty(),reason);}
 public Receipt execute(Proposal p,Port port){
   checkThread();
   if(inFlight)return denied(p,"REENTRANT_OPERATION");
   if(!p.operation().equals(p.before().scope().lease()))return denied(p,"OPERATION_LEASE_MISMATCH");
   var scope=p.before().scope();
   if(new HashSet<>(List.of(scope.organizationTask(),scope.mission(),scope.intent(),scope.lease())).size()!=4)return denied(p,"CONFLATED_TASK_REFERENCES");
   if(submitted.contains(p.operation()))return denied(p,"DUPLICATE_OPERATION");
   if(uncertainSites.contains(p.before().site()))return denied(p,"UNCERTAIN_SITE_REQUIRES_RECONCILIATION");
   if(submitted.size()>=capacity)return denied(p,"OPERATION_JOURNAL_CAPACITY");
   inFlight=true;
   try{
     try{
       var profile=port.profile();
       if(!VERSION.equals(p.version())||!VERSION.equals(profile.contractVersion())||!p.rules().equals(profile.rules())||!profile.mechanisms().contains(MECHANISM)||!profile.supportedItems().contains(p.before().item())||!profile.supportedBlocks().contains(p.resultBlock()))return denied(p,"UNSUPPORTED_PROFILE");
       if(!port.current().filter(p.before().scope()::equals).isPresent())return denied(p,"STALE_AUTHORITY");
       if(!port.observe().filter(p.before()::equals).isPresent())return denied(p,"STALE_OBSERVATION");
       if(p.before().available()<1||!p.before().block().equals("minecraft:air"))return denied(p,"PRECONDITION");
       var denial=port.deny(p);if(denial.isPresent())return denied(p,denial.get());
       if(!port.current().filter(p.before().scope()::equals).isPresent())return denied(p,"STALE_AUTHORITY");
     }catch(RuntimeException ex){return denied(p,"ADMISSION_ERROR_"+ex.getClass().getSimpleName());}
     submitted.add(p.operation());
     NativeResult nativeResult;
     try{nativeResult=Objects.requireNonNull(port.place(p));}catch(RuntimeException ex){nativeResult=new NativeResult(NativeStatus.UNKNOWN,"NATIVE_ERROR_"+ex.getClass().getSimpleName());}
     Optional<Observation> after;
     try{after=port.observeEffect();}catch(RuntimeException ex){after=Optional.empty();}
     var b=p.before();
     boolean same=after.filter(a->a.scope().equals(b.scope())&&a.site().equals(b.site())&&a.item().equals(b.item())&&a.tick()>=b.tick()).isPresent();
     if(same&&nativeResult.status()==NativeStatus.APPLIED&&after.get().block().equals(p.resultBlock())&&after.get().available()==b.available()-1)
       return new Receipt(p.operation(),Admission.ADMITTED,nativeResult.status(),Effect.CONFIRMED,Attribution.EXACT_OPERATION,after,nativeResult.reason());
     if(same&&(nativeResult.status()==NativeStatus.REJECTED||nativeResult.status()==NativeStatus.NOT_SUBMITTED)&&after.get().block().equals(b.block())&&after.get().available()==b.available())
       return new Receipt(p.operation(),Admission.ADMITTED,nativeResult.status(),Effect.NO_CHANGE,Attribution.NONE,after,nativeResult.reason());
     uncertainSites.add(b.site());
     return new Receipt(p.operation(),Admission.ADMITTED,nativeResult.status(),Effect.UNKNOWN,Attribution.UNKNOWN,after,nativeResult.reason());
   }finally{inFlight=false;}
 }
}
