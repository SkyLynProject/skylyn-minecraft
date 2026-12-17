package skylyn.minecraft.host;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.SimpleContainer;
import skylyn.minecraft.core.TransferEvidence;
/** Exact one-item transfer from explicitly designated source; no movement or container access. */
final class OfferedResource {
 static boolean visible(SkyLynMod.Actor a,ServerLevel l,ItemEntity e){
  return a.isAlive()&&a.level()==l&&e.level()==l&&e.isAlive()&&!e.isRemoved()&&l.getEntity(e.getUUID())==e
    &&a.distanceToSqr(e)<=2.25&&a.hasLineOfSight(e)&&!e.hasPickUpDelay()
    &&e.getOwner()==null&&!e.saveWithoutId(new net.minecraft.nbt.CompoundTag()).contains("Owner");
 }
 static boolean valid(SkyLynMod.Actor a,ServerLevel l,ItemEntity e,ItemStack expected){
  return visible(a,l,e)&&ItemStack.matches(e.getItem(),expected)&&FoodExecution.inspect(a,0,e.getItem()).isPresent();
 }
 private static int count(SimpleContainer inv,ItemStack exemplar){
  int n=0;for(int i=0;i<inv.getContainerSize();i++){var s=inv.getItem(i);if(!s.isEmpty()&&ItemStack.isSameItemSameComponents(s,exemplar))n+=s.getCount();}return n;
 }
 static boolean capacity(SkyLynMod.Actor a,ItemStack expected){
  return a.inventory().stage().addItem(expected.copyWithCount(1)).isEmpty();
 }
 static String transfer(SkyLynMod.Actor a,ServerLevel l,ItemEntity e,ItemStack expected){
  if(!valid(a,l,e,expected))return "STALE_SOURCE";
  var staged=a.inventory().stage();int before=count(staged,expected);int sourceBefore=e.getItem().getCount();
  if(!staged.addItem(expected.copyWithCount(1)).isEmpty())return "INVENTORY_FULL";
  var left=expected.copy();left.shrink(1);
  if(TransferEvidence.verify(sourceBefore,left.getCount(),before,count(staged,expected),1).status()!=TransferEvidence.Status.CONFIRMED)return "PLAN_REJECTED";
  // Native entity and inventory writes are not atomic. Any uncertainty blocks further execution.
  a.inventory().commit(staged);
  if(left.isEmpty())e.discard();else e.setItem(left);
  int after=e.isRemoved()?0:e.getItem().getCount();
  if(!e.isRemoved()&&!ItemStack.matches(e.getItem(),left))return "TRANSFER_UNCONFIRMED";
  return TransferEvidence.verify(sourceBefore,after,before,count(a.inventory().stage(),expected),1).status()==TransferEvidence.Status.CONFIRMED?"TRANSFER_OBSERVED":"TRANSFER_UNCONFIRMED";
 }
}
