package skylyn.minecraft.core;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.util.zip.CRC32;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class EngineeringLifecycleSmoke{
 static byte[] legacy3(OrganizationArchive.Entry e)throws Exception{
   byte[] b=OrganizationArchive.encode(List.of(e));
   byte[] data=Arrays.copyOf(b,b.length-8-8);data[7]=3;
   var crc=new CRC32();crc.update(data);var out=new ByteArrayOutputStream();out.write(data);
   try(var d=new DataOutputStream(out)){d.writeLong(crc.getValue());}return out.toByteArray();
 }
 public static void main(String[] args)throws Exception{
   var actor=UUID.randomUUID();var peer=UUID.randomUUID();var p=new Cell(0,64,0);var q=p.offset(1,0,0);
   var exp=new WorkExperience();var key=new WorkExperience.Key("resource-trip:SUPPLY:minerals:1","resource",p,q);
   var task=UUID.randomUUID();
   assert exp.observeCurrent(task,actor,key,100,30,false);
   assert !exp.observeCurrent(task,actor,key,101,30,false);
   assert exp.observeCurrent(UUID.randomUUID(),peer,key,110,20,true);
   var sample=exp.current(key,110).orElseThrow();assert sample.attempts()==2&&sample.successes()==1&&sample.totalTicks()==50;
   assert exp.current(key,99).isEmpty()&&exp.current(key,1311).isEmpty();
   var a=new WorkDirector.Offer(WorkDirector.Kind.SCOUT,"a",10,1,true,true);
   var b=new WorkDirector.Offer(WorkDirector.Kind.SCOUT,"b",9,1,true,true);
   assert WorkDirector.choose(List.of(a,b),Set.of()).orElseThrow().offer().equals(a);
   var ranked=ActionEconomics.rank(a,Optional.of(sample));assert ranked.measured()&&ranked.modifier()>=.5&&ranked.modifier()<1;
   assert WorkDirector.choose(List.of(a,b),Set.of(),o->o.equals(a)?ranked.score():ActionEconomics.rank(b,Optional.empty()).score()).orElseThrow().offer().equals(b);
   assert WorkDirector.choose(List.of(a),Set.of("SCOUT:a"),o->100).isEmpty();
   assert WorkDirector.choose(List.of(new WorkDirector.Offer(WorkDirector.Kind.SCOUT,"bad",20,0,true,false)),Set.of(),o->100).isEmpty();
   var costs=new ActionEconomics.ProjectCosts();var project=UUID.randomUUID();
   assert costs.cost(project).isEmpty();
   assert costs.observe(project,task,30,false)&&!costs.observe(project,task,30,false);
   assert costs.observe(project,UUID.randomUUID(),40,true);
   assert costs.cost(project).orElseThrow().equals(new ActionEconomics.ProjectCosts.Cost(70,2,1));
   var investment=new ActionEconomics.Investment(100,20,4,3,15);
   assert investment.net()==60&&investment.breakEvenUses().orElseThrow()==8;
   assert new ActionEconomics.Investment(100,0,4,2,0).breakEvenUses().isEmpty();
   assert ActionEconomics.servicePriority(10,6)>ActionEconomics.servicePriority(0,1);
   var assets=new EngineeringAssets();var id=UUID.randomUUID();
   var spec=new EngineeringAssets.CellSpec(p,EngineeringAssets.Requirement.BLOCK,"minecraft:cobblestone");
   var asset=new EngineeringAssets.Asset(id,EngineeringAssets.Kind.ROAD,p,100,true,List.of(spec));
   assets.record(asset);assert assets.audit(asset,100).unknown()==1;
   assert assets.roadUse(p,actor,100).isEmpty();
   assert !assets.observe(id,spec,true,99);
   assert assets.observe(id,spec,true,110)&&assets.intact(EngineeringAssets.Kind.ROAD,p,110);
   assert assets.roadUse(p,actor,111).orElseThrow().equals(id);
   assert assets.roadUse(p,actor,112).isEmpty();assert assets.roadUse(p,peer,113).isPresent();
   assert assets.usage(id).distinctActors()==2&&assets.usage(id).transitions()==3;
   assert assets.observe(id,spec,false,120)&&assets.maintenance(asset,120).equals(List.of(spec));
   assert assets.roadUse(p,actor,120).isEmpty();
   assert assets.audit(asset,721).unknown()==1;
   var archiveKey=new OrganizationArchive.Key(UUID.randomUUID(),actor,"minecraft:overworld",DelegationProfile.FULL,new WorldMemory.Pos(0,64,0),24);
   var entry=new OrganizationArchive.Entry(archiveKey,130,List.of(),Map.of(),List.of(),List.of(),ObservedWorldMap.Snapshot.empty(),List.of(),assets.snapshot(),exp.snapshot());
   var dir=Files.createTempDirectory("ar4-assets");var file=dir.resolve("org.bin");
   try{
     OrganizationArchive.save(file,List.of(entry));var restored=OrganizationArchive.load(file).get(0);assert entry.equals(restored);
     var after=new EngineeringAssets();after.restoreHistory(restored.engineering());assert after.audit(asset,130).unknown()==1&&after.usage(id).transitions()==0;
     assert after.maintenance(asset,130).isEmpty()&&after.roadUse(p,actor,130).isEmpty();
     var history=new WorkExperience();history.restoreHistory(restored.experience());
     assert history.current(key,130).isEmpty();
     assert history.observeCurrent(UUID.randomUUID(),peer,key,131,40,true);
     assert history.current(key,131).orElseThrow().attempts()==1;
     var empty=new OrganizationArchive.Entry(archiveKey,130,List.of(),Map.of(),List.of(),List.of());
     assert OrganizationArchive.decode(legacy3(empty)).get(0).engineering().isEmpty();
     var foreign=new EngineeringAssets.Asset(UUID.randomUUID(),EngineeringAssets.Kind.ROAD,new Cell(1000,64,0),100,true,List.of(spec));
     try{new OrganizationArchive.Entry(archiveKey,130,List.of(),Map.of(),List.of(),List.of(),ObservedWorldMap.Snapshot.empty(),List.of(),List.of(foreign),List.of());throw new AssertionError("foreign");}catch(IllegalArgumentException expected){}
     byte[] corrupt=Files.readAllBytes(file);corrupt[25]^=1;
     try{OrganizationArchive.decode(corrupt);throw new AssertionError("CRC");}catch(IOException expected){}
   }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
   assert WorkExperience.movementOutcome(false,false,"EXPEDITION_BLOCKED_RETRY_LIMIT").orElseThrow()==false;
   assert WorkExperience.movementOutcome(false,false,"EXPEDITION_INSUFFICIENT_EVIDENCE").isEmpty();
   assert WorkExperience.movementOutcome(false,false,"AID_AUTHORITY_LOST").isEmpty();
   assert WorkExperience.movementOutcome(true,true,"DISTRICT_APPROACH").orElseThrow();
   assert WorkExperience.movementOutcome(true,false,"DISTRICT_APPROACH").isEmpty();
   assert !exp.observeCurrent(UUID.randomUUID(),peer,key,109,10,true);
   assert exp.current(key,110).orElseThrow().attempts()==2;
   var overlap=new EngineeringAssets();overlap.record(asset);
   var second=new EngineeringAssets.Asset(UUID.randomUUID(),EngineeringAssets.Kind.ROAD,p,101,true,List.of(spec));
   overlap.record(second);
   assert overlap.observe(asset.id(),spec,true,110);
   assert overlap.observe(second.id(),spec,false,120);
   assert overlap.changed(EngineeringAssets.Kind.ROAD,p,120)&&!overlap.intact(EngineeringAssets.Kind.ROAD,p,120);
   assert overlap.roadUse(p,actor,120).isEmpty();
   assert overlap.observe(second.id(),spec,true,121)&&overlap.intact(EngineeringAssets.Kind.ROAD,p,121);
   var duplicateAssets=new EngineeringAssets();
   try{duplicateAssets.restoreHistory(List.of(asset,asset));throw new AssertionError("duplicate");}catch(IllegalArgumentException expected){}
   assert duplicateAssets.snapshot().isEmpty();
   var duplicateExperience=new WorkExperience();
   try{duplicateExperience.restoreHistory(List.of(sample,sample));throw new AssertionError("duplicate");}catch(IllegalArgumentException expected){}
   assert duplicateExperience.snapshot().isEmpty();
   System.out.println("PASS: scoped economic ranking, measured use, fresh/historic isolation, engineering lifecycle and schema 4, native outcome and overlap regressions");
 }
}
