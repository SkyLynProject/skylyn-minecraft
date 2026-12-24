package skylyn.minecraft.core;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;

/** World-local historical records only. No runnable lease or native object is serialized. */
public final class OrganizationArchive {
 public static final int MAX_GROUPS=128, MAX_FILE=8*1024*1024;
 public record Key(UUID group,UUID sponsor,String dimension,DelegationProfile profile,WorldMemory.Pos anchor,int radius){
   public Key{Objects.requireNonNull(group);Objects.requireNonNull(profile);new WorldMemory.Key(sponsor,dimension,anchor);if(radius<24||radius>96)throw new IllegalArgumentException("radius");}
   public static Key from(RecoveryRecord.Identity i){return new Key(i.group(),i.sponsor(),i.dimension(),i.profile(),i.anchor(),i.radius());}
 }
 public record Entry(Key key,long tick,List<FacilityCommitment.Stub> tasks,Map<String,UUID> current,List<WarehouseLedger.Dependency> dependencies,List<OrganizationKnowledge.Assets> assets,ObservedWorldMap.Snapshot map,List<TravelMemory.Traversal<VoxelTerrain.Cell>> routes,List<EngineeringAssets.Asset> engineering,List<WorkExperience.Sample> experience){
   public Entry(Key key,long tick,List<FacilityCommitment.Stub> tasks,Map<String,UUID> current,List<WarehouseLedger.Dependency> dependencies,List<OrganizationKnowledge.Assets> assets,ObservedWorldMap.Snapshot map,List<TravelMemory.Traversal<VoxelTerrain.Cell>> routes){
     this(key,tick,tasks,current,dependencies,assets,map,routes,List.of(),List.of());
   }
   public Entry(Key key,long tick,List<FacilityCommitment.Stub> tasks,Map<String,UUID> current,List<WarehouseLedger.Dependency> dependencies,List<OrganizationKnowledge.Assets> assets){
     this(key,tick,tasks,current,dependencies,assets,ObservedWorldMap.Snapshot.empty(),List.of());
   }
   public Entry(Key key,long tick,List<FacilityCommitment.Stub> tasks,Map<String,UUID> current,List<WarehouseLedger.Dependency> dependencies){
     this(key,tick,tasks,current,dependencies,List.of());
   }
   public Entry{
     Objects.requireNonNull(key);tasks=List.copyOf(tasks);current=Map.copyOf(current);dependencies=List.copyOf(dependencies);assets=List.copyOf(assets);Objects.requireNonNull(map);routes=List.copyOf(routes);engineering=List.copyOf(engineering);experience=List.copyOf(experience);
     if(engineering.size()>EngineeringAssets.MAX_ASSETS||engineering.stream().map(EngineeringAssets.Asset::id).distinct().count()!=engineering.size()
       ||engineering.stream().anyMatch(a->a.at()>tick||!within(key,a.anchor())||a.cells().stream().anyMatch(c->!within(key,c.cell())))
       ||experience.size()>WorkExperience.MAX||experience.stream().map(WorkExperience.Sample::key).distinct().count()!=experience.size()
       ||experience.stream().anyMatch(e->e.at()>tick||!within(key,e.key().from())||!within(key,e.key().to())))throw new IllegalArgumentException("foreign engineering or experience");
     if(routes.size()>512||routes.stream().anyMatch(r->r.at()>tick||!within(key,r.from())||!within(key,r.to())||Math.abs((long)r.from().x()-r.to().x())+Math.abs((long)r.from().z()-r.to().z())!=1||Math.abs((long)r.from().y()-r.to().y())>1)
       ||map.facts().stream().anyMatch(e->e.fact().tick()>tick||!within(key,e.cell()))
       ||map.stands().entrySet().stream().anyMatch(e->e.getValue()>tick||!within(key,e.getKey()))
       ||map.surveyed().entrySet().stream().anyMatch(e->e.getValue()>tick||!withinSector(key,e.getKey())))throw new IllegalArgumentException("foreign map");
     if(tick<0||tasks.size()>4096||dependencies.size()>4096||assets.size()>OrganizationKnowledge.MAX_MEMBERS||assets.stream().anyMatch(a->a.at()>tick)||assets.stream().map(OrganizationKnowledge.Assets::actor).distinct().count()!=assets.size())throw new IllegalArgumentException("entry bounds");
     if(tasks.stream().anyMatch(t->!t.site().world().equals(key.dimension())||t.role().length()>64||t.item().length()>128||t.reason().length()>512))throw new IllegalArgumentException("foreign site");
     FacilityCommitment.restore(tasks,current);new WarehouseLedger().restoreHistory(dependencies);
     var ids=new HashSet<UUID>();for(var t:tasks)ids.add(t.id());
     if(dependencies.stream().anyMatch(d->!ids.contains(d.task())||d.item().length()>128||d.state().length()>64))throw new IllegalArgumentException("foreign dependency");
   }
 }
 public static boolean within(Key k,VoxelTerrain.Cell p){
   return Math.abs((long)p.x()-k.anchor().x())<=k.radius()+8&&Math.abs((long)p.z()-k.anchor().z())<=k.radius()+8&&Math.abs((long)p.y()-k.anchor().y())<=256;
 }
 private static boolean withinSector(Key k,VoxelTerrain.Cell p){
   return Math.abs((long)p.x()*4-k.anchor().x())<=k.radius()+12&&Math.abs((long)p.z()*4-k.anchor().z())<=k.radius()+12&&Math.abs((long)p.y()*3-k.anchor().y())<=260;
 }
 private static void cell(DataOutputStream o,VoxelTerrain.Cell c)throws IOException{o.writeInt(c.x());o.writeInt(c.y());o.writeInt(c.z());}
 private static VoxelTerrain.Cell cell(DataInputStream i)throws IOException{return new VoxelTerrain.Cell(i.readInt(),i.readInt(),i.readInt());}
 private static void times(DataOutputStream o,Map<VoxelTerrain.Cell,Long> m)throws IOException{
   o.writeInt(m.size());for(var e:m.entrySet()){cell(o,e.getKey());o.writeLong(e.getValue());}
 }
 private static Map<VoxelTerrain.Cell,Long> times(DataInputStream i,int max)throws IOException{
   var m=new HashMap<VoxelTerrain.Cell,Long>();int n=count(i,max);for(int j=0;j<n;j++)if(m.putIfAbsent(cell(i),i.readLong())!=null)throw new IOException("duplicate cell");return m;
 }
 private static void uuid(DataOutputStream o,UUID id)throws IOException{o.writeLong(id.getMostSignificantBits());o.writeLong(id.getLeastSignificantBits());}
 private static UUID uuid(DataInputStream i)throws IOException{return new UUID(i.readLong(),i.readLong());}
 private static void optional(DataOutputStream o,UUID id)throws IOException{o.writeBoolean(id!=null);if(id!=null)uuid(o,id);}
 private static UUID optional(DataInputStream i)throws IOException{return i.readBoolean()?uuid(i):null;}
 private static void pos(DataOutputStream o,WorldMemory.Pos p)throws IOException{o.writeInt(p.x());o.writeInt(p.y());o.writeInt(p.z());}
 private static WorldMemory.Pos pos(DataInputStream i)throws IOException{return new WorldMemory.Pos(i.readInt(),i.readInt(),i.readInt());}
 private static int count(DataInputStream i,int max)throws IOException{int n=i.readInt();if(n<0||n>max)throw new IOException("count");return n;}
 public static byte[] encode(Collection<Entry> entries)throws IOException{
   if(entries.size()>MAX_GROUPS)throw new IOException("group limit");
   var b=new ByteArrayOutputStream();var groups=new HashSet<UUID>();
   try(var o=new DataOutputStream(b)){
     o.writeInt(0x534C4F41);o.writeInt(4);o.writeInt(entries.size());
     for(var e:entries){
       var k=e.key();if(!groups.add(k.group()))throw new IOException("duplicate group");
       uuid(o,k.group());uuid(o,k.sponsor());o.writeUTF(k.dimension());o.writeUTF(k.profile().name());pos(o,k.anchor());o.writeInt(k.radius());o.writeLong(e.tick());
       o.writeInt(e.tasks().size());
       for(var t:e.tasks()){
         uuid(o,t.id());o.writeUTF(t.role());o.writeUTF(t.item());o.writeUTF(t.site().world());o.writeInt(t.site().x());o.writeInt(t.site().y());o.writeInt(t.site().z());
         o.writeUTF(t.state().name());optional(o,t.effect());o.writeUTF(t.reason());
       }
       o.writeInt(e.current().size());for(var r:e.current().entrySet()){o.writeUTF(r.getKey());uuid(o,r.getValue());}
       o.writeInt(e.dependencies().size());
       for(var d:e.dependencies()){
         uuid(o,d.id());uuid(o,d.task());uuid(o,d.store());o.writeUTF(d.item());o.writeInt(d.required());o.writeInt(d.deposited());o.writeInt(d.received());o.writeLong(d.expires());o.writeUTF(d.state());
       }
       o.writeInt(e.assets().size());
       for(var a:e.assets()){
         uuid(o,a.actor());uuid(o,a.generation());o.writeLong(a.at());optional(o,a.mission());optional(o,a.task());
         var withdrawal=a.withdrawal();o.writeBoolean(withdrawal!=null);
         if(withdrawal!=null){uuid(o,withdrawal.claim());uuid(o,withdrawal.store());o.writeUTF(withdrawal.item());o.writeInt(withdrawal.quantity());o.writeLong(withdrawal.expires());}
         o.writeInt(a.capabilities().size());for(var capability:new TreeSet<>(a.capabilities()))o.writeUTF(capability);
         o.writeInt(a.slots().size());
         for(var slot:a.slots()){
           o.writeUTF(slot.location());o.writeUTF(slot.item());o.writeInt(slot.count());o.writeInt(slot.damage());o.writeInt(slot.maxDamage());
           o.writeUTF(slot.detail().name());o.writeUTF(slot.data());
           if(b.size()>MAX_FILE-8)throw new IOException("archive limit");
         }
       }
       o.writeInt(e.map().facts().size());
       for(var fact:e.map().facts()){cell(o,fact.cell());o.writeUTF(fact.fact().block());uuid(o,fact.fact().observer());o.writeLong(fact.fact().tick());}
       times(o,e.map().stands());times(o,e.map().surveyed());
       o.writeInt(e.routes().size());for(var route:e.routes()){cell(o,route.from());cell(o,route.to());o.writeLong(route.at());}
       o.writeInt(e.engineering().size());
       for(var a:e.engineering()){
         uuid(o,a.id());o.writeUTF(a.kind().name());cell(o,a.anchor());o.writeLong(a.at());o.writeBoolean(a.constructionComplete());
         o.writeInt(a.cells().size());for(var c:a.cells()){cell(o,c.cell());o.writeUTF(c.requirement().name());o.writeUTF(c.expected());}
       }
       o.writeInt(e.experience().size());
       for(var x:e.experience()){
         o.writeUTF(x.key().purpose());o.writeUTF(x.key().kind());cell(o,x.key().from());cell(o,x.key().to());uuid(o,x.observer());o.writeLong(x.at());o.writeInt(x.attempts());o.writeInt(x.successes());o.writeLong(x.totalTicks());
       }
       if(b.size()>MAX_FILE-8)throw new IOException("archive limit");
     }
   }
   var data=b.toByteArray();var crc=new CRC32();crc.update(data);
   try(var o=new DataOutputStream(b)){o.writeLong(crc.getValue());}return b.toByteArray();
 }
 public static List<Entry> decode(byte[] bytes)throws IOException{
   if(bytes.length<20||bytes.length>MAX_FILE)throw new IOException("archive size");
   var crc=new CRC32();crc.update(bytes,0,bytes.length-8);
   if(crc.getValue()!=new DataInputStream(new ByteArrayInputStream(bytes,bytes.length-8,8)).readLong())throw new IOException("checksum");
   try(var i=new DataInputStream(new ByteArrayInputStream(bytes,0,bytes.length-8))){
     if(i.readInt()!=0x534C4F41)throw new IOException("schema");
     int version=i.readInt();if(version!=1&&version!=2&&version!=3&&version!=4)throw new IOException("schema");
     int n=count(i,MAX_GROUPS);var entries=new ArrayList<Entry>();var groups=new HashSet<UUID>();
     for(int j=0;j<n;j++){
       var k=new Key(uuid(i),uuid(i),i.readUTF(),DelegationProfile.valueOf(i.readUTF()),pos(i),i.readInt());long tick=i.readLong();
       if(!groups.add(k.group()))throw new IOException("duplicate group");
       var tasks=new ArrayList<FacilityCommitment.Stub>();int nt=count(i,4096);
       for(int z=0;z<nt;z++){
         var id=uuid(i);String role=i.readUTF(),item=i.readUTF();var site=new PlacementInteraction.Site(i.readUTF(),i.readInt(),i.readInt(),i.readInt());
         tasks.add(new FacilityCommitment.Stub(id,role,item,site,FacilityCommitment.State.valueOf(i.readUTF()),null,null,optional(i),i.readUTF()));
       }
       var current=new HashMap<String,UUID>();int nr=count(i,16);for(int z=0;z<nr;z++)if(current.putIfAbsent(i.readUTF(),uuid(i))!=null)throw new IOException("duplicate role");
       var deps=new ArrayList<WarehouseLedger.Dependency>();int nd=count(i,4096);
       for(int z=0;z<nd;z++)deps.add(new WarehouseLedger.Dependency(uuid(i),uuid(i),uuid(i),i.readUTF(),i.readInt(),i.readInt(),i.readInt(),i.readLong(),null,null,i.readUTF()));
       var assets=new ArrayList<OrganizationKnowledge.Assets>();
       if(version>=2){
         int na=count(i,OrganizationKnowledge.MAX_MEMBERS);
         for(int z=0;z<na;z++){
           UUID actor=uuid(i),generation=uuid(i);long at=i.readLong();UUID mission=optional(i),task=optional(i);
           var withdrawal=i.readBoolean()?new OrganizationKnowledge.Withdrawal(uuid(i),uuid(i),i.readUTF(),i.readInt(),i.readLong()):null;
           var capabilities=new HashSet<String>();int nc=count(i,32);
           for(int q=0;q<nc;q++)if(!capabilities.add(i.readUTF()))throw new IOException("duplicate capability");
           var slots=new ArrayList<OrganizationKnowledge.Slot>();int ns=count(i,OrganizationKnowledge.MAX_SLOTS);
           for(int q=0;q<ns;q++)slots.add(new OrganizationKnowledge.Slot(i.readUTF(),i.readUTF(),i.readInt(),i.readInt(),i.readInt(),OrganizationKnowledge.Detail.valueOf(i.readUTF()),i.readUTF()));
           assets.add(new OrganizationKnowledge.Assets(actor,generation,at,slots,capabilities,mission,task,withdrawal));
         }
       }
       var map=ObservedWorldMap.Snapshot.empty();var routes=new ArrayList<TravelMemory.Traversal<VoxelTerrain.Cell>>();
       if(version>=3){
         var facts=new ArrayList<ObservedWorldMap.CellFact>();int nf=count(i,ObservedWorldMap.ARCHIVE_FACTS);
         for(int q=0;q<nf;q++)facts.add(new ObservedWorldMap.CellFact(cell(i),new ObservedWorldMap.Fact(i.readUTF(),uuid(i),i.readLong())));
         map=new ObservedWorldMap.Snapshot(facts,times(i,ObservedWorldMap.ARCHIVE_STANDS),times(i,ObservedWorldMap.ARCHIVE_SECTORS));
         int nroutes=count(i,512);for(int q=0;q<nroutes;q++)routes.add(new TravelMemory.Traversal<>(cell(i),cell(i),i.readLong()));
       }
       var engineering=new ArrayList<EngineeringAssets.Asset>();var experience=new ArrayList<WorkExperience.Sample>();
       if(version>=4){
         int ne=count(i,EngineeringAssets.MAX_ASSETS);
         for(int q=0;q<ne;q++){
           var id=uuid(i);var kind=EngineeringAssets.Kind.valueOf(i.readUTF());var anchor=cell(i);long at=i.readLong();boolean complete=i.readBoolean();
           var cells=new ArrayList<EngineeringAssets.CellSpec>();int nc=count(i,EngineeringAssets.MAX_CELLS);
           for(int t=0;t<nc;t++)cells.add(new EngineeringAssets.CellSpec(cell(i),EngineeringAssets.Requirement.valueOf(i.readUTF()),i.readUTF()));
           engineering.add(new EngineeringAssets.Asset(id,kind,anchor,at,complete,cells));
         }
         int nx=count(i,WorkExperience.MAX);
         for(int q=0;q<nx;q++){
           var key=new WorkExperience.Key(i.readUTF(),i.readUTF(),cell(i),cell(i));
           experience.add(new WorkExperience.Sample(key,uuid(i),i.readLong(),i.readInt(),i.readInt(),i.readLong()));
         }
       }
       entries.add(new Entry(k,tick,tasks,current,deps,assets,map,routes,engineering,experience));
     }
     if(i.available()!=0)throw new IOException("trailing data");return List.copyOf(entries);
   }catch(RuntimeException ex){throw new IOException("invalid archive",ex);}
 }
 public static List<Entry> load(Path path)throws IOException{
   if(!Files.exists(path))return List.of();
   try(var in=Files.newInputStream(path)){return decode(in.readNBytes(MAX_FILE+1));}
 }
 public static void save(Path path,Collection<Entry> entries)throws IOException{
   byte[] bytes=encode(entries);Path dest=path.toAbsolutePath(),parent=dest.getParent();Files.createDirectories(parent);
   Path tmp=Files.createTempFile(parent,"skylyn-org-",".tmp");
   try{
     try(var channel=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)){
       var buf=java.nio.ByteBuffer.wrap(bytes);while(buf.hasRemaining())channel.write(buf);channel.force(true);
     }
     Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
   }finally{Files.deleteIfExists(tmp);}
 }
}
