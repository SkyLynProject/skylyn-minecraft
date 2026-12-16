package skylyn.minecraft.host;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.resources.ResourceLocation;
@EventBusSubscriber(modid="skylyn_minecraft",bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class ClientRegistration {
 @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
   e.registerEntityRenderer(SkyLynMod.ACTOR.get(),ctx->new MobRenderer<SkyLynMod.Actor,HumanoidModel<SkyLynMod.Actor>>(ctx,new HumanoidModel<>(ctx.bakeLayer(ModelLayers.ZOMBIE)),0.5f){
     @Override public ResourceLocation getTextureLocation(SkyLynMod.Actor actor){
       return ResourceLocation.withDefaultNamespace("textures/entity/zombie/zombie.png");
     }
   });
 }
}
