package skylyn.minecraft.core;

import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.util.zip.CRC32;

/** Durable historical hints only. No entity, inventory, task, ownership or authority serialization. */
public final class WorldMemory {
 public static final int MAX_GROUPS=16, MAX_PER_KIND=160, MAX_FILE=3_000_000;
 public static final long MAX_AGE=168000;
 private static final int MAGIC=0x534B594D, VERSION=1;
 public enum Kind { VISIT, RESOURCE, WATER, CONTEXT, FACILITY, FARM }
 public record Pos(int x,int y,int z){
  public double distance2(Pos p){double dx=(double)x-p.x,dy=(double)y-p.y,dz=(double)z-p.z;return dx*dx+dy*dy+dz*dz;}
 }
 public record Key(UUID sponsor,String dimension,Pos anchor){
  public Key{Objects.requireNonNull(sponsor);Objects.requireNonNull(dimension);Objects.requireNonNull(anchor);
   if(!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||dimension.length()>128)throw new IllegalArgumentException("dimension");}
 }
 public record Hint(Kind kind,Pos pos,String detail,long observedAt){
  public Hint{Objects.requireNonNull(kind);Objects.requireNonNull(pos);Objects.requireNonNull(detail);
   if(detail.length()>128||observedAt<0||detail.chars().anyMatch(c->c<32||c>126))throw new IllegalArgumentException("hint");}
  public boolean usable(long now){return now>=observedAt&&now-observedAt<=MAX_AGE;}
 }
 private record Cell(Kind kind,Pos pos){}
 public static final class Journal {
  private final Key key;
  private final Map<Kind,LinkedHashMap<Pos,Hint>> hints=new EnumMap<>(Kind.class);
  private Journal(Key key){this.key=key;}
  private boolean within(Pos p){return Math.abs((long)p.x-key.anchor.x)<=64&&Math.abs((long)p.z-key.anchor.z)<=64&&Math.abs((long)p.y-key.anchor.y)<=128;}
  public boolean remember(Hint hint){
   if(!within(hint.pos()))return false;
   var map=hints.computeIfAbsent(hint.kind(),k->new LinkedHashMap<>());
   var old=map.get(hint.pos());if(old!=null&&old.observedAt()>hint.observedAt())return false;
   map.remove(hint.pos());map.put(hint.pos(),hint);
   while(map.size()>MAX_PER_KIND){var it=map.keySet().iterator();it.next();it.remove();}
   return true;
  }
  public void forget(Kind kind,Pos pos){var map=hints.get(kind);if(map!=null)map.remove(pos);}
  public Optional<Hint> at(Kind kind,Pos pos,long now){
   var m=hints.get(kind);var h=m==null?null:m.get(pos);return h!=null&&h.usable(now)?Optional.of(h):Optional.empty();
  }
  public List<Hint> nearby(Kind kind,Pos origin,double maxDistance,long now,int limit){
   if(!Double.isFinite(maxDistance)||maxDistance<0||limit<0||limit>MAX_PER_KIND)throw new IllegalArgumentException();
   var map=hints.get(kind);if(map==null)return List.of();
   return map.values().stream().filter(h->h.usable(now)&&h.pos().distance2(origin)<=maxDistance*maxDistance)
    .sorted(Comparator.comparingDouble((Hint h)->h.pos().distance2(origin)).thenComparing(Comparator.comparingLong(Hint::observedAt).reversed()))
    .limit(limit).toList();
  }
  public List<Hint> snapshot(){return hints.values().stream().flatMap(m->m.values().stream()).toList();}
  public int size(){return hints.values().stream().mapToInt(Map::size).sum();}
  public int prune(long now){
   int before=size();for(var m:hints.values())m.values().removeIf(h->!h.usable(now));return before-size();
  }
 }
 public record Entry(Key key,List<Hint> hints){public Entry{Objects.requireNonNull(key);hints=List.copyOf(hints);}}
 private final LinkedHashMap<Key,Journal> groups=new LinkedHashMap<>(16,0.75f,true);
 public Journal journal(Key key){
  var j=groups.computeIfAbsent(key,Journal::new);
  while(groups.size()>MAX_GROUPS){var it=groups.keySet().iterator();it.next();it.remove();}
  return j;
 }
 public List<Entry> snapshot(){return groups.entrySet().stream().map(e->new Entry(e.getKey(),e.getValue().snapshot())).toList();}
 public int groups(){return groups.size();}
 private static void pos(DataOutputStream out,Pos p)throws IOException{out.writeInt(p.x);out.writeInt(p.y);out.writeInt(p.z);}
 private static Pos pos(DataInputStream in)throws IOException{return new Pos(in.readInt(),in.readInt(),in.readInt());}
 public static byte[] encode(List<Entry> entries)throws IOException{
  if(entries.size()>MAX_GROUPS)throw new IOException("too many groups");
  var bytes=new ByteArrayOutputStream();
  try(var out=new DataOutputStream(bytes)){
   out.writeInt(MAGIC);out.writeInt(VERSION);out.writeInt(entries.size());
   var keys=new HashSet<Key>();
   for(var e:entries){
    if(!keys.add(e.key())||e.hints().size()>Kind.values().length*MAX_PER_KIND)throw new IOException("entry bounds");
    var k=e.key();out.writeLong(k.sponsor().getMostSignificantBits());out.writeLong(k.sponsor().getLeastSignificantBits());
    out.writeUTF(k.dimension());pos(out,k.anchor());out.writeInt(e.hints().size());
    var seen=new HashSet<Cell>();var counts=new EnumMap<Kind,Integer>(Kind.class);var check=new Journal(k);
    for(var h:e.hints()){
     if(!seen.add(new Cell(h.kind(),h.pos()))||counts.merge(h.kind(),1,Integer::sum)>MAX_PER_KIND||!check.within(h.pos()))throw new IOException("hint bounds");
     out.writeByte(h.kind().ordinal());pos(out,h.pos());out.writeUTF(h.detail());out.writeLong(h.observedAt());
    }
   }
  }
  byte[] payload=bytes.toByteArray();if(payload.length+8>MAX_FILE)throw new IOException("archive too large");
  var crc=new CRC32();crc.update(payload);
  try(var out=new DataOutputStream(bytes)){out.writeLong(crc.getValue());}
  return bytes.toByteArray();
 }
 public static WorldMemory decode(byte[] data)throws IOException{
  if(data.length<20||data.length>MAX_FILE)throw new IOException("archive size");
  var crc=new CRC32();crc.update(data,0,data.length-8);
  long expected=new DataInputStream(new ByteArrayInputStream(data,data.length-8,8)).readLong();
  if(expected!=crc.getValue())throw new IOException("checksum");
  try(var in=new DataInputStream(new ByteArrayInputStream(data,0,data.length-8))){
   if(in.readInt()!=MAGIC||in.readInt()!=VERSION)throw new IOException("schema");
   int n=in.readInt();if(n<0||n>MAX_GROUPS)throw new IOException("group count");
   var result=new WorldMemory();var keys=new HashSet<Key>();
   for(int i=0;i<n;i++){
    var key=new Key(new UUID(in.readLong(),in.readLong()),in.readUTF(),pos(in));
    if(!keys.add(key))throw new IOException("duplicate key");
    var j=result.journal(key);int count=in.readInt();if(count<0||count>Kind.values().length*MAX_PER_KIND)throw new IOException("hint count");
    var seen=new HashSet<Cell>();var counts=new EnumMap<Kind,Integer>(Kind.class);
    for(int k=0;k<count;k++){
     int type=in.readUnsignedByte();if(type>=Kind.values().length)throw new IOException("kind");
     var h=new Hint(Kind.values()[type],pos(in),in.readUTF(),in.readLong());
     if(!seen.add(new Cell(h.kind(),h.pos()))||counts.merge(h.kind(),1,Integer::sum)>MAX_PER_KIND||!j.remember(h))throw new IOException("invalid hint");
    }
   }
   if(in.available()!=0)throw new IOException("trailing data");return result;
  }catch(IllegalArgumentException ex){throw new IOException("invalid archive",ex);}
 }
 public static WorldMemory load(Path path)throws IOException{
  if(!Files.exists(path))return new WorldMemory();
  try(var in=Files.newInputStream(path)){var bytes=in.readNBytes(MAX_FILE+1);return decode(bytes);}
 }
 /** Save immutable snapshot to a same-directory temporary file. If atomic rename is unsupported,
  * fail without replacing the previous checkpoint. Never fall back to a partial overwrite. */
 public static void save(Path path,List<Entry> snapshot)throws IOException{
  byte[] bytes=encode(snapshot);
  Path parent=path.toAbsolutePath().getParent();Files.createDirectories(parent);
  Path tmp=Files.createTempFile(parent,"skylyn-memory-",".tmp");
  try{
   try(var channel=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)){
    var buf=java.nio.ByteBuffer.wrap(bytes);while(buf.hasRemaining())channel.write(buf);channel.force(true);
   }
   Files.move(tmp,path.toAbsolutePath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
  }finally{Files.deleteIfExists(tmp);}
 }
}
