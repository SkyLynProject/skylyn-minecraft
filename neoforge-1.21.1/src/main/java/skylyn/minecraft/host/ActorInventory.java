package skylyn.minecraft.host;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ShieldItem;
import skylyn.minecraft.core.InventorySnapshot;
import java.util.*;
/** Server-owned storage; vanilla stack merging preserves components. */
final class ActorInventory {
 private final SimpleContainer items=new SimpleContainer(36);
 private static int nutrition(ItemStack s){
   if(s.is(net.minecraft.world.item.Items.BREAD))return 5;
   if(s.is(net.minecraft.world.item.Items.APPLE)||s.is(net.minecraft.world.item.Items.CARROT))return 4;
   if(s.is(net.minecraft.world.item.Items.POTATO))return 1;
   if(s.is(net.minecraft.world.item.Items.COOKED_BEEF))return 8;
   return 0;
 }
 boolean hasFood(){for(int i=0;i<items.getContainerSize();i++)if(nutrition(items.getItem(i))>0)return true;return false;}
 int eatFood(){for(int i=0;i<items.getContainerSize();i++){int n=nutrition(items.getItem(i));if(n>0){items.removeItem(i,1);return n;}}return 0;}
 void take(net.minecraft.world.item.Item item,int count){for(int i=0;i<items.getContainerSize()&&count>0;i++)if(items.getItem(i).is(item)){int n=Math.min(count,items.getItem(i).getCount());items.removeItem(i,n);count-=n;}}
 boolean deposit(net.minecraft.world.Container chest){
   for(var item:java.util.List.of(net.minecraft.world.item.Items.OAK_LOG,net.minecraft.world.item.Items.OAK_PLANKS,net.minecraft.world.item.Items.COBBLESTONE)){
     int total=0;for(int i=0;i<items.getContainerSize();i++)if(items.getItem(i).is(item))total+=items.getItem(i).getCount();
     if(total<=16)continue;
     for(int i=0;i<items.getContainerSize();i++){var stack=items.getItem(i);if(!stack.is(item))continue;
       for(int j=0;j<chest.getContainerSize();j++){var dest=chest.getItem(j);if(!dest.isEmpty()||!chest.canPlaceItem(j,stack))continue;
         int n=Math.min(total-16,stack.getCount());chest.setItem(j,stack.copyWithCount(n));items.removeItem(i,n);chest.setChanged();return true;
       }
     }
   }return false;
 }
 /** Copy for presentation only; no inventory mutation or equipment insertion. */
 ItemStack presentationStack(String key){
   for(int i=0;i<items.getContainerSize();i++){var s=items.getItem(i);if(!s.isEmpty()&&BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(key))return s.copyWithCount(1);}
   return ItemStack.EMPTY;
 }
 ItemStack insert(ItemStack input){return items.addItem(input.copy());}
 SimpleContainer stage(){
   var copy=new SimpleContainer(items.getContainerSize());
   for(int i=0;i<items.getContainerSize();i++)copy.setItem(i,items.getItem(i).copy());
   return copy;
 }
 void commit(SimpleContainer staged){
   for(int i=0;i<items.getContainerSize();i++)items.setItem(i,staged.getItem(i).copy());
 }
 static boolean plainBow(ItemStack s){
   if(!s.is(net.minecraft.world.item.Items.BOW)||!s.isDamageableItem()||s.getDamageValue()>=s.getMaxDamage())return false;
   var plain=new ItemStack(net.minecraft.world.item.Items.BOW);plain.setDamageValue(s.getDamageValue());
   return ItemStack.matches(plain,s);
 }
 boolean hasPlainBow(SkyLynMod.Actor actor){
   if(plainBow(actor.getMainHandItem()))return true;
   for(int i=0;i<items.getContainerSize();i++)if(plainBow(items.getItem(i)))return true;
   return false;
 }
 boolean bowReady(SkyLynMod.Actor actor){
   boolean bow=plainBow(actor.getMainHandItem()),ammo=false;
   for(int i=0;i<items.getContainerSize();i++){
     var s=items.getItem(i);bow|=plainBow(s);
     ammo|=s.is(net.minecraft.world.item.Items.ARROW)&&s.getComponentsPatch().isEmpty();
   }
   return bow&&ammo;
 }
 boolean stowBow(SkyLynMod.Actor actor){
   var bow=actor.getMainHandItem();
   if(!plainBow(bow))return false;
   var staged=stage();if(!staged.addItem(bow.copy()).isEmpty())return false;
   commit(staged);if(!StorageExecution.same(staged,stage()))return false;
   actor.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
   return actor.getMainHandItem().isEmpty();
 }
 boolean equipBow(SkyLynMod.Actor actor){
   if(plainBow(actor.getMainHandItem()))return true;
   var staged=stage();
   int slot=-1;
   for(int i=0;i<staged.getContainerSize();i++)if(plainBow(staged.getItem(i))){slot=i;break;}
   if(slot<0)return false;
   var bow=staged.removeItem(slot,1);var old=actor.getMainHandItem().copy();
   if(!old.isEmpty()&&!staged.addItem(old).isEmpty())return false;
   commit(staged);if(!StorageExecution.same(staged,stage()))return false;
   actor.setItemSlot(EquipmentSlot.MAINHAND,bow);actor.setGuaranteedDrop(EquipmentSlot.MAINHAND);
   return ItemStack.matches(actor.getMainHandItem(),bow);
 }
 /** Restore a real equipped pick to the inventory-only mining backend before selection. */
 boolean stowIronPick(SkyLynMod.Actor actor){
   var hand=actor.getMainHandItem().copy();
   if(!hand.is(net.minecraft.world.item.Items.IRON_PICKAXE))return true;
   if(actor.isUsingItem())return false;
   var initial=stage();var staged=stage();
   if(!staged.addItem(hand.copy()).isEmpty()||!StorageExecution.same(initial,stage())||!ItemStack.matches(hand,actor.getMainHandItem()))return false;
   commit(staged);if(!StorageExecution.same(staged,stage()))return false;
   actor.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
   return actor.getMainHandItem().isEmpty()&&StorageExecution.same(staged,stage());
 }
 /** Move the actual iron pick into MAINHAND. No cloned presentation stack.
  * Only called at a safe settlement decision/task boundary. */
 boolean equipIronPick(SkyLynMod.Actor actor){
   if(actor.isUsingItem()||!actor.isAlive()||actor.isRemoved())return false;
   var current=actor.getMainHandItem().copy();
   if(current.is(net.minecraft.world.item.Items.IRON_PICKAXE)&&MiningSession.supportedTool(current))return true;
   var initial=stage();var staged=stage();int slot=-1;
   for(int i=0;i<staged.getContainerSize();i++){
     var candidate=staged.getItem(i);
     if(candidate.is(net.minecraft.world.item.Items.IRON_PICKAXE)&&MiningSession.supportedTool(candidate)
        &&(slot<0||candidate.getMaxDamage()-candidate.getDamageValue()>staged.getItem(slot).getMaxDamage()-staged.getItem(slot).getDamageValue()))slot=i;
   }
   if(slot<0)return false;
   var pick=staged.removeItem(slot,1);
   if(!current.isEmpty()&&!staged.addItem(current.copy()).isEmpty())return false;
   if(!StorageExecution.same(initial,stage())||!ItemStack.matches(current,actor.getMainHandItem()))return false;
   var trace=TechChainTrace.capture(actor);
   commit(staged);if(!StorageExecution.same(staged,stage()))return false;
   actor.setItemSlot(EquipmentSlot.MAINHAND,pick);actor.setGuaranteedDrop(EquipmentSlot.MAINHAND);
   boolean confirmed=ItemStack.matches(actor.getMainHandItem(),pick)&&StorageExecution.same(staged,stage());
   if(confirmed)TechChainTrace.emit(actor,"EQUIP_IRON",trace,"source_slot",slot,"item","minecraft:iron_pickaxe");
   return confirmed;
 }
 boolean equipWeapon(SkyLynMod.Actor actor,int slot){
   if(slot<0||slot>=items.getContainerSize())return false;
   var staged=stage();var candidate=staged.getItem(slot);
   if(candidate.isEmpty()||!candidate.is(ItemTags.SWORDS)&&!candidate.is(ItemTags.AXES))return false;
   var weapon=staged.removeItem(slot,1);
   if(weapon.isEmpty())return false;
   var current=actor.getItemBySlot(EquipmentSlot.MAINHAND).copy();
   if(!current.isEmpty()&&!staged.addItem(current).isEmpty())return false;
   commit(staged);if(!StorageExecution.same(staged,stage()))return false;
   actor.setItemSlot(EquipmentSlot.MAINHAND,weapon);actor.setGuaranteedDrop(EquipmentSlot.MAINHAND);
   return ItemStack.matches(actor.getItemBySlot(EquipmentSlot.MAINHAND),weapon);
 }
 /** Choose a real known sword, including the currently equipped one.
  * Tier preference is a vanilla heuristic, not exact effective damage or enchantment valuation. */
 boolean selectMeleeWeapon(SkyLynMod.Actor actor){
   var hand=actor.getMainHandItem();
   if(!hand.isEmpty()&&hand.is(net.minecraft.tags.ItemTags.SWORDS)&&skylyn.minecraft.core.EquipmentAdvisor.tier(BuiltInRegistries.ITEM.getKey(hand.getItem()).toString())==0)return false;
   var options=new ArrayList<skylyn.minecraft.core.EquipmentAdvisor.Weapon>();
   for(int i=-1;i<items.getContainerSize();i++){
     var stack=i<0?actor.getMainHandItem():items.getItem(i);
     if(stack.isEmpty()||!stack.is(ItemTags.SWORDS)||!stack.isDamageableItem())continue;
     String key=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
     int maximum=stack.getMaxDamage(),remaining=Math.max(0,maximum-stack.getDamageValue());
     if(maximum>0)options.add(new skylyn.minecraft.core.EquipmentAdvisor.Weapon(i,key,remaining,maximum));
   }
   var best=skylyn.minecraft.core.EquipmentAdvisor.choose(options);
   return best.isPresent()&&best.get().slot()>=0&&equipWeapon(actor,best.get().slot());
 }
 boolean equipReplacementWeapon(SkyLynMod.Actor actor){
   if(!actor.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty())return false;
   int best=-1;long bestRemaining=-1;boolean bestSword=false;
   for(int slot=0;slot<items.getContainerSize();slot++){
     var stack=items.getItem(slot);
     if(stack.isEmpty()||!stack.is(ItemTags.SWORDS)&&!stack.is(ItemTags.AXES))continue;
     long remaining=stack.isDamageableItem()?Math.max(0,stack.getMaxDamage()-stack.getDamageValue()):Long.MAX_VALUE;
     boolean sword=stack.is(ItemTags.SWORDS);
     if(remaining>0&&(remaining>bestRemaining||remaining==bestRemaining&&sword&&!bestSword)){
       best=slot;bestRemaining=remaining;bestSword=sword;
     }
   }
   return best>=0&&equipWeapon(actor,best);
 }
 boolean equipArmor(SkyLynMod.Actor actor,int inventorySlot){
   if(inventorySlot<0||inventorySlot>=items.getContainerSize())return false;
   var staged=stage();var candidate=staged.getItem(inventorySlot);
   if(candidate.isEmpty())return false;
   var equipmentSlot=actor.getEquipmentSlotForItem(candidate);
   if(!isArmorSlot(equipmentSlot)||!candidate.canEquip(equipmentSlot,actor))return false;
   var armor=staged.removeItem(inventorySlot,1);
   if(armor.isEmpty())return false;
   var current=actor.getItemBySlot(equipmentSlot).copy();
   if(!current.isEmpty()&&!staged.addItem(current).isEmpty())return false;
   commit(staged);if(!StorageExecution.same(staged,stage()))return false;
   actor.setItemSlot(equipmentSlot,armor);actor.setGuaranteedDrop(equipmentSlot);
   return ItemStack.matches(actor.getItemBySlot(equipmentSlot),armor);
 }
 boolean equipShield(SkyLynMod.Actor actor,int inventorySlot){
   if(inventorySlot<0||inventorySlot>=items.getContainerSize())return false;
   var staged=stage();var candidate=staged.getItem(inventorySlot);
   if(candidate.isEmpty()||!(candidate.getItem() instanceof ShieldItem)
       ||actor.getEquipmentSlotForItem(candidate)!=EquipmentSlot.OFFHAND||!candidate.canEquip(EquipmentSlot.OFFHAND,actor))return false;
   var shield=staged.removeItem(inventorySlot,1);
   if(shield.isEmpty())return false;
   var current=actor.getItemBySlot(EquipmentSlot.OFFHAND).copy();
   if(!current.isEmpty()&&!staged.addItem(current).isEmpty())return false;
   commit(staged);if(!StorageExecution.same(staged,stage()))return false;
   actor.setItemSlot(EquipmentSlot.OFFHAND,shield);actor.setGuaranteedDrop(EquipmentSlot.OFFHAND);
   return ItemStack.matches(actor.getItemBySlot(EquipmentSlot.OFFHAND),shield);
 }
 boolean equipReplacementShield(SkyLynMod.Actor actor){
   if(!actor.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty())return false;
   int best=-1;long bestRemaining=-1;
   for(int inventorySlot=0;inventorySlot<items.getContainerSize();inventorySlot++){
     var stack=items.getItem(inventorySlot);
     if(stack.isEmpty()||!(stack.getItem() instanceof ShieldItem)
         ||actor.getEquipmentSlotForItem(stack)!=EquipmentSlot.OFFHAND||!stack.canEquip(EquipmentSlot.OFFHAND,actor))continue;
     long remaining=stack.isDamageableItem()?Math.max(0,stack.getMaxDamage()-stack.getDamageValue()):Long.MAX_VALUE;
     if(remaining>bestRemaining){best=inventorySlot;bestRemaining=remaining;}
   }
   return best>=0&&equipShield(actor,best);
 }
 int fillMissingArmor(SkyLynMod.Actor actor){
   int equipped=0;
   for(var equipmentSlot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET)){
     if(!actor.getItemBySlot(equipmentSlot).isEmpty())continue;
     int best=-1;long bestRemaining=-1;
     for(int inventorySlot=0;inventorySlot<items.getContainerSize();inventorySlot++){
       var stack=items.getItem(inventorySlot);
       if(stack.isEmpty()||actor.getEquipmentSlotForItem(stack)!=equipmentSlot||!stack.canEquip(equipmentSlot,actor))continue;
       long remaining=stack.isDamageableItem()?Math.max(0,stack.getMaxDamage()-stack.getDamageValue()):Long.MAX_VALUE;
       if(remaining>bestRemaining){best=inventorySlot;bestRemaining=remaining;}
     }
     if(best>=0&&equipArmor(actor,best))equipped++;
   }
   return equipped;
 }
 private static long remaining(ItemStack stack){
   return stack.isEmpty()?0:stack.isDamageableItem()?Math.max(0,stack.getMaxDamage()-stack.getDamageValue()):Long.MAX_VALUE;
 }
 int maintainProtection(SkyLynMod.Actor actor){
   if(actor.isUsingItem())return 0;
   int equipped=fillMissingArmor(actor);
   if(equipReplacementShield(actor))equipped++;
   for(var slot:List.of(EquipmentSlot.OFFHAND,EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET)){
     var current=actor.getItemBySlot(slot);
     if(current.isEmpty()||remaining(current)>=8)continue;
     if(slot==EquipmentSlot.OFFHAND&&!(current.getItem() instanceof ShieldItem)||slot!=EquipmentSlot.OFFHAND&&!(current.getItem() instanceof net.minecraft.world.item.ArmorItem))continue;
     int best=-1;long bestRemaining=7;
     for(int i=0;i<items.getContainerSize();i++){
       var stack=items.getItem(i);
       if(stack.getItem()!=current.getItem()||actor.getEquipmentSlotForItem(stack)!=slot||!stack.canEquip(slot,actor))continue;
       long left=remaining(stack);if(left>bestRemaining){best=i;bestRemaining=left;}
     }
     if(best>=0&&(slot==EquipmentSlot.OFFHAND?equipShield(actor,best):equipArmor(actor,best)))equipped++;
   }
   return equipped;
 }
 int missingArmorSlots(SkyLynMod.Actor actor){
   int missing=0;
   for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))
     if(actor.getItemBySlot(slot).isEmpty())missing++;
   return missing;
 }
 private static boolean isArmorSlot(EquipmentSlot slot){
   return slot==EquipmentSlot.HEAD||slot==EquipmentSlot.CHEST||slot==EquipmentSlot.LEGS||slot==EquipmentSlot.FEET;
 }
 String equipmentSummary(SkyLynMod.Actor actor){
   return "mainhand="+stackSummary(actor.getItemBySlot(EquipmentSlot.MAINHAND))
       +" offhand="+stackSummary(actor.getItemBySlot(EquipmentSlot.OFFHAND))
       +" armor={head="+stackSummary(actor.getItemBySlot(EquipmentSlot.HEAD))
       +",chest="+stackSummary(actor.getItemBySlot(EquipmentSlot.CHEST))
       +",legs="+stackSummary(actor.getItemBySlot(EquipmentSlot.LEGS))
       +",feet="+stackSummary(actor.getItemBySlot(EquipmentSlot.FEET))+"}";
 }
 private static String stackSummary(ItemStack stack){
   if(stack.isEmpty())return "empty";
   String id=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
   return stack.getCount()+"x"+id+(stack.isDamageableItem()?" damage="+stack.getDamageValue()+"/"+stack.getMaxDamage():"");
 }
 ItemStack toolAt(int slot){return items.getItem(slot).copy();}
 boolean sameTool(int slot,ItemStack expected){return ItemStack.matches(items.getItem(slot),expected);}
 void wearTool(int slot,ItemStack expected){
   if(!sameTool(slot,expected))throw new IllegalStateException("tool changed");
   var stack=items.getItem(slot);
   if(stack.isDamageableItem()){
     int damage=stack.getDamageValue()+1;
     if(damage>=stack.getMaxDamage())stack.shrink(1);else stack.setDamageValue(damage);
     items.setChanged();
   }
 }
 InventorySnapshot snapshot(){
   var slots=new ArrayList<InventorySnapshot.Slot>();
   for(int i=0;i<items.getContainerSize();i++){
     var s=items.getItem(i);
     if(!s.isEmpty())slots.add(new InventorySnapshot.Slot(i,BuiltInRegistries.ITEM.getKey(s.getItem()).toString(),s.getCount(),s.getMaxStackSize()));
   }
   return new InventorySnapshot(slots);
 }
 private record AssetCache(ItemStack stack,skylyn.minecraft.core.OrganizationKnowledge.Slot observation){}
 private final Map<String,AssetCache> assetCache=new HashMap<>();
 private void assetSlot(List<skylyn.minecraft.core.OrganizationKnowledge.Slot> result,String location,ItemStack stack,HolderLookup.Provider registries){
   if(stack.isEmpty()){assetCache.remove(location);return;}
   var cached=assetCache.get(location);
   if(cached!=null&&ItemStack.matches(cached.stack(),stack)){result.add(cached.observation());return;}
   var detail=skylyn.minecraft.core.OrganizationKnowledge.Detail.PLAIN;String data="";
   if(!stack.getComponentsPatch().isEmpty()){
     try{
       String encoded=stack.save(registries).toString();
       if(encoded.length()<=skylyn.minecraft.core.OrganizationKnowledge.MAX_DETAIL){detail=skylyn.minecraft.core.OrganizationKnowledge.Detail.ENCODED;data=encoded;}
       else{
         detail=skylyn.minecraft.core.OrganizationKnowledge.Detail.OMITTED;
         data=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(encoded.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
       }
     }catch(RuntimeException|java.security.NoSuchAlgorithmException ex){detail=skylyn.minecraft.core.OrganizationKnowledge.Detail.UNAVAILABLE;data="";}
   }
   var observed=new skylyn.minecraft.core.OrganizationKnowledge.Slot(location,BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
     stack.getCount(),stack.getDamageValue(),stack.getMaxDamage(),detail,data);
   assetCache.put(location,new AssetCache(stack.copy(),observed));result.add(observed);
 }
 List<skylyn.minecraft.core.OrganizationKnowledge.Slot> assetSlots(SkyLynMod.Actor actor,HolderLookup.Provider registries){
   var result=new ArrayList<skylyn.minecraft.core.OrganizationKnowledge.Slot>();
   for(int i=0;i<items.getContainerSize();i++)assetSlot(result,"inventory:"+i,items.getItem(i),registries);
   for(var slot:EquipmentSlot.values())assetSlot(result,"equipment:"+slot.name(),actor.getItemBySlot(slot),registries);
   return List.copyOf(result);
 }
 void save(CompoundTag tag,HolderLookup.Provider registries){
   for(int i=0;i<items.getContainerSize();i++){
     var s=items.getItem(i);if(!s.isEmpty())tag.put("Slot"+i,s.save(registries));
   }
 }
 void load(CompoundTag tag,HolderLookup.Provider registries){
   items.clearContent();
   for(int i=0;i<items.getContainerSize();i++)if(tag.contains("Slot"+i))
     items.setItem(i,ItemStack.parseOptional(registries,tag.getCompound("Slot"+i)));
 }
 void drop(SkyLynMod.Actor actor){
   for(int i=0;i<items.getContainerSize();i++){
     var stack=items.removeItemNoUpdate(i);
     if(!stack.isEmpty())actor.spawnAtLocation(stack);
   }
 }
}
