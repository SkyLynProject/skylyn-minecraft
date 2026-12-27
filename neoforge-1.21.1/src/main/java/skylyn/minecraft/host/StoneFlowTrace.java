package skylyn.minecraft.host;

import java.util.LinkedHashMap;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.server.level.ServerLevel;

/** Research snapshot diagnostics only. Not a new authority, observation cache or decision signal. */
final class StoneFlowTrace {
 private static final boolean ENABLED=Boolean.getBoolean("skylyn.research.snapshot");
 private static final Gson JSON=new GsonBuilder().serializeNulls().create();
 private StoneFlowTrace(){}
 static boolean enabled(){return ENABLED;}
 static boolean stoneItem(String key){return "minecraft:cobblestone".equals(key)||"minecraft:cobbled_deepslate".equals(key);}
 static void emit(SkyLynMod.Actor a,String event,Object... fields){
   if(!enabled())return;
   try{
     if(!(a.level() instanceof ServerLevel level))throw new IllegalStateException("no server level");
     var row=new LinkedHashMap<String,Object>();row.put("schema",1);row.put("event",event);
     row.put("actor",a.getUUID().toString());row.put("server_tick",level.getServer().getTickCount());
     row.put("world_tick",level.getGameTime());row.put("dimension",level.dimension().location().toString());
     for(int i=0;i<fields.length;i+=2)row.put((String)fields[i],fields[i+1]);
     SkyLynMod.LOG.info("SKYLYN_STONE_FLOW "+JSON.toJson(row));
   }catch(RuntimeException ex){error(event,ex);}
 }
 static void error(String event,RuntimeException ex){
   if(enabled())try{SkyLynMod.LOG.warn("SKYLYN_STONE_FLOW_ERROR event="+event+" type="+ex.getClass().getSimpleName());}
   catch(RuntimeException ignored){/* diagnostic only */}
 }
}
