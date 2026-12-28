package skylyn.minecraft.host;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

/** Opt-in native physical evidence. Observation failures never authorize a retry or an effect.
 * No fabricated presentation item, inventory credit, block access, or action authority. */
final class TechChainTrace {
 private TechChainTrace(){}
 static boolean enabled(){return Boolean.getBoolean("skylyn.research.techchain");}
 static String item(ItemStack s){return s.isEmpty()?"minecraft:air":BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
 static List<Integer> site(BlockPos p){return List.of(p.getX(),p.getY(),p.getZ());}
 static Map<String,Object> stack(ItemStack s){return Map.of("item",item(s),"count",s.getCount(),"damage",s.getDamageValue(),"max_damage",s.getMaxDamage());}
 static List<Map<String,Object>> furnace(FurnaceBlockEntity f){return List.of(stack(f.getItem(0)),stack(f.getItem(1)),stack(f.getItem(2)));}
 static Map<String,Object> capture(SkyLynMod.Actor a){
   if(!enabled())return null;
   try{
     var st=a.inventory().stage();var counts=new TreeMap<String,Integer>();var slots=new ArrayList<Map<String,Object>>();
     for(int i=0;i<st.getContainerSize();i++){var item=st.getItem(i);if(item.isEmpty())continue;
       counts.merge(item(item),item.getCount(),Integer::sum);var row=new LinkedHashMap<>(stack(item));row.put("slot",i);slots.add(row);}
     var equipment=new TreeMap<String,Map<String,Object>>();
     for(var slot:EquipmentSlot.values()){var item=a.getItemBySlot(slot);if(item.isEmpty())continue;
       equipment.put(slot.name(),stack(item));counts.merge(item(item),item.getCount(),Integer::sum);}
     var out=new LinkedHashMap<String,Object>();out.put("stock",counts);out.put("inventory",slots);out.put("equipment",equipment);
     out.put("pos",List.of(a.getX(),a.getY(),a.getZ()));out.put("health",a.getHealth());out.put("hunger",a.hunger);
     out.put("alive",a.isAlive());out.put("ground",a.onGround());out.put("water",a.isInWater());
     return out;
   }catch(RuntimeException ex){SkyLynMod.LOG.warn("SKYLYN_RG4_TRACE_ERROR inventory",ex);return null;}
 }
 static void emit(SkyLynMod.Actor a,String kind,Map<String,Object> before,Object... fields){
   if(!enabled()||!(a.level() instanceof ServerLevel l))return;
   try{
     var row=new LinkedHashMap<String,Object>();row.put("schema",1);row.put("event",kind);
     row.put("actor",a.getUUID().toString());row.put("dimension",l.dimension().location().toString());
     row.put("world_tick",l.getGameTime());row.put("server_tick",l.getServer().getTickCount());
     row.put("receipt",UUID.randomUUID().toString());row.put("before",before);row.put("after",capture(a));
     for(int i=0;i<fields.length;i+=2)row.put((String)fields[i],fields[i+1]);
     SkyLynMod.LOG.info("SKYLYN_RG4_PHYSICAL "+new com.google.gson.GsonBuilder().serializeNulls().create().toJson(row));
   }catch(RuntimeException ex){SkyLynMod.LOG.warn("SKYLYN_RG4_TRACE_ERROR "+kind,ex);}
 }
}
