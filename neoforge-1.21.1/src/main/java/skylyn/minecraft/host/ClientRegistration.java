package skylyn.minecraft.host;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import skylyn.minecraft.core.ActionPresentation;

/** All presentation is driven by actual server-side actions and vanilla equipment packets. */
@EventBusSubscriber(modid="skylyn_minecraft",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class ClientRegistration {
 @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
   e.registerEntityRenderer(SkyLynMod.ACTOR.get(),WorkerRenderer::new);
 }
 private static final class WorkerRenderer extends MobRenderer<SkyLynMod.Actor,WorkerModel> {
   WorkerRenderer(EntityRendererProvider.Context ctx){
     super(ctx,new WorkerModel(ctx.bakeLayer(ModelLayers.PLAYER)),0.5f);
     addLayer(new WorkerHands(this,ctx));
     addLayer(new HumanoidArmorLayer<SkyLynMod.Actor,WorkerModel,HumanoidModel<SkyLynMod.Actor>>(
       this,new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
       new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),ctx.getModelManager()));
   }
   @Override public ResourceLocation getTextureLocation(SkyLynMod.Actor actor){
     return ResourceLocation.fromNamespaceAndPath("skylyn_minecraft",
       "textures/entity/worker_"+Math.floorMod(actor.getUUID().hashCode(),4)+".png");
   }
 }
 private static final class WorkerModel extends PlayerModel<SkyLynMod.Actor> {
   WorkerModel(ModelPart root){super(root,false);}
   @Override public void setupAnim(SkyLynMod.Actor a,float limbSwing,float limbAmount,float age,float yaw,float pitch){
     var action=a.visualAction();
     boolean right=a.getMainArm()==HumanoidArm.RIGHT;
     ItemStack main=action==ActionPresentation.IDLE?a.getMainHandItem():a.visualItem();
     var activePose=main.isEmpty()?ArmPose.EMPTY:ArmPose.ITEM;
     var offPose=a.getOffhandItem().isEmpty()?ArmPose.EMPTY:ArmPose.ITEM;
     if(a.isUsingItem()&&a.getUsedItemHand()==net.minecraft.world.InteractionHand.OFF_HAND&&a.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD))offPose=ArmPose.BLOCK;
     rightArmPose=right?activePose:offPose;leftArmPose=right?offPose:activePose;
     body.yRot=0;rightArm.zRot=0;leftArm.zRot=0;
     super.setupAnim(a,limbSwing,limbAmount,age,yaw,pitch);
     ModelPart active=right?rightArm:leftArm,off=right?leftArm:rightArm;
     float direction=right?1f:-1f;
     // Explicit pose from authoritative synchronized action; independent of native swing update timing.
     var work=skylyn.minecraft.core.ActionPose.at(action,a.presentationAge(age));
     if(work!=null){
       active.xRot=work.mainX();active.yRot=work.mainY()*direction;active.zRot=.12f*direction;
       off.xRot=work.otherX();body.yRot=work.bodyYaw()*direction;
       head.xRot=Math.max(-1.5f,Math.min(1.5f,head.xRot+work.headPitch()));
       jacket.copyFrom(body);hat.copyFrom(head);
     }
     rightSleeve.copyFrom(rightArm);leftSleeve.copyFrom(leftArm);
   }
 }
 private static final class WorkerHands extends ItemInHandLayer<SkyLynMod.Actor,WorkerModel> {
   WorkerHands(WorkerRenderer renderer,EntityRendererProvider.Context ctx){super(renderer,ctx.getItemInHandRenderer());}
   @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,SkyLynMod.Actor a,
                                float limbSwing,float limbAmount,float partialTick,float age,float yaw,float pitch){
     if(a.visualAction()==ActionPresentation.IDLE){super.render(pose,buffers,light,a,limbSwing,limbAmount,partialTick,age,yaw,pitch);return;}
     // True equipment remains authoritative. This read-only display stack cannot be dropped or used.
     boolean right=a.getMainArm()==HumanoidArm.RIGHT;
     ItemStack r=right?a.visualItem():a.getOffhandItem(),l=right?a.getOffhandItem():a.visualItem();
     pose.pushPose();
     renderArmWithItem(a,r,ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,HumanoidArm.RIGHT,pose,buffers,light);
     renderArmWithItem(a,l,ItemDisplayContext.THIRD_PERSON_LEFT_HAND,HumanoidArm.LEFT,pose,buffers,light);
     pose.popPose();
   }
 }
}
