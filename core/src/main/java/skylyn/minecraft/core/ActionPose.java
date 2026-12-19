package skylyn.minecraft.core;
/** Model-only kinematics in radians; never a source of game actions. Age is time since a synced action pulse. */
public final class ActionPose {
 public record Pose(float mainX,float mainY,float otherX,float headPitch,float bodyYaw){}
 public static Pose at(ActionPresentation action,float age){
   float t=Math.max(0,age);
   float cycle=(action==ActionPresentation.MINE||action==ActionPresentation.EAT)?(float)(.5-.5*Math.cos(t*Math.PI/4)):(float)Math.sin(Math.PI*Math.min(1,t/8));
   return switch(action){
     case MINE -> new Pose(-.45f-1.65f*cycle,-.17f,-.18f,.22f,.14f*cycle);
     case ATTACK -> new Pose(-.35f-1.8f*cycle,-.55f*cycle,-.22f,.04f,.30f*cycle);
     case CRAFT, SMELT, TRANSFER -> new Pose(-.85f-.45f*cycle,-.32f,-.9f+.18f*cycle,.28f,.04f);
     case PICKUP, HARVEST -> new Pose(-.95f-.49f*cycle,-.12f,-.35f,.42f,.08f);
     case PLACE -> new Pose(-1.10f-.55f*cycle,-.12f,-.28f,.20f,.05f);
     case EAT -> new Pose(-1.85f+.14f*cycle,-.55f,-.25f,.10f,0);
     case IDLE -> null;
   };
 }
}
