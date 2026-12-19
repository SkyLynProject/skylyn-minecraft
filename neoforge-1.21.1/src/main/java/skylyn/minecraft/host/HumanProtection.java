package skylyn.minecraft.host;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import skylyn.minecraft.core.ProtectionLedger;
import java.nio.file.*;
import java.io.*;
/** Conservative attempted human edits, not proof of completed effects. Server thread only. */
final class HumanProtection {
 private static ProtectionLedger ledger;
 private static Path path;
 static void open(MinecraftServer server){
  ledger=new ProtectionLedger(200000);
  path=server.getWorldPath(LevelResource.ROOT).resolve("skylyn-human-touch.tsv");
  if(!Files.exists(path))return;
  try(var reader=Files.newBufferedReader(path)){
   String line;
   while((line=reader.readLine())!=null){
    if(line.equals("SATURATED")){ledger.failClosed();break;}
    var a=line.split("\t",-1);
    if(a.length!=4)throw new IOException("invalid record");
    ledger.touch(new ProtectionLedger.Cell(a[0],Integer.parseInt(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3])));
    if(ledger.saturated())break;
   }
  }catch(IOException|RuntimeException ex){ledger.failClosed();}
 }
 private static ProtectionLedger.Cell cell(ServerLevel l,BlockPos p){return new ProtectionLedger.Cell(l.dimension().location().toString(),p.getX(),p.getY(),p.getZ());}
 static boolean protectedAt(ServerLevel l,BlockPos p){return ledger==null||ledger.protectedAt(cell(l,p));}
 static boolean protectedNear(ServerLevel l,BlockPos p){
  if(ledger==null||ledger.saturated())return true;
  if(ledger.empty())return false;
  String dimension=l.dimension().location().toString();
  for(int dx=-1;dx<=1;dx++)for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++)
    if(ledger.protectedAt(new ProtectionLedger.Cell(dimension,p.getX()+dx,p.getY()+dy,p.getZ()+dz)))return true;
  return false;
 }
 static void touch(ServerLevel l,BlockPos p){
  if(ledger==null)return;
  var c=cell(l,p);if(ledger.protectedAt(c))return;
  ledger.touch(c);
  String line=ledger.saturated()?"SATURATED":c.world()+"\t"+c.x()+"\t"+c.y()+"\t"+c.z();
  try(var channel=java.nio.channels.FileChannel.open(path,StandardOpenOption.CREATE,StandardOpenOption.WRITE,StandardOpenOption.APPEND)){
   var bytes=java.nio.ByteBuffer.wrap((line+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
   while(bytes.hasRemaining())channel.write(bytes);
   channel.force(true);
  }
  catch(IOException|RuntimeException ex){ledger.failClosed();}
 }
 static void close(){ledger=null;path=null;}
}
