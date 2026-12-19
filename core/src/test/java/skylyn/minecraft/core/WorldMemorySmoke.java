package skylyn.minecraft.core;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import static skylyn.minecraft.core.WorldMemory.*;
public class WorldMemorySmoke {
 private static Hint hint(Kind k,Pos p,String d,long now){return new Hint(k,p,d,now);}
 private static void rejects(byte[] bytes){
  try{WorldMemory.decode(bytes);throw new AssertionError("accepted invalid checkpoint");}catch(IOException expected){}
 }
 public static void main(String[] args)throws Exception{
  var id=UUID.randomUUID();var pos=new Pos(0,64,0);var key=new Key(id,"minecraft:overworld",pos);
  var archive=new WorldMemory();var j=archive.journal(key);
  var ore=new Pos(2,63,3);var water=new Pos(5,63,5);var facility=new Pos(3,64,0);
  assert j.remember(hint(Kind.RESOURCE,ore,"minecraft:raw_iron",100));
  assert j.remember(hint(Kind.WATER,water,"minecraft:water",100));
  assert j.remember(hint(Kind.FACILITY,facility,"minerals",100));
  assert j.remember(hint(Kind.FARM,new Pos(4,64,5),"PLANTED",100));
  assert !j.remember(hint(Kind.RESOURCE,ore,"minecraft:diamond",99));
  assert !j.remember(hint(Kind.RESOURCE,new Pos(100,64,0),"minecraft:coal",100));
  var bytes=WorldMemory.encode(archive.snapshot());
  var restored=WorldMemory.decode(bytes);
  var loaded=restored.journal(key);
  assert loaded.size()==4&&loaded.at(Kind.RESOURCE,ore,101).orElseThrow().observedAt()==100;
  assert loaded.nearby(Kind.RESOURCE,pos,10,101,4).get(0).pos().equals(ore);
  assert loaded.nearby(Kind.WATER,pos,2,101,4).isEmpty();
  assert restored.journal(new Key(UUID.randomUUID(),"minecraft:overworld",pos)).size()==0;
  assert restored.journal(new Key(id,"minecraft:the_nether",pos)).size()==0;
  assert restored.journal(new Key(id,"minecraft:overworld",new Pos(1,64,0))).size()==0;
  assert loaded.at(Kind.RESOURCE,ore,99).isEmpty()&&loaded.at(Kind.RESOURCE,ore,100+MAX_AGE+1).isEmpty();
  assert loaded.prune(99)==4&&loaded.remember(hint(Kind.RESOURCE,ore,"minecraft:coal",99));
  loaded.forget(Kind.RESOURCE,ore);assert loaded.at(Kind.RESOURCE,ore,99).isEmpty();
  // Independent caps: exploration cannot evict facility or resource hints from its journal.
  j.remember(hint(Kind.RESOURCE,ore,"minecraft:raw_iron",100));
  for(int i=0;i<200;i++)j.remember(hint(Kind.VISIT,new Pos(i%64,64,i/64),"walked",101+i));
  assert j.snapshot().stream().filter(h->h.kind()==Kind.VISIT).count()==MAX_PER_KIND;
  assert j.at(Kind.RESOURCE,ore,500).isPresent()&&j.at(Kind.FACILITY,facility,500).isPresent();
  for(int i=0;i<20;i++)archive.journal(new Key(UUID.randomUUID(),"minecraft:overworld",pos));
  assert archive.groups()==MAX_GROUPS;
  var bad=bytes.clone();bad[10]^=1;rejects(bad);rejects(Arrays.copyOf(bytes,bytes.length-1));
  rejects(new byte[MAX_FILE+1]);
  Path dir=Files.createTempDirectory("skylyn-memory-test");Path file=dir.resolve("memory.bin");
  try{
   var prior=WorldMemory.decode(bytes);WorldMemory.save(file,prior.snapshot());
   assert WorldMemory.load(file).journal(key).size()==4;
   var stable=Files.readAllBytes(file);
   try{WorldMemory.save(file,Collections.nCopies(MAX_GROUPS+1,prior.snapshot().get(0)));throw new AssertionError("invalid save");}catch(IOException expected){}
   assert Arrays.equals(stable,Files.readAllBytes(file));
   prior.journal(key).forget(Kind.RESOURCE,ore);WorldMemory.save(file,prior.snapshot());
   assert WorldMemory.load(file).journal(key).size()==3;
   assert Files.list(dir).count()==1;
  }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
  System.out.println("WorldMemorySmoke OK");
 }
}
