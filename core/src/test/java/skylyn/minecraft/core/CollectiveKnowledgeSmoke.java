package skylyn.minecraft.core;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.util.zip.CRC32;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class CollectiveKnowledgeSmoke {
 static byte[] legacyV2(OrganizationArchive.Entry e)throws Exception{
   byte[] b=OrganizationArchive.encode(List.of(e)); // empty map/routes/engineering/experience => six zero counts
   byte[] data=Arrays.copyOf(b,b.length-8-24);data[7]=2;
   var crc=new CRC32();crc.update(data);
   var out=new ByteArrayOutputStream();out.write(data);
   try(var d=new DataOutputStream(out)){d.writeLong(crc.getValue());}return out.toByteArray();
 }
 public static void main(String[] args)throws Exception{
   var observer=UUID.randomUUID();var consumer=UUID.randomUUID();var p=new Cell(0,64,0);var q=p.offset(1,0,0);
   var map=new ObservedWorldMap(64);
   assert map.observe(p,"minecraft:stone",observer,100);
   assert !map.observe(p,"minecraft:stone",consumer,101)&&map.peerReobservations()==1;
   map.stand(q,102,true);map.surveyed(q,103);
   assert map.recentlySurveyed(q,104,2400)&&!map.recentlySurveyed(q,2503,2400);
   var route=new TravelMemory<Cell>(64,4);route.traveled(p,q,102);
   var key=new OrganizationArchive.Key(UUID.randomUUID(),observer,"minecraft:overworld",DelegationProfile.FULL,new WorldMemory.Pos(0,64,0),24);
   var entry=new OrganizationArchive.Entry(key,110,List.of(),Map.of(),List.of(),List.of(),map.snapshot(),route.snapshot(512));
   var dir=Files.createTempDirectory("ar4-map-test");var file=dir.resolve("organization.bin");
   try{
     OrganizationArchive.save(file,List.of(entry));var restored=OrganizationArchive.load(file).get(0);assert entry.equals(restored);
     var next=new ObservedWorldMap(64);next.restoreHistory(restored.map());
     assert next.size()==0&&next.fact(p).isEmpty()&&next.historicalFact(p).isPresent();
     assert next.stands(110,x->true).isEmpty()&&next.historicalStands(110).contains(q);
     assert next.recentlySurveyed(q,110,2400);
     assert !next.observeDetailed(p,"minecraft:air",observer,111).newDiscoveredSector();
     assert next.historicalFact(p).isEmpty()&&next.fact(p).orElseThrow().block().equals("minecraft:air");
     var hints=new TravelMemory<Cell>(64,4);hints.restoreHints(restored.routes());
     assert hints.route(p,q::equals,x->true,110,8).equals(List.of(q));
     assert hints.route(p,q::equals,x->!x.equals(q),110,8).isEmpty();
     assert hints.route(p,q::equals,x->true,30000,8).isEmpty();
     var empty=new OrganizationArchive.Entry(key,110,List.of(),Map.of(),List.of(),List.of());
     assert OrganizationArchive.decode(legacyV2(empty)).get(0).map().facts().isEmpty();
     try{new OrganizationArchive.Entry(key,99,List.of(),Map.of(),List.of(),List.of(),map.snapshot(),List.of());throw new AssertionError("future observation");}catch(IllegalArgumentException expected){}
     var far=new ObservedWorldMap(64);far.observe(new Cell(1000,64,0),"minecraft:stone",observer,100);
     try{new OrganizationArchive.Entry(key,110,List.of(),Map.of(),List.of(),List.of(),far.snapshot(),List.of());throw new AssertionError("foreign scope");}catch(IllegalArgumentException expected){}
     byte[] corrupt=Files.readAllBytes(file);corrupt[25]^=1;
     try{OrganizationArchive.decode(corrupt);throw new AssertionError("bad CRC");}catch(IOException expected){}
   }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
   assert CollectiveServiceAdvisor.surveyLimit(16,true,false,0)==4;
   assert CollectiveServiceAdvisor.surveyLimit(16,false,false,1600)==0;
   assert CollectiveServiceAdvisor.surveyLimit(16,true,true,0)==16;
   assert !CollectiveServiceAdvisor.maySurvey(4,4)&&CollectiveServiceAdvisor.maySurvey(3,4);
   assert CollectiveServiceAdvisor.toolDeficit(8,4,2)==2;
   assert CollectiveServiceAdvisor.productionTarget(1,2,0)==3;
   assert CollectiveServiceAdvisor.productionTarget(3,2,0)==3;
   assert CollectiveServiceAdvisor.productionTarget(1,2,2)==1;
   System.out.println("PASS: durable map/route evidence, historic/live isolation, v2 compatibility, bounded survey and basic tool demand");
 }
}
