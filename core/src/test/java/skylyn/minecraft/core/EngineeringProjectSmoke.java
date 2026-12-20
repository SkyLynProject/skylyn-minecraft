package skylyn.minecraft.core;
import java.util.*;
import skylyn.minecraft.core.VoxelTerrain.Cell;

public final class EngineeringProjectSmoke {
 public static void main(String[] args){
   var a=new Cell(0,63,0);var b=a.offset(1,0,0);var c=a.offset(2,0,0);
   var wa=new EngineeringProject.Work(a,"dirt","cobble","cobble");
   var wb=new EngineeringProject.Work(b,"grass","cobble","cobble");
   var wc=new EngineeringProject.Work(c,"air","fence","fence");
   var project=new EngineeringProject(List.of(wa,wb,wc));var id=project.id();
   assert project.materials().equals(Map.of("cobble",2,"fence",1));
   assert !project.observed(UUID.randomUUID(),a,"dirt","cobble",1);
   assert !project.observed(id,a,"grass","cobble",1);
   assert !project.observed(id,a,"dirt","cobble",0);
   assert !project.observed(id,a,"dirt","air",1);
   assert project.observed(id,a,"dirt","cobble",1);
   assert !project.observed(id,a,"dirt","cobble",1);
   assert !project.accepted()&&!project.terminal();
   assert project.materials().equals(Map.of("cobble",1,"fence",1));
   assert project.block(id,b,EngineeringProject.State.INVALIDATED);
   assert !project.observed(id,b,"grass","cobble",1);
   assert project.block(id,c,EngineeringProject.State.UNCONFIRMED);
   assert project.terminal()&&!project.accepted()&&project.materials().isEmpty();
   assert !project.block(id,a,EngineeringProject.State.UNCONFIRMED);
   var success=new EngineeringProject(List.of(wa,wb));
   assert success.observed(success.id(),b,"grass","cobble",1);
   assert success.observed(success.id(),a,"dirt","cobble",1);
   assert success.accepted()&&success.terminal();
   assert success.audit(Map.of(a,"cobble")).equals(new EngineeringProject.Audit(1,0,1));
   assert success.audit(Map.of(a,"air",b,"cobble")).equals(new EngineeringProject.Audit(1,1,0));
   assert success.accepted(); // later observation is not a rewritten historical receipt

   boolean duplicate=false;try{new EngineeringProject(List.of(wa,wa));}catch(IllegalArgumentException ex){duplicate=true;}
   assert duplicate;
   System.out.println("PASS: independent engineering identity, exact before/after and debit, material budget, partial completion, invalidation and unknown-effect isolation");
 }
}
