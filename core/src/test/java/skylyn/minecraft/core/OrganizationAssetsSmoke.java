package skylyn.minecraft.core;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import java.util.zip.CRC32;
import static skylyn.minecraft.core.OrganizationKnowledge.*;
public final class OrganizationAssetsSmoke {
 static UUID id(){return UUID.randomUUID();}
 static byte[] legacy(OrganizationArchive.Key k)throws IOException{
   var b=new ByteArrayOutputStream();var o=new DataOutputStream(b);
   o.writeInt(0x534C4F41);o.writeInt(1);o.writeInt(1);
   for(var u:List.of(k.group(),k.sponsor())){o.writeLong(u.getMostSignificantBits());o.writeLong(u.getLeastSignificantBits());}
   o.writeUTF(k.dimension());o.writeUTF(k.profile().name());
   o.writeInt(k.anchor().x());o.writeInt(k.anchor().y());o.writeInt(k.anchor().z());o.writeInt(k.radius());o.writeLong(100);
   o.writeInt(0);o.writeInt(0);o.writeInt(0);o.flush();
   var crc=new CRC32();crc.update(b.toByteArray());o.writeLong(crc.getValue());o.close();return b.toByteArray();
 }
 static Assets snap(UUID actor,UUID gen,long at,List<Slot> slots,UUID mission,Withdrawal claim){
   return new Assets(actor,gen,at,slots,Set.of("basic_pick"),mission,null,claim);
 }
 public static void main(String[] args)throws Exception{
   var knowledge=new OrganizationKnowledge();var a=id();var b=id();var ag=id();var bg=id();var m=id();
   var wood=new Slot("inventory:0","minecraft:oak_log",12,0,0,Detail.PLAIN,"");
   var pick=new Slot("equipment:MAINHAND","minecraft:wooden_pickaxe",1,17,59,Detail.ENCODED,"{id:\"minecraft:wooden_pickaxe\",components:{damage:17}}");
   var named=new Slot("inventory:1","minecraft:oak_log",2,0,0,Detail.ENCODED,"{components:{custom_name:\"sample\"}}");
   var large=new Slot("inventory:2","minecraft:written_book",1,0,0,Detail.OMITTED,"a".repeat(64));
   var failed=new Slot("inventory:3","minecraft:diamond_sword",1,3,1561,Detail.UNAVAILABLE,"");
   var claim=new Withdrawal(id(),id(),"minecraft:oak_planks",4,200);
   var record=snap(b,bg,100,List.of(wood,pick,named,large,failed),m,claim);
   assert knowledge.activate(a,ag)&&knowledge.activate(b,bg);
   assert knowledge.observe(record);
   assert record.holdings().get("minecraft:oak_log")==14&&record.holdings().get("minecraft:wooden_pickaxe")==1;
   assert record.inventoryPlain("minecraft:oak_log")==12;
   assert !knowledge.publish(new Member(b,bg,100,Map.of("minecraft:oak_log",13)));
   assert !knowledge.publish(new Member(b,bg,100,Map.of("minecraft:wooden_pickaxe",1)));
   assert knowledge.publish(new Member(b,bg,100,Map.of("minecraft:oak_log",4)));
   assert knowledge.query(a,"minecraft:oak_log",110,60,x->true).get(0).transferable().get("minecraft:oak_log")==4;
   assert knowledge.view(id(),110,60,true,x->true).isEmpty();
   assert knowledge.view(a,110,60,true,x->false).isEmpty();
   assert knowledge.observe(snap(b,bg,120,record.slots(),m,claim));
   var unchanged=knowledge.view(a,120,60,false,x->true).get(0);
   assert unchanged.assets().at()==120&&unchanged.transferableAt()==100;
   assert knowledge.view(a,161,60,false,x->true).get(0).transferable().isEmpty();
   assert knowledge.view(a,181,60,true,x->true).get(0).freshness()==Freshness.STALE;
   assert knowledge.observe(snap(b,bg,125,List.of(pick),m,null));
   assert knowledge.query(a,"minecraft:oak_log",125,60,x->true).isEmpty();
   assert !knowledge.observe(record);
   knowledge.invalidateObservation(b,bg);
   assert knowledge.view(a,125,60,true,x->true).get(0).freshness()==Freshness.STALE;
   assert knowledge.observe(snap(b,bg,126,record.slots(),m,claim));
   knowledge.remove(b,bg);
   assert knowledge.view(a,126,60,false,x->true).isEmpty();
   assert knowledge.view(a,126,60,true,x->true).get(0).freshness()==Freshness.HISTORICAL;
   assert !knowledge.observe(snap(b,bg,127,record.slots(),m,claim));
   var key=new OrganizationArchive.Key(id(),id(),"minecraft:overworld",DelegationProfile.FULL,new WorldMemory.Pos(0,64,0),24);
   var entry=new OrganizationArchive.Entry(key,130,List.of(),Map.of(),List.of(),knowledge.history());
   var dir=Files.createTempDirectory("oa-assets-");var path=dir.resolve("skylyn-organization.bin");
   try{
     OrganizationArchive.save(path,List.of(entry));
     var loaded=OrganizationArchive.load(path).get(0);
     assert loaded.equals(entry)&&loaded.assets().get(0).withdrawal().equals(claim);
     assert OrganizationArchive.decode(legacy(key)).get(0).assets().isEmpty();
     var restored=new OrganizationKnowledge();restored.restoreHistory(loaded.assets());assert restored.activate(a,ag);
     assert restored.view(a,130,60,false,x->true).isEmpty();
     assert restored.view(a,130,60,true,x->true).get(0).freshness()==Freshness.HISTORICAL;
     var newGeneration=id();assert restored.activate(b,newGeneration);
     assert !restored.observe(snap(b,bg,131,record.slots(),m,claim));
     assert restored.observe(snap(b,newGeneration,131,List.of(),null,null));
     assert restored.view(a,131,60,false,x->true).get(0).assets().holdings().isEmpty();
     assert restored.query(a,"minecraft:oak_log",131,60,x->true).isEmpty();
     byte[] corrupt=Files.readAllBytes(path);corrupt[20]^=1;
     try{OrganizationArchive.decode(corrupt);throw new AssertionError("corruption accepted");}catch(IOException expected){}
     assert OrganizationArchive.load(path).get(0).equals(entry);
     try{new OrganizationArchive.Entry(key,100,List.of(),Map.of(),List.of(),knowledge.history());throw new AssertionError("future observation");}catch(IllegalArgumentException expected){}
   }finally{Files.deleteIfExists(path);Files.deleteIfExists(dir);}
   var bounded=new OrganizationKnowledge();var historical=new ArrayList<Assets>();
   for(int i=0;i<MAX_MEMBERS;i++)historical.add(snap(id(),id(),i,List.of(),null,null));
   bounded.restoreHistory(historical);
   assert bounded.activate(historical.get(0).actor(),id());
   var newActor=id();var newGen=id();assert bounded.activate(newActor,newGen);
   assert bounded.historyEvictions()==1;
   assert bounded.observe(snap(newActor,newGen,200,List.of(),null,null));
   assert bounded.history().size()==MAX_MEMBERS&&bounded.history().stream().anyMatch(x->x.actor().equals(historical.get(0).actor()));
   System.out.println("PASS: full asset slots, components/durability, current/stale/history, separate estimates, generation isolation, v1 migration, v2 disk roundtrip and inactive eviction");
 }
}
