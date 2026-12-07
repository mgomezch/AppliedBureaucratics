package com.gtnewhorizons.appliedbureaucratics.mixins.early;

import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.ModelVillager;
import net.minecraft.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnewhorizons.appliedbureaucratics.workforce.EntityWorkstationMount;

/// A villager at a workstation sits, legs forward. See Note [Seated workers sit].
@Mixin(ModelVillager.class)
public abstract class MixinModelVillager_Seated {

    @Shadow
    public ModelRenderer rightVillagerLeg;
    @Shadow
    public ModelRenderer leftVillagerLeg;

    @Inject(method = "setRotationAngles", at = @At("TAIL"))
    private void ab$sitAtWork(float limbSwing, float limbSwingAmount, float age, float yaw, float pitch, float scale,
        Entity entity, CallbackInfo ci) {
        if (entity != null && entity.ridingEntity instanceof EntityWorkstationMount) {
            this.rightVillagerLeg.rotateAngleX = EntityWorkstationMount.LEG_PITCH;
            this.leftVillagerLeg.rotateAngleX = EntityWorkstationMount.LEG_PITCH;
            this.rightVillagerLeg.rotateAngleY = EntityWorkstationMount.LEG_SPREAD;
            this.leftVillagerLeg.rotateAngleY = -EntityWorkstationMount.LEG_SPREAD;
        }
    }
}
