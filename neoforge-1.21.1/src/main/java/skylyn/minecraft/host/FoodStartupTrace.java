package skylyn.minecraft.host;

import com.google.gson.GsonBuilder;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

/** Research-only census at the end of spawn_survival, before its command returns.
 * Reads ONLY already-loaded chunks, and never publishes facts into actor memory,
 * resource offers, land permissions, or work policy. This is physical geometry,
 * not LOS, accessibility, actual loot, or proof of a legal plot. */
final class FoodStartupTrace {
 private static final int R=24, BELOW=96, ABOVE=12, SAMPLE_LIMIT=12, ENTITY_LIMIT=256;
 private static final List<String> KEYS=List.of(
   "berry_age_0","berry_age_1","berry_age_2","berry_age_3",
   "wheat_age_0","wheat_age_1","wheat_age_2","wheat_age_3","wheat_age_4","wheat_age_5","wheat_age_6","wheat_age_7",
   "short_grass","water_block","water_source_block","farmland","grass_block","dirt");
 private record Section(int x,int z,int y){}
 private FoodStartupTrace(){}
 private static List<Integer> xyz(BlockPos p){return List.of(p.getX(),p.getY(),p.getZ());}
 private static long column(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
 private static int idx(int x,int y,int z){return ((y&15)<<8)|((z&15)<<4)|(x&15);}
 private static Map<String,Integer> zero(){var m=new LinkedHashMap<String,Integer>();for(String k:KEYS)m.put(k,0);return m;}
 private static boolean contains(Map<Section,BitSet> mask,BlockPos p){
   var b=mask.get(new Section(p.getX()>>4,p.getZ()>>4,p.getY()>>4));
   return b!=null&&b.get(idx(p.getX(),p.getY(),p.getZ()));
 }
 private static BlockState read(Map<Section,BitSet> mask,Map<Long,LevelChunk> loaded,BlockPos p){
   if(!contains(mask,p))return null;
   var c=loaded.get(column(p.getX()>>4,p.getZ()>>4));
   return c==null?null:c.getBlockState(p); // direct loaded chunk read; not level.getChunk(...)
 }
 private static Map<Section,BitSet> scope(Collection<BlockPos> homes,int minY,int maxY){
   var mask=new TreeMap<Section,BitSet>(Comparator.comparingInt(Section::x).thenComparingInt(Section::z).thenComparingInt(Section::y));
   for(var h:homes){
     int x0=h.getX()-R,x1=h.getX()+R,z0=h.getZ()-R,z1=h.getZ()+R;
     int y0=Math.max(minY,h.getY()-BELOW),y1=Math.min(maxY-1,h.getY()+ABOVE);
     for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++)for(int cy=y0>>4;cy<=y1>>4;cy++){
       var bits=mask.computeIfAbsent(new Section(cx,cz,cy),k->new BitSet(4096));
       int lo=Math.max(x0,cx<<4),hi=Math.min(x1,(cx<<4)+15);
       for(int y=Math.max(y0,cy<<4);y<=Math.min(y1,(cy<<4)+15);y++)
         for(int z=Math.max(z0,cz<<4);z<=Math.min(z1,(cz<<4)+15);z++)bits.set(idx(lo,y,z),idx(hi,y,z)+1);
     }
   }
   return mask;
 }
 private static void hit(String key,BlockPos p,Map<String,Integer> local,Map<String,List<List<Integer>>> samples){
   local.merge(key,1,Integer::sum);var sites=samples.computeIfAbsent(key,k->new ArrayList<>());
   if(sites.size()<SAMPLE_LIMIT)sites.add(xyz(p));
 }
 static void emit(ServerLevel l,UUID group,BlockPos origin,Map<UUID,BlockPos> homes,Map<UUID,SkyLynMod.Actor> actors){
   int minY=l.getMinBuildHeight(),maxY=l.getMaxBuildHeight();
   if(homes.size()!=16||!homes.keySet().equals(actors.keySet()))throw new IllegalStateException("startup roster mismatch");
   var mask=scope(homes.values(),minY,maxY);
   int required=mask.values().stream().mapToInt(BitSet::cardinality).sum();
   if(required>16*49*49*109||mask.size()>2048)throw new IllegalStateException("startup scope exceeded bound");
   var loaded=new HashMap<Long,LevelChunk>();var rows=new ArrayList<Map<String,Object>>();
   var totals=zero();var sites=new LinkedHashMap<String,List<List<Integer>>>();var soil=new ArrayList<BlockPos>();
   int read=0,readSections=0;
   for(var entry:mask.entrySet()){
     var s=entry.getKey();var bits=entry.getValue();long key=column(s.x,s.z);
     if(!loaded.containsKey(key))loaded.put(key,l.getChunkSource().getChunkNow(s.x,s.z)); // never requests loads or generation
     var c=loaded.get(key);var local=new LinkedHashMap<String,Integer>();
     int n=0;
     if(c!=null){
       var p=new BlockPos.MutableBlockPos();
       for(int i=bits.nextSetBit(0);i>=0;i=bits.nextSetBit(i+1)){
         p.set((s.x<<4)+(i&15),(s.y<<4)+(i>>>8),(s.z<<4)+((i>>>4)&15));
         var b=c.getBlockState(p);n++;
         if(b.is(Blocks.SWEET_BERRY_BUSH))hit("berry_age_"+b.getValue(SweetBerryBushBlock.AGE),p,local,sites);
         else if(b.is(Blocks.WHEAT))hit("wheat_age_"+b.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_7),p,local,sites);
         else if(b.is(Blocks.SHORT_GRASS))hit("short_grass",p,local,sites);
         else if(b.is(Blocks.WATER)){
           hit("water_block",p,local,sites);
           if(b.getFluidState().isSource())hit("water_source_block",p,local,sites);
         }else if(b.is(Blocks.FARMLAND))hit("farmland",p,local,sites);
         else if(b.is(Blocks.GRASS_BLOCK)||b.is(Blocks.DIRT)){
           hit(b.is(Blocks.GRASS_BLOCK)?"grass_block":"dirt",p,local,sites);soil.add(p.immutable());
         }
       }
       readSections++;read+=n;local.forEach((k,v)->totals.merge(k,v,Integer::sum));
     }
     rows.add(Map.of("section",List.of(s.x,s.z,s.y),"required_cells",bits.cardinality(),
         "read_cells",n,"status",c==null?"MISSING_LOADED_CHUNK":"READ","counts",local));
   }
   boolean complete=read==required;
   // Only a contained, fully read soil/cover/water geometry is credited. No light,
   // legal land, occupation, reach or stand is certified. Unknown neighbors cannot
   // produce a positive (nor an exact absent-world claim).
   int clear=0,wet=0;var wetExamples=new ArrayList<List<Integer>>();
   for(var p:soil){
     var cover=read(mask,loaded,p.above());var head=read(mask,loaded,p.above(2));
     if(cover==null||head==null||(!cover.isAir()&&!cover.is(Blocks.SHORT_GRASS))||!head.isAir())continue;
     clear++;boolean water=false;
     for(int dx=-4;dx<=4&&!water;dx++)for(int dz=-4;dz<=4&&!water;dz++)for(int dy=0;dy<=1;dy++){
       var b=read(mask,loaded,p.offset(dx,dy,dz));
       if(b!=null&&b.is(Blocks.WATER)){water=true;break;}
     }
     if(water){wet++;if(wetExamples.size()<SAMPLE_LIMIT)wetExamples.add(xyz(p.above()));}
   }
   // Actual held items; staged inventory is read-only. Never consult guessed warehouse stock.
   var held=new TreeMap<String,Object>();var homeRows=new TreeMap<String,List<Integer>>();
   for(var id:homes.keySet()){
     homeRows.put(id.toString(),xyz(homes.get(id)));var a=actors.get(id);var inv=a.inventory().stage();
     int seeds=0,hoes=0,nutrition=0;var foods=new TreeMap<String,Integer>();
     for(int i=0;i<inv.getContainerSize();i++){
       var st=inv.getItem(i);
       if(st.is(Items.WHEAT_SEEDS))seeds+=st.getCount();
       if(st.is(Items.WOODEN_HOE)||st.is(Items.STONE_HOE)||st.is(Items.IRON_HOE)||st.is(Items.GOLDEN_HOE)
           ||st.is(Items.DIAMOND_HOE)||st.is(Items.NETHERITE_HOE))hoes+=st.getCount();
       var f=FoodExecution.inspect(a,i,st);
       if(f.isPresent()){foods.merge(BuiltInRegistries.ITEM.getKey(st.getItem()).toString(),st.getCount(),Integer::sum);nutrition+=f.get().nutrition()*st.getCount();}
     }
     held.put(id.toString(),Map.of("wheat_seeds",seeds,"vanilla_hoes",hoes,"edible_items",foods,"nutrition_units",nutrition));
   }
   int x0=homes.values().stream().mapToInt(BlockPos::getX).min().orElseThrow()-R;
   int x1=homes.values().stream().mapToInt(BlockPos::getX).max().orElseThrow()+R;
   int z0=homes.values().stream().mapToInt(BlockPos::getZ).min().orElseThrow()-R;
   int z1=homes.values().stream().mapToInt(BlockPos::getZ).max().orElseThrow()+R;
   int y0=Math.max(minY,homes.values().stream().mapToInt(BlockPos::getY).min().orElseThrow()-BELOW);
   int y1=Math.min(maxY-1,homes.values().stream().mapToInt(BlockPos::getY).max().orElseThrow()+ABOVE);
   var box=new AABB(x0,y0,z0,x1+1,y1+1,z1+1);
   var exemplar=actors.values().iterator().next();
   var drops=new ArrayList<Map<String,Object>>();var animals=new ArrayList<Map<String,Object>>();
   int droppedSeen=0,animalSeen=0;
   // Entity index observations, NOT a complete physical entity census. No entity query is used to load chunks.
   for(var e:l.getEntitiesOfClass(ItemEntity.class,box,EntityCandidate::liveDrop)){
     if(!contains(mask,e.blockPosition())||loaded.get(column(e.blockPosition().getX()>>4,e.blockPosition().getZ()>>4))==null)continue;
     var st=e.getItem();var f=FoodExecution.inspect(exemplar,0,st);
     boolean seed=st.is(Items.WHEAT_SEEDS);
     if(f.isEmpty()&&!seed)continue;
     droppedSeen++;
     if(drops.size()<ENTITY_LIMIT)drops.add(Map.of("uuid",e.getUUID().toString(),"site",xyz(e.blockPosition()),
       "item",BuiltInRegistries.ITEM.getKey(st.getItem()).toString(),"quantity",st.getCount(),
       "nutrition_per_unit",f.map(FoodExecution.Candidate::nutrition).orElse(0),"pickup_delay",e.hasPickUpDelay(),"seed",seed));
   }
   for(var a:l.getEntitiesOfClass(Animal.class,box,x->x.isAlive()&&!x.isRemoved())){
     if(!contains(mask,a.blockPosition())||loaded.get(column(a.blockPosition().getX()>>4,a.blockPosition().getZ()>>4))==null)continue;
     animalSeen++;
     if(animals.size()<ENTITY_LIMIT)animals.add(Map.of("uuid",a.getUUID().toString(),"site",xyz(a.blockPosition()),
       "species",BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).toString(),"juvenile",a.isBaby()));
   }
   var row=new LinkedHashMap<String,Object>();
   row.put("schema",1);row.put("stage","POST_REGISTRATION_PRE_COMMAND_RETURN");
   row.put("group",group.toString());row.put("seed",l.getSeed());row.put("dimension",l.dimension().location().toString());
   row.put("server_tick",l.getServer().getTickCount());row.put("world_tick",l.getGameTime());row.put("origin",xyz(origin));
   row.put("homes",homeRows);row.put("radius",R);row.put("below",BELOW);row.put("above",ABOVE);row.put("min_y",minY);row.put("max_y_exclusive",maxY);
   row.put("scope_required_cells",required);row.put("scope_read_cells",read);row.put("scope_required_sections",mask.size());row.put("scope_read_sections",readSections);
   row.put("sections",rows);row.put("coverage_complete",complete);row.put("observed_block_counts",totals);
   row.put("exact_block_counts",complete?totals:null);row.put("block_samples",sites);
   row.put("mature_berry_observed",totals.get("berry_age_2")+totals.get("berry_age_3"));
   row.put("mature_berry_exact",complete?totals.get("berry_age_2")+totals.get("berry_age_3"):null);
   row.put("contained_clear_soil_observed",clear);row.put("contained_clear_wet_soil_observed",wet);
   row.put("contained_clear_wet_soil_exact",complete?wet:null);row.put("wet_crop_site_samples",wetExamples);
   row.put("held",held);row.put("shared_food",null);row.put("observed_food_or_seed_drop_count",droppedSeen);row.put("food_or_seed_drops",drops);
   row.put("food_or_seed_drop_exact_count",null);row.put("observed_animal_count",animalSeen);row.put("animals",animals);row.put("animal_exact_count",null);
   row.put("entity_rows_truncated",droppedSeen>ENTITY_LIMIT||animalSeen>ENTITY_LIMIT);
   SkyLynMod.LOG.info("SKYLYN_FOOD_STARTUP_SOURCE "+new GsonBuilder().serializeNulls().create().toJson(row));
 }
 private static final class EntityCandidate{
   static boolean liveDrop(ItemEntity e){return e.isAlive()&&!e.isRemoved();}
 }
}
