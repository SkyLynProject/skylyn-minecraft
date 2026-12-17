package skylyn.minecraft.core;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
/** Bounded versioned checkpoint; caller performs IO off the game thread. */
public final class CommitmentStore {
 private static final int MAX=16*1024*1024, COUNT=100000, MAGIC=0x534C3537;
 private static void uuid(DataOutputStream o,UUID u)throws IOException{o.writeLong(u.getMostSignificantBits());o.writeLong(u.getLeastSignificantBits());}
 private static UUID uuid(DataInputStream i)throws IOException{return new UUID(i.readLong(),i.readLong());}
 private static int count(DataInputStream i)throws IOException{int n=i.readInt();if(n<0||n>COUNT)throw new IOException("count");return n;}
 private static void size(DataOutputStream o,int n)throws IOException{if(n>COUNT)throw new IOException("count");o.writeInt(n);}
 private static void strings(DataOutputStream o,Set<String> s)throws IOException{size(o,s.size());for(var v:new TreeSet<>(s))o.writeUTF(v);}
 private static Set<String> strings(DataInputStream i)throws IOException{var s=new HashSet<String>();for(int n=count(i);n>0;n--)if(!s.add(i.readUTF()))throw new IOException("duplicate");return s;}
 private static void ids(DataOutputStream o,Set<UUID> s)throws IOException{size(o,s.size());for(var v:new TreeSet<>(s))uuid(o,v);}
 private static Set<UUID> ids(DataInputStream i)throws IOException{var s=new HashSet<UUID>();for(int n=count(i);n>0;n--)if(!s.add(uuid(i)))throw new IOException("duplicate");return s;}
 private static void decision(DataOutputStream o,StrategicDecision d)throws IOException{
  uuid(o,d.id());o.writeLong(d.version());var s=d.scope();o.writeUTF(s.rules());o.writeUTF(s.world());uuid(o,s.observer());o.writeLong(s.authorityEpoch());
  o.writeUTF(d.purpose());o.writeUTF(d.object());size(o,d.desiredStock().size());for(var e:d.desiredStock().entrySet()){o.writeUTF(e.getKey());o.writeInt(e.getValue());}
  strings(o,d.desiredConditions());o.writeUTF(d.direction());strings(o,d.alternatives());
  size(o,d.fixed().size());for(var e:d.fixed().entrySet()){o.writeUTF(e.getKey());o.writeUTF(e.getValue());}
  size(o,d.delegated().size());for(var e:d.delegated().entrySet()){o.writeUTF(e.getKey());strings(o,e.getValue());}
  o.writeInt(d.priority());size(o,d.limits().size());for(var e:d.limits().entrySet()){o.writeUTF(e.getKey().name());o.writeDouble(e.getValue());}
  o.writeLong(d.expires());o.writeUTF(d.acceptance().name());
 }
 private static <K,V> void put(Map<K,V> m,K k,V v)throws IOException{if(m.putIfAbsent(k,v)!=null)throw new IOException("duplicate key");}
 private static StrategicDecision decision(DataInputStream i)throws IOException{
  var id=uuid(i);long v=i.readLong();var scope=new Knowledge.Scope(i.readUTF(),i.readUTF(),uuid(i),i.readLong());String purpose=i.readUTF(),object=i.readUTF();
  var stock=new HashMap<String,Integer>();for(int n=count(i);n>0;n--)put(stock,i.readUTF(),i.readInt());
  var conditions=strings(i);String direction=i.readUTF();var alternatives=strings(i);
  var fixed=new HashMap<String,String>();for(int n=count(i);n>0;n--)put(fixed,i.readUTF(),i.readUTF());
  var delegated=new HashMap<String,Set<String>>();for(int n=count(i);n>0;n--)put(delegated,i.readUTF(),strings(i));
  int priority=i.readInt();var limits=new EnumMap<CandidateAdvisor.Metric,Double>(CandidateAdvisor.Metric.class);for(int n=count(i);n>0;n--)put(limits,CandidateAdvisor.Metric.valueOf(i.readUTF()),i.readDouble());
  return new StrategicDecision(id,v,scope,purpose,object,stock,conditions,direction,alternatives,fixed,delegated,priority,limits,i.readLong(),StrategicDecision.Acceptance.valueOf(i.readUTF()));
 }
 public static void save(Path path,CommitmentLedger.Checkpoint cp)throws IOException{
  var bytes=new ByteArrayOutputStream();
  try(var o=new DataOutputStream(bytes)){
   o.writeInt(MAGIC);o.writeInt(1);size(o,cp.tasks().size());
   for(var t:cp.tasks()){uuid(o,t.id());decision(o,t.decision());strings(o,t.claims());ids(o,t.actors());o.writeUTF(t.status().name());o.writeLong(t.generation());size(o,t.progress().size());for(var e:t.progress().entrySet()){o.writeUTF(e.getKey());o.writeLong(e.getValue());}o.writeUTF(t.reason());if(bytes.size()>MAX)throw new IOException("size");}
   ids(o,cp.effects());
  }
  byte[] data=bytes.toByteArray();if(data.length>MAX)throw new IOException("size");var crc=new CRC32();crc.update(data);
  Path target=path.toAbsolutePath();Path tmp=Files.createTempFile(target.getParent(),"skylyn-", ".tmp");
  try{try(var file=new FileOutputStream(tmp.toFile());var o=new DataOutputStream(file)){o.write(data);o.writeLong(crc.getValue());o.flush();file.getFD().sync();}
   Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
  }finally{Files.deleteIfExists(tmp);}
 }
 public static CommitmentLedger.Checkpoint load(Path path)throws IOException{
  try(var in=Files.newInputStream(path)){
   byte[] all=in.readNBytes(MAX+9);if(all.length<16||all.length>MAX+8)throw new IOException("size");
   var crc=new CRC32();crc.update(all,0,all.length-8);
   if(new DataInputStream(new ByteArrayInputStream(all,all.length-8,8)).readLong()!=crc.getValue())throw new IOException("checksum");
   try(var i=new DataInputStream(new ByteArrayInputStream(all,0,all.length-8))){
    if(i.readInt()!=MAGIC||i.readInt()!=1)throw new IOException("format");
    var tasks=new ArrayList<CommitmentLedger.Task>();var seen=new HashSet<UUID>();
    for(int n=count(i);n>0;n--){var id=uuid(i);if(!seen.add(id))throw new IOException("duplicate task");var d=decision(i);var claims=strings(i);var actors=ids(i);var status=CommitmentLedger.Status.valueOf(i.readUTF());long gen=i.readLong();var progress=new HashMap<String,Long>();for(int k=count(i);k>0;k--)put(progress,i.readUTF(),i.readLong());tasks.add(new CommitmentLedger.Task(id,d,claims,actors,status,gen,progress,i.readUTF()));}
    var effects=ids(i);if(i.read()!=-1)throw new IOException("trailing bytes");return new CommitmentLedger.Checkpoint(tasks,effects);
   }catch(IllegalArgumentException e){throw new IOException("invalid checkpoint",e);}
  }
 }
}
