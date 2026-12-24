package skylyn.minecraft.core;
import skylyn.minecraft.core.VoxelTerrain.Cell;
public final class SurveyRetryMemoryTest{
 public static void main(String[] args){
  var memory=new SurveyRetryMemory();
  var a=new Cell(0,64,0);var peer=new Cell(3,64,3);var other=new Cell(4,64,0);
  assert memory.allowed(a,10)&&memory.allowed(peer,10);
  memory.failed(a,10);
  assert !memory.allowed(a,11)&&!memory.allowed(peer,11);
  assert memory.allowed(other,11);
  assert memory.allowed(a,210)&&memory.allowed(peer,210);
 }
}
