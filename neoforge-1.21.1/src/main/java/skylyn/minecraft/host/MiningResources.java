package skylyn.minecraft.host;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
/** Deliberately conservative vanilla natural-source subset. Predicted output is not credited loot. */
final class MiningResources {
 static String mineral(BlockState s){
  if(s.is(Blocks.STONE)||s.is(Blocks.COBBLESTONE))return "minecraft:cobblestone";
  if(s.is(Blocks.DEEPSLATE)||s.is(Blocks.COBBLED_DEEPSLATE))return "minecraft:cobbled_deepslate";
  if(s.is(Blocks.COAL_ORE)||s.is(Blocks.DEEPSLATE_COAL_ORE))return "minecraft:coal";
  if(s.is(Blocks.IRON_ORE)||s.is(Blocks.DEEPSLATE_IRON_ORE))return "minecraft:raw_iron";
  if(s.is(Blocks.COPPER_ORE)||s.is(Blocks.DEEPSLATE_COPPER_ORE))return "minecraft:raw_copper";
  if(s.is(Blocks.GOLD_ORE)||s.is(Blocks.DEEPSLATE_GOLD_ORE))return "minecraft:raw_gold";
  if(s.is(Blocks.DIAMOND_ORE)||s.is(Blocks.DEEPSLATE_DIAMOND_ORE))return "minecraft:diamond";
  if(s.is(Blocks.REDSTONE_ORE)||s.is(Blocks.DEEPSLATE_REDSTONE_ORE))return "minecraft:redstone";
  if(s.is(Blocks.LAPIS_ORE)||s.is(Blocks.DEEPSLATE_LAPIS_ORE))return "minecraft:lapis_lazuli";
  return null;
 }
 /** Extra natural rock variants for exact planned mine cells only. Not ordinary
  * resource sources, general terrain clearing, or escape material. */
 static String plannedRockOutput(BlockState s){
   if(s.hasBlockEntity()||!s.getFluidState().isEmpty())return null;
   if(s.is(Blocks.DIORITE))return "minecraft:diorite";
   if(s.is(Blocks.GRANITE))return "minecraft:granite";
   if(s.is(Blocks.ANDESITE))return "minecraft:andesite";
   return null;
 }
 static boolean escapeRock(BlockState s){
   return !s.hasBlockEntity()&&s.getFluidState().isEmpty()&&(s.is(Blocks.STONE)||s.is(Blocks.DEEPSLATE)||s.is(Blocks.NETHERRACK)||s.is(Blocks.END_STONE));
 }
 static String terrain(BlockState s){
   if(s.hasBlockEntity()||!s.getFluidState().isEmpty())return null;
   if(s.is(Blocks.GRASS_BLOCK)||s.is(Blocks.DIRT))return "minecraft:dirt";
   if(s.is(Blocks.COARSE_DIRT))return "minecraft:coarse_dirt";
   if(s.is(Blocks.NETHERRACK))return "minecraft:netherrack";
   if(s.is(Blocks.END_STONE))return "minecraft:end_stone";
   if(s.is(Blocks.STONE)||s.is(Blocks.COBBLESTONE))return "minecraft:cobblestone";
   if(s.is(Blocks.DEEPSLATE)||s.is(Blocks.COBBLED_DEEPSLATE))return "minecraft:cobbled_deepslate";
   return null;
 }
 static boolean excavation(BlockState s){return !s.hasBlockEntity()&&(terrain(s)!=null||clearance(s));}
 static boolean clearance(BlockState s){
  return !s.hasBlockEntity()&&BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("minecraft")&&
    (s.is(Blocks.DIRT)||s.is(BlockTags.LEAVES)&&s.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)&&!s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT));
 }
 static boolean allowed(BlockState s){return !s.hasBlockEntity()&&BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals("minecraft")&&(s.is(BlockTags.LOGS)||mineral(s)!=null);}
}
