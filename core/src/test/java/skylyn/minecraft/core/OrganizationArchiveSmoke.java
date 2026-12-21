package skylyn.minecraft.core;
import java.util.*;
import java.nio.file.*;
public final class OrganizationArchiveSmoke {
 static UUID id(){return UUID.randomUUID();}
 public static void main(String[] args)throws Exception{
   var group=id();var sponsor=id();var actor=id();var mission=id();
   var origin=new WorldMemory.Pos(0,64,0);String world="minecraft:overworld";
   var identity=new RecoveryRecord.Identity(actor,sponsor,group,world,DelegationProfile.FULL,origin,origin,64);
   assert identity.contains(new WorldMemory.Pos(63,64,0));
   assert !identity.contains(new WorldMemory.Pos(65,64,0));
   assert !identity.admits(actor,sponsor,world,origin,false,true);
   assert !identity.sameGroup(new RecoveryRecord.Identity(actor,sponsor,group,world,DelegationProfile.FULL,origin,origin));
   var org=new FacilityCommitment();var site=new PlacementInteraction.Site(world,4,64,0);
   var task=org.ensure("table","minecraft:crafting_table",site).orElseThrow();
   assert org.attach("table",actor,mission).isPresent();
   var stock=new WarehouseLedger();var store=id();String item="minecraft:oak_planks";
   var d=stock.request(task.id(),store,item,4,100,700).orElseThrow();
   assert stock.attach(task.id(),actor,mission,100);
   stock.observe(store,Map.of(item,2),101);
   assert stock.deposit(d.id(),id(),id(),2,2,101,60)==2;
   var claim=stock.reserveFor(store,item,actor,mission,1,101,200,60).orElseThrow();
   var key=OrganizationArchive.Key.from(identity);
   var entry=new OrganizationArchive.Entry(key,101,org.snapshot(),org.currentIds(),stock.dependencies());
   Path dir=Files.createTempDirectory("skylyn-org-smoke"),path=dir.resolve("archive.bin");
   try{
     OrganizationArchive.save(path,List.of(entry));
     var saved=OrganizationArchive.load(path).get(0);
     assert saved.key().equals(key)&&saved.tick()==101;
     var restored=FacilityCommitment.restore(saved.tasks(),saved.current());
     assert restored.current("table").orElseThrow().id().equals(task.id());
     assert restored.current("table").orElseThrow().state()==FacilityCommitment.State.UNCERTAIN;
     assert !restored.owns(task.id(),actor,mission,site);
     assert restored.attach("table",actor,id()).isEmpty();
     assert !restored.resolveAbsent("table",site,false,true);
     assert !restored.resolveAbsent("table",site,true,false);
     assert restored.resolveAbsent("table",site,true,true);
     var next=restored.ensure("table","minecraft:crafting_table",site).orElseThrow();
     assert !next.id().equals(task.id())&&restored.snapshot().size()==2;
     var newStock=new WarehouseLedger();newStock.restoreHistory(saved.dependencies());
     assert !newStock.current(claim,102)&&newStock.dependency(task.id(),102).isEmpty();
     assert newStock.dependencies().get(0).state().equals("RECOVERY_REVIEW");
     assert newStock.available(store,item,102,60)==0;
     newStock.observe(store,Map.of(item,1),103);assert newStock.available(store,item,103,60)==1;
     assert newStock.dependencies().get(0).deposited()==2;
     assert org.detach(task.id(),mission,"clean shutdown");
     stock.detach(mission);stock.releaseAllForDormancy();
     assert stock.available(store,item,103,60)==2;
     var paused=FacilityCommitment.restore(org.snapshot(),org.currentIds());
     assert paused.available("table")&&!paused.owns(task.id(),actor,mission,site);
     UUID newMission=id();assert paused.attach("table",actor,newMission).orElseThrow().id().equals(task.id());
     assert !paused.owns(task.id(),actor,mission,site);
     byte[] corrupt=Files.readAllBytes(path);corrupt[12]^=1;Files.write(path,corrupt);
     boolean failed=false;try{OrganizationArchive.load(path);}catch(java.io.IOException ex){failed=true;}
     assert failed&&Arrays.equals(corrupt,Files.readAllBytes(path));
     boolean duplicate=false;try{OrganizationArchive.encode(List.of(entry,entry));}catch(java.io.IOException ex){duplicate=true;}assert duplicate;
   }finally{Files.deleteIfExists(path);Files.deleteIfExists(dir);}
   System.out.println("PASS: radius, actual disk roundtrip, detached task and dependency history, uncertain isolation, explicit reconciliation, fresh attachment, corruption");
 }
}
