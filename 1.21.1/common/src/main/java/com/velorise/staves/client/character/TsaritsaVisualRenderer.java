package com.velorise.staves.client.character;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.velorise.staves.client.ClientAuraRenderer;
import com.velorise.staves.client.ClientAuraTracker;
import com.velorise.staves.client.glider.WindGliderRenderer;
import com.velorise.staves.client.reaction.ElementalReactionBadgeRenderer;
import com.velorise.staves.item.ArcaneStaffItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class TsaritsaVisualRenderer {
    private TsaritsaVisualRenderer() {}
    private static final java.util.Map<Integer, float[]> TSARITSA_FP_CAM_SMOOTH = new java.util.concurrent.ConcurrentHashMap<>();
    private static final ResourceLocation TSARITSA_THRONE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/entity/tsaritsa_ice_throne.png");
    private static final ResourceLocation CRYO_ARROW_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/entity/projectiles/cryo_arrow.png");
    private static final ResourceLocation TSARITSA_SPEAR_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/item/tsaritsa_spear_in_hand.png");
    private static final ResourceLocation NETHERITE_TSARITSA_SPEAR_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/item/netherite_tsaritsa_spear_in_hand.png");
    private static final ResourceLocation[] TSARITSA_BOW_PULL_TEXTURES = new ResourceLocation[]{
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/item/tsaritsa_bow_in_hand_pulling_0.png"),
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/item/tsaritsa_bow_in_hand_pulling_1.png"),
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/item/tsaritsa_bow_in_hand_pulling_2.png")
    };
    private static final ResourceLocation[] NETHERITE_TSARITSA_BOW_PULL_TEXTURES = new ResourceLocation[]{
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/item/netherite_tsaritsa_bow_in_hand_pulling_0.png"),
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/item/netherite_tsaritsa_bow_in_hand_pulling_1.png"),
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "textures/item/netherite_tsaritsa_bow_in_hand_pulling_2.png")
    };
    private static com.velorise.staves.client.model.TsaritsaIceThroneModel<net.minecraft.world.entity.Entity> throneModel;

    private static com.velorise.staves.client.model.TsaritsaIceThroneModel<net.minecraft.world.entity.Entity> getOrBakeThroneModel() {
        if (throneModel == null) {
            throneModel = new com.velorise.staves.client.model.TsaritsaIceThroneModel<>(
                    com.velorise.staves.client.model.TsaritsaIceThroneModel.createBodyLayer().bakeRoot()
            );
        }
        return throneModel;
    }

    public static void clearClientCaches() {
        TSARITSA_FP_CAM_SMOOTH.clear();
    }

    public static boolean isTsaritsaPulling(LivingEntity entity, ItemStack stack) {
        if (entity == null || stack == null || stack.isEmpty()) return false;
        if (ArcaneStaffItem.getEffectiveKind(stack) != ArcaneStaffItem.Kind.TSARITSA_BOW) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || entity.getId() != mc.player.getId()) return false;
        if (ClientAuraTracker.isTsaritsaSpearStance(entity.getId())) return false;
        return ClientAuraTracker.localTsaritsaBowPullTicks > 0
                && (entity.getMainHandItem() == stack || entity.getOffhandItem() == stack);
    }

    public static float getTsaritsaPullProgress(LivingEntity entity, ItemStack stack) {
        if (!isTsaritsaPulling(entity, stack)) return 0.0F;
        return Mth.clamp(ClientAuraTracker.localTsaritsaBowPullTicks / 16.0F, 0.0F, 1.0F);
    }

    public static boolean renderHoldEChargeHud(GuiGraphics guiGraphics) {
        if (ClientAuraTracker.localTsaritsaHoldETicks > 0 && !ClientAuraTracker.localTsaritsaHoldELocked) {
            float pct = Mth.clamp(ClientAuraTracker.localTsaritsaHoldETicks / 16.0F, 0.0F, 1.0F);
            int sw = guiGraphics.guiWidth();
            int sh = guiGraphics.guiHeight();
            int cx = sw / 2;
            int cy = sh / 2;
            int crownY = cy + 10;
            int crownCol = 0xFF7DD3FC;
            guiGraphics.fill(cx - 5, crownY + 3, cx + 5, crownY + 5, crownCol);
            guiGraphics.fill(cx - 5, crownY + 1, cx - 3, crownY + 3, crownCol);
            guiGraphics.fill(cx - 1, crownY, cx + 1, crownY + 3, 0xFFE0F2FE);
            guiGraphics.fill(cx + 3, crownY + 1, cx + 5, crownY + 3, crownCol);
            int barW = 40;
            int barH = 3;
            int bx = cx - barW / 2;
            int by = cy + 17;
            guiGraphics.fill(bx - 1, by - 1, bx + barW + 1, by + barH + 1, 0x90000000);
            int fillW = Math.round(barW * pct);
            if (fillW > 0) {
                guiGraphics.fill(bx, by, bx + fillW, by + barH, pct >= 1.0F ? 0xFFE0F2FE : 0xFF38BDF8);
            }
            return true;
        }
        return false;
    }

    public static boolean applyBowPullHumanoidPose(LivingEntity entity, HumanoidModel<?> model) {
        Minecraft mcLocal = Minecraft.getInstance();
        if (mcLocal.player != null && entity.getId() == mcLocal.player.getId()
                && ClientAuraTracker.localTsaritsaBowPullTicks > 0
                && !ClientAuraTracker.isTsaritsaSpearStance(entity.getId())) {
            float pull01 = Mth.clamp(ClientAuraTracker.localTsaritsaBowPullTicks / 16.0F, 0.0F, 1.0F);
            VentiVisualRenderer.applyDaybreakBowHumanoidPose(model, entity.getMainArm(), pull01);
            return true;
        }
        return false;
    }

    private static float stepSpearStanceFade(LivingEntity entity, boolean active) {
        if (entity == null) return active ? 1.0F : 0.0F;
        ClientAuraTracker.AuraDisplayData d = ClientAuraTracker.get(entity.getId());
        if (d == null) return active ? 1.0F : 0.0F;
        long nowMs = System.currentTimeMillis();
        if (d.tsaritsaSpearLastMs <= 0L) {
            d.tsaritsaSpearLastMs = nowMs;
            d.tsaritsaSpearFade = active ? 1.0F : 0.0F;
        } else if (nowMs > d.tsaritsaSpearLastMs) {
            float dt = Math.min(0.1F, (nowMs - d.tsaritsaSpearLastMs) / 1000.0F);
            d.tsaritsaSpearLastMs = nowMs;
            if (active) {
                d.tsaritsaSpearFade = Math.min(1.0F, d.tsaritsaSpearFade + dt / 0.22F);
            } else {
                d.tsaritsaSpearFade = Math.max(0.0F, d.tsaritsaSpearFade - dt / 0.35F);
            }
        }
        return WindGliderRenderer.smoothStep01(d.tsaritsaSpearFade);
    }

    public static boolean applySpearStanceGlidePose(LivingEntity entity, HumanoidModel<?> model, int activeAnim) {
        if (entity == null || model == null) return false;
        boolean spearStance = ClientAuraTracker.isTsaritsaSpearStance(entity.getId())
                || ArcaneStaffItem.getEffectiveKind(entity.getMainHandItem()) == ArcaneStaffItem.Kind.TSARITSA_SPEAR
                || (!ArcaneStaffItem.isGenshinCharacterWeapon(entity.getMainHandItem())
                && ArcaneStaffItem.getEffectiveKind(entity.getOffhandItem()) == ArcaneStaffItem.Kind.TSARITSA_SPEAR);
        float wSpear = stepSpearStanceFade(entity, spearStance);
        if (wSpear <= 0.001F) return false;
        if (ClientAuraTracker.isTsaritsaSpearNaAnim(activeAnim) || (activeAnim >= ClientAuraTracker.ANIM_TSARITSA_BURST_SUPPORT && activeAnim <= ClientAuraTracker.ANIM_TSARITSA_UNSEAL)) return false;
        if (entity.isUsingItem() || entity.swinging || entity.getVehicle() != null) return false;

        // Graceful Spear Stance pose: main arm (right arm) slightly opened outward and angled slightly back
        // while the off-hand remains natural and the Tsaritsa Spear floats diagonally behind the back
        HumanoidArm spearArm = WindGliderRenderer.resolveStaffArm(entity, ArcaneStaffItem.Kind.TSARITSA_SPEAR);
        ModelPart mainArm = (spearArm == HumanoidArm.RIGHT) ? model.rightArm : model.leftArm;
        float castDir = (spearArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        if (spearArm == HumanoidArm.RIGHT) {
            model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        } else {
            model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        }
        float armBack = entity.isSprinting() ? 0.36F : 0.24F;
        float armOut = entity.isSprinting() ? 0.32F : 0.28F;
        mainArm.xRot = Mth.lerp(wSpear, mainArm.xRot, armBack);
        mainArm.yRot = Mth.lerp(wSpear, mainArm.yRot, 0.08F * castDir);
        mainArm.zRot = Mth.lerp(wSpear, mainArm.zRot, armOut * castDir);

        // Subtle forward lean when sprinting in Spear Stance
        if (entity.isSprinting()) {
            model.body.xRot = Mth.lerp(wSpear, model.body.xRot, 0.14F);
        }

        return false;
    }

    public static boolean applyThirdPersonItemTransform(
            LivingEntity entity,
            ArcaneStaffItem.Kind effKind,
            boolean leftHand,
            PoseStack poseStack,
            int activeAnim
    ) {
        boolean isBowOrSpear = (effKind == ArcaneStaffItem.Kind.TSARITSA_SPEAR || effKind == ArcaneStaffItem.Kind.TSARITSA_BOW);
        if (!isBowOrSpear) return false;
        boolean spearStance = (effKind == ArcaneStaffItem.Kind.TSARITSA_SPEAR)
                || ClientAuraTracker.isTsaritsaSpearStance(entity.getId());
        ClientAuraTracker.AuraDisplayData dFade = ClientAuraTracker.get(entity.getId());
        float wSpear = spearStance ? 1.0F : (dFade != null ? WindGliderRenderer.smoothStep01(dFade.tsaritsaSpearFade) : 0.0F);
        if (wSpear <= 0.001F) return false;
        if (ClientAuraTracker.isTsaritsaSpearNaAnim(activeAnim)) {
            ClientAuraTracker.AuraDisplayData dItem = ClientAuraTracker.get(entity.getId());
            float tItem = 0.5F;
            float wItem = 1.0F;
            if (dItem != null) {
                long nowMs = System.currentTimeMillis();
                float totalMs = Math.max(1.0F, (float) (dItem.staffAnimUntil - dItem.staffAnimStartTime));
                tItem = Mth.clamp((nowMs - dItem.staffAnimStartTime) / totalMs, 0.0F, 1.0F);
                wItem = (tItem < 0.15F) ? WindGliderRenderer.smoothStep01(tItem / 0.15F)
                        : (tItem < 0.72F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((tItem - 0.72F) / 0.28F));
            }
            float handDir = leftHand ? -1.0F : 1.0F;
            float tx = 0.0F, ty = 0.04F, tz = -0.10F;
            float rx = -78.0F, ry = 0.0F, rz = 0.0F;
            if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_1) {
                // NA1: Wide horizontal glacial cleave — blade lays flat and sweeps across
                float s = WindGliderRenderer.smoothStep01(tItem / 0.55F);
                tx = handDir * Mth.lerp(s, 0.06F, -0.08F);
                ty = 0.04F;
                tz = -0.14F;
                rx = Mth.lerp(s, -68.0F, -92.0F);
                ry = handDir * Mth.lerp(s, -24.0F, 34.0F);
                rz = handDir * Mth.lerp(s, -35.0F, 48.0F);
            } else if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_2) {
                // NA2: Rising diagonal crescent — spear lifts from low-left to high-right
                float s = WindGliderRenderer.smoothStep01(tItem / 0.55F);
                tx = handDir * Mth.lerp(s, -0.06F, 0.08F);
                ty = Mth.lerp(s, -0.04F, 0.12F);
                tz = -0.12F;
                rx = Mth.lerp(s, -48.0F, -112.0F);
                ry = handDir * Mth.lerp(s, 22.0F, -24.0F);
                rz = handDir * Mth.lerp(s, 42.0F, -38.0F);
            } else if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_3) {
                // NA3: Imperial Piercing Thrust — spear pulls back then jabs straight forward like a lance
                float pullback = WindGliderRenderer.smoothStep01(tItem / 0.22F);
                float thrust = WindGliderRenderer.smoothStep01((tItem - 0.22F) / 0.30F);
                tz = (tItem < 0.22F) ? Mth.lerp(pullback, -0.04F, 0.18F) : Mth.lerp(thrust, 0.18F, -0.36F);
                ty = 0.02F;
                rx = -90.0F;
                rz = handDir * 8.0F;
            } else if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_4) {
                // NA4: 2-Hit Glacial Cross Flurry — rapid X-flip blade roll
                if (tItem < 0.48F) {
                    float s1 = WindGliderRenderer.smoothStep01(tItem / 0.44F);
                    rx = Mth.lerp(s1, -52.0F, -98.0F);
                    rz = handDir * Mth.lerp(s1, -50.0F, 52.0F);
                    tz = -0.16F;
                } else {
                    float s2 = WindGliderRenderer.smoothStep01((tItem - 0.48F) / 0.40F);
                    rx = Mth.lerp(s2, -98.0F, -56.0F);
                    rz = handDir * Mth.lerp(s2, 52.0F, -54.0F);
                    tz = -0.18F;
                }
            } else {
                // NA5: Sovereign's Overhead Imperial Slam — high raise into vertical earth cleave
                float lift = WindGliderRenderer.smoothStep01(tItem / 0.30F);
                float slam = WindGliderRenderer.smoothStep01((tItem - 0.30F) / 0.42F);
                ty = (tItem < 0.30F) ? Mth.lerp(lift, 0.02F, 0.16F) : Mth.lerp(slam, 0.16F, -0.08F);
                tz = (tItem < 0.30F) ? Mth.lerp(lift, -0.06F, 0.06F) : Mth.lerp(slam, 0.06F, -0.24F);
                rx = (tItem < 0.30F) ? Mth.lerp(lift, -45.0F, -12.0F) : Mth.lerp(slam, -12.0F, -128.0F);
                rz = handDir * (tItem < 0.30F ? 12.0F : -10.0F);
            }
            poseStack.translate(tx * wItem, ty * wItem, tz * wItem);
            poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(wItem, -55.0F, rx)));
            poseStack.mulPose(Axis.YP.rotationDegrees(ry * wItem));
            poseStack.mulPose(Axis.ZP.rotationDegrees(rz * wItem));
            return true;
        }
        if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_BURST_DPS) {
            // Spear floats behind the player's back while the player raises and lowers an empty hand
            // to summon and drop the colossal Cryo Ice Spire from the sky
            poseStack.scale(0.0F, 0.0F, 0.0F);
            return true;
        }
        if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_PUNISHMENT || activeAnim == ClientAuraTracker.ANIM_TSARITSA_UNSEAL) {
            poseStack.scale(0.0F, 0.0F, 0.0F);
            return true;
        }
        // In Spear Stance outside active slashes, hide the in-hand spear because it floats behind the back
        poseStack.scale(0.0F, 0.0F, 0.0F);
        return true;
    }

    public static float getBurstDpsLevitationOffsetY(net.minecraft.world.entity.Entity entity, float partialTick) {
        if (entity == null) return 0.0F;
        ClientAuraTracker.AuraDisplayData d = ClientAuraTracker.get(entity.getId());
        long now = System.currentTimeMillis();
        if (d == null || now >= d.staffAnimUntil) {
            return 0.0F;
        }
        if (d.staffAnimType == ClientAuraTracker.ANIM_TSARITSA_BURST_DPS) {
            float totalMs = Math.max(1.0F, (float) (d.staffAnimUntil - d.staffAnimStartTime));
            float t = Mth.clamp((now - d.staffAnimStartTime) / totalMs, 0.0F, 1.0F);
            float rise = (t < 0.22F) ? WindGliderRenderer.smoothStep01(t / 0.22F)
                    : (t < 0.76F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((t - 0.76F) / 0.24F));
            return 0.58F * rise;
        }
        if (d.staffAnimType == ClientAuraTracker.ANIM_TSARITSA_PUNISHMENT) {
            float totalMs = Math.max(1.0F, (float) (d.staffAnimUntil - d.staffAnimStartTime));
            float t = Mth.clamp((now - d.staffAnimStartTime) / totalMs, 0.0F, 1.0F);
            float rise = (t < 0.22F) ? WindGliderRenderer.smoothStep01(t / 0.22F)
                    : (t < 0.76F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((t - 0.76F) / 0.24F));
            return 1.35F * rise;
        }
        return 0.0F;
    }

    public static boolean applyActionHumanoidAnimation(LivingEntity entity, HumanoidModel<?> model, int activeAnim, float t) {
        if (ClientAuraTracker.isTsaritsaSpearNaAnim(activeAnim)) {
            HumanoidArm castArm = WindGliderRenderer.resolveStaffArm(entity, ArcaneStaffItem.Kind.TSARITSA_SPEAR);
            ModelPart mainPart = castArm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
            ModelPart offPart = castArm == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
            float castDir = castArm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
            float offDir = -castDir;
            // Start from the slightly-opened-back main-arm Spear Stance pose so NA transitions smoothly in and out
            mainPart.xRot = 0.24F;
            mainPart.yRot = 0.08F * castDir;
            mainPart.zRot = 0.28F * castDir;
            float w = (t < 0.15F) ? WindGliderRenderer.smoothStep01(t / 0.15F)
                    : (t < 0.72F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((t - 0.72F) / 0.28F));

            if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_1) {
                // NA1: Regal horizontal cleave with torso follow-through & offhand poise
                float slash = WindGliderRenderer.smoothStep01(t / 0.55F);
                mainPart.xRot = Mth.lerp(w, mainPart.xRot, -1.38F);
                mainPart.yRot = Mth.lerp(w, mainPart.yRot, castDir * Mth.lerp(slash, -0.95F, 0.90F));
                mainPart.zRot = Mth.lerp(w, mainPart.zRot, castDir * Mth.lerp(slash, -0.38F, 0.45F));

                offPart.xRot = Mth.lerp(w, offPart.xRot, 0.38F);
                offPart.yRot = Mth.lerp(w, offPart.yRot, offDir * Mth.lerp(slash, 0.25F, -0.35F));
                offPart.zRot = Mth.lerp(w, offPart.zRot, offDir * 0.48F);

                model.body.yRot = Mth.lerp(w, model.body.yRot, castDir * Mth.lerp(slash, -0.28F, 0.32F));
                model.leftLeg.xRot = Mth.lerp(w, model.leftLeg.xRot, 0.30F);
                model.rightLeg.xRot = Mth.lerp(w, model.rightLeg.xRot, -0.24F);
                model.head.xRot += 0.06F * w;
                model.hat.copyFrom(model.head);
            } else if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_2) {
                // NA2: Rising diagonal crescent sweep with graceful counter-twist
                float slash = WindGliderRenderer.smoothStep01(t / 0.55F);
                mainPart.xRot = Mth.lerp(w, mainPart.xRot, Mth.lerp(slash, -0.60F, -2.25F));
                mainPart.yRot = Mth.lerp(w, mainPart.yRot, castDir * Mth.lerp(slash, 0.90F, -0.78F));
                mainPart.zRot = Mth.lerp(w, mainPart.zRot, castDir * Mth.lerp(slash, 0.44F, -0.40F));

                offPart.xRot = Mth.lerp(w, offPart.xRot, Mth.lerp(slash, -0.55F, 0.42F));
                offPart.zRot = Mth.lerp(w, offPart.zRot, offDir * 0.52F);

                model.body.yRot = Mth.lerp(w, model.body.yRot, castDir * Mth.lerp(slash, 0.30F, -0.28F));
                model.leftLeg.xRot = Mth.lerp(w, model.leftLeg.xRot, -0.22F);
                model.rightLeg.xRot = Mth.lerp(w, model.rightLeg.xRot, 0.32F);
                model.head.xRot += Mth.lerp(slash, 0.08F, -0.06F) * w;
                model.hat.copyFrom(model.head);
            } else if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_3) {
                // NA3: Imperial Piercing Thrust — deep forward fencer lunge!
                float pullback = WindGliderRenderer.smoothStep01(t / 0.24F);
                float thrust = WindGliderRenderer.smoothStep01((t - 0.24F) / 0.32F);
                float armX = (t < 0.24F) ? Mth.lerp(pullback, -0.75F, -0.35F) : Mth.lerp(thrust, -0.35F, -1.58F);
                mainPart.xRot = Mth.lerp(w, mainPart.xRot, armX);
                mainPart.yRot = Mth.lerp(w, mainPart.yRot, castDir * (t < 0.24F ? -0.35F : 0.06F));
                mainPart.zRot = Mth.lerp(w, mainPart.zRot, castDir * (t < 0.24F ? 0.22F : 0.04F));

                offPart.xRot = Mth.lerp(w, offPart.xRot, (t < 0.24F) ? -0.95F : 0.68F);
                offPart.zRot = Mth.lerp(w, offPart.zRot, offDir * 0.62F);

                model.body.xRot = Mth.lerp(w, model.body.xRot, (t < 0.24F) ? -0.06F : 0.22F);
                model.body.yRot = Mth.lerp(w, model.body.yRot, castDir * (t < 0.24F ? -0.34F : 0.26F));
                model.leftLeg.xRot = Mth.lerp(w, model.leftLeg.xRot, -0.44F);
                model.rightLeg.xRot = Mth.lerp(w, model.rightLeg.xRot, 0.48F);
                model.head.xRot += 0.10F * w;
                model.hat.copyFrom(model.head);
            } else if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_4) {
                // NA4: 2-Hit Glacial Cross Flurry — rapid X-combo with rhythmic dual-arm & torso snap
                if (t < 0.48F) {
                    float s1 = WindGliderRenderer.smoothStep01(t / 0.44F);
                    mainPart.xRot = Mth.lerp(w, mainPart.xRot, Mth.lerp(s1, -2.05F, -0.72F));
                    mainPart.yRot = Mth.lerp(w, mainPart.yRot, castDir * Mth.lerp(s1, -0.82F, 0.82F));
                    mainPart.zRot = Mth.lerp(w, mainPart.zRot, castDir * Mth.lerp(s1, -0.45F, 0.45F));
                    offPart.xRot = Mth.lerp(w, offPart.xRot, -0.55F);
                    offPart.zRot = Mth.lerp(w, offPart.zRot, offDir * 0.58F);
                    model.body.yRot = Mth.lerp(w, model.body.yRot, castDir * Mth.lerp(s1, -0.30F, 0.28F));
                } else {
                    float s2 = WindGliderRenderer.smoothStep01((t - 0.48F) / 0.40F);
                    mainPart.xRot = Mth.lerp(w, mainPart.xRot, Mth.lerp(s2, -2.10F, -0.68F));
                    mainPart.yRot = Mth.lerp(w, mainPart.yRot, castDir * Mth.lerp(s2, 0.85F, -0.85F));
                    mainPart.zRot = Mth.lerp(w, mainPart.zRot, castDir * Mth.lerp(s2, 0.48F, -0.48F));
                    offPart.xRot = Mth.lerp(w, offPart.xRot, 0.42F);
                    offPart.zRot = Mth.lerp(w, offPart.zRot, offDir * 0.46F);
                    model.body.yRot = Mth.lerp(w, model.body.yRot, castDir * Mth.lerp(s2, 0.30F, -0.32F));
                }
                model.leftLeg.xRot = Mth.lerp(w, model.leftLeg.xRot, 0.26F);
                model.rightLeg.xRot = Mth.lerp(w, model.rightLeg.xRot, -0.26F);
                model.head.xRot += 0.05F * w;
                model.hat.copyFrom(model.head);
            } else {
                // NA5: Sovereign's Overhead Imperial Frost Slam Finisher — high two-hand arch -> explosive earth cleave
                float lift = WindGliderRenderer.smoothStep01(t / 0.30F);
                float slam = WindGliderRenderer.smoothStep01((t - 0.30F) / 0.42F);
                float armX = (t < 0.30F) ? Mth.lerp(lift, -1.35F, -2.78F) : Mth.lerp(slam, -2.78F, -0.32F);
                mainPart.xRot = Mth.lerp(w, mainPart.xRot, armX);
                mainPart.yRot = castDir * (t < 0.30F ? 0.22F : -0.14F) * w;
                mainPart.zRot = castDir * (t < 0.30F ? 0.20F : -0.10F) * w;

                float offX = (t < 0.30F) ? Mth.lerp(lift, -0.95F, -2.35F) : Mth.lerp(slam, -2.35F, 0.55F);
                offPart.xRot = Mth.lerp(w, offPart.xRot, offX);
                offPart.zRot = Mth.lerp(w, offPart.zRot, offDir * (t < 0.30F ? 0.28F : 0.65F));

                model.body.xRot = Mth.lerp(w, model.body.xRot, (t < 0.30F) ? -0.14F : 0.26F);
                model.leftLeg.xRot = Mth.lerp(w, model.leftLeg.xRot, (t < 0.30F) ? 0.16F : 0.46F);
                model.rightLeg.xRot = Mth.lerp(w, model.rightLeg.xRot, (t < 0.30F) ? -0.16F : -0.40F);
                model.head.xRot += (t < 0.30F ? -0.16F : 0.20F) * w;
                model.hat.copyFrom(model.head);
            }
            return true;
        }
        if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_TAP_E || activeAnim == ClientAuraTracker.ANIM_TSARITSA_HOLD_E) {
            float w = Mth.sin(t * (float) Math.PI);
            model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, -2.25F);
            model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, -1.45F);
            return true;
        }
        if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_BURST_SUPPORT) {
            float w = (t < 0.20F) ? WindGliderRenderer.smoothStep01(t / 0.20F) : (t < 0.80F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((t - 0.80F) / 0.20F));
            model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, -1.15F);
            model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, -1.15F);
            model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, 0.82F);
            model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, -0.82F);
            model.head.xRot -= 0.16F * w;
            model.hat.copyFrom(model.head);
            return true;
        }
        if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_BURST_DPS) {
            float w = (t < 0.16F) ? WindGliderRenderer.smoothStep01(t / 0.16F)
                    : (t < 0.80F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((t - 0.80F) / 0.20F));
            float liftProg = (t < 0.22F) ? WindGliderRenderer.smoothStep01(t / 0.22F)
                    : (t < 0.76F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((t - 0.76F) / 0.24F));
            float liftY = -0.58F * 16.0F * liftProg;
            model.head.y += liftY;
            model.hat.y += liftY;
            model.body.y += liftY;
            model.rightArm.y += liftY;
            model.leftArm.y += liftY;
            model.rightLeg.y += liftY;
            model.leftLeg.y += liftY;

            model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
            model.leftArmPose = HumanoidModel.ArmPose.EMPTY;

            // Regal hovering leg poise
            model.leftLeg.xRot = Mth.lerp(liftProg, model.leftLeg.xRot, 0.24F);
            model.rightLeg.xRot = Mth.lerp(liftProg, model.rightLeg.xRot, -0.34F);
            model.leftLeg.zRot = Mth.lerp(liftProg, model.leftLeg.zRot, -0.07F);
            model.rightLeg.zRot = Mth.lerp(liftProg, model.rightLeg.zRot, 0.07F);

            // Off-hand stays poised gracefully out to the side
            model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, 0.14F);
            model.leftArm.yRot = Mth.lerp(w, model.leftArm.yRot, 0.12F);
            model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, -0.50F);

            if (t < 0.44F) {
                // Phase 1: Raise right hand gracefully UPWARD to summon the Cryo sky ring & giant ice spire
                float raise = WindGliderRenderer.smoothStep01(t / 0.34F);
                model.body.xRot = Mth.lerp(w, model.body.xRot, -0.08F * raise);
                model.body.yRot = Mth.lerp(w, model.body.yRot, 0.10F * raise);
                model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, Mth.lerp(raise, 0.08F, -2.85F));
                model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, Mth.lerp(raise, -0.10F, -0.14F));
                model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, Mth.lerp(raise, 0.40F, 0.18F));
                model.head.xRot += -0.18F * raise * w;
                model.hat.copyFrom(model.head);
            } else {
                // Phase 2: Snap right hand decisively DOWNWARD (2x faster flick) to command the giant Cryo Ice Spire to plummet!
                float drop = WindGliderRenderer.smoothStep01(Math.min(1.0F, (t - 0.44F) / 0.12F));
                model.body.xRot = Mth.lerp(w, model.body.xRot, Mth.lerp(drop, -0.08F, 0.18F));
                model.body.yRot = Mth.lerp(w, model.body.yRot, Mth.lerp(drop, 0.10F, -0.18F));
                model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, Mth.lerp(drop, -2.85F, -0.35F));
                model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, Mth.lerp(drop, -0.14F, 0.12F));
                model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, Mth.lerp(drop, 0.18F, 0.36F));
                model.head.xRot += Mth.lerp(drop, -0.18F, 0.14F) * w;
                model.hat.copyFrom(model.head);
            }
            return true;
        }
        if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_PUNISHMENT) {
            float w = (t < 0.14F) ? WindGliderRenderer.smoothStep01(t / 0.14F)
                    : (t < 0.84F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((t - 0.84F) / 0.16F));
            float liftProg = (t < 0.22F) ? WindGliderRenderer.smoothStep01(t / 0.22F)
                    : (t < 0.76F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((t - 0.76F) / 0.24F));
            float liftY = -1.35F * 16.0F * liftProg;
            model.head.y += liftY;
            model.hat.y += liftY;
            model.body.y += liftY;
            model.rightArm.y += liftY;
            model.leftArm.y += liftY;
            model.rightLeg.y += liftY;
            model.leftLeg.y += liftY;

            model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
            model.leftArmPose = HumanoidModel.ArmPose.EMPTY;

            // Dynamic airborne archer legs (matching 8.3s..9.0s leap pose)
            model.leftLeg.xRot = Mth.lerp(liftProg, model.leftLeg.xRot, 0.42F);
            model.rightLeg.xRot = Mth.lerp(liftProg, model.rightLeg.xRot, -0.62F);
            model.leftLeg.zRot = Mth.lerp(liftProg, model.leftLeg.zRot, -0.10F);
            model.rightLeg.zRot = Mth.lerp(liftProg, model.rightLeg.zRot, 0.10F);

            // Lean forward looking down at target below while drawing Cryo Bow
            model.body.xRot = Mth.lerp(w, model.body.xRot, 0.26F);
            model.body.yRot = Mth.lerp(w, model.body.yRot, -0.34F);
            model.head.xRot = Mth.lerp(w, model.head.xRot, 0.44F);
            model.hat.copyFrom(model.head);

            // Left arm extends forward-downward holding the radiant Cryo Bow
            model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, -1.04F);
            model.leftArm.yRot = Mth.lerp(w, model.leftArm.yRot, 0.24F);
            model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, -0.10F);

            if (t < 0.62F) {
                float pull = WindGliderRenderer.smoothStep01((t - 0.12F) / 0.44F);
                model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, Mth.lerp(pull, -1.02F, -1.42F));
                model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, Mth.lerp(pull, -0.32F, -0.62F));
                model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, Mth.lerp(pull, 0.08F, 0.22F));
            } else {
                // Crisp release snap back!
                float rel = WindGliderRenderer.smoothStep01((t - 0.62F) / 0.14F);
                model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, Mth.lerp(rel, -1.42F, -0.68F));
                model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, Mth.lerp(rel, -0.62F, -0.12F));
                model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, Mth.lerp(rel, 0.22F, 0.46F));
            }
            return true;
        }
        return false;
    }

    public static boolean applyFirstPersonTransform(
            AbstractClientPlayer player,
            float dir,
            ArcaneStaffItem.Kind effKind,
            int activeAnim,
            ClientAuraTracker.AuraDisplayData data,
            long now,
            PoseStack poseStack
    ) {
        if (effKind != ArcaneStaffItem.Kind.TSARITSA_SPEAR
                && !(effKind == ArcaneStaffItem.Kind.TSARITSA_BOW && ClientAuraTracker.isTsaritsaSpearStance(player.getId()))) {
            return false;
        }
        if (ClientAuraTracker.isTsaritsaSpearNaAnim(activeAnim) && data != null) {
            float totalMs = Math.max(1.0F, (float) (data.staffAnimUntil - data.staffAnimStartTime));
            float t = Mth.clamp((now - data.staffAnimStartTime) / totalMs, 0.0F, 1.0F);
            float w = (t < 0.70F) ? 1.0F : 0.5F * (1.0F + Mth.cos(((t - 0.70F) / 0.30F) * (float) Math.PI));
            if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_1) {
                float slash = WindGliderRenderer.smoothStep01(t / 0.52F);
                poseStack.translate(dir * Mth.lerp(slash, 0.28F, -0.34F) * w, Mth.lerp(slash, -0.06F, 0.10F) * w, -0.26F * w);
                poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(slash, -22.0F, -48.0F) * w));
                poseStack.mulPose(Axis.ZP.rotationDegrees(dir * Mth.lerp(slash, -55.0F, 70.0F) * w));
                poseStack.mulPose(Axis.YP.rotationDegrees(-dir * 18.0F * w));
            } else if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_2) {
                float slash = WindGliderRenderer.smoothStep01(t / 0.52F);
                poseStack.translate(dir * Mth.lerp(slash, -0.28F, 0.28F) * w, Mth.lerp(slash, -0.18F, 0.22F) * w, -0.24F * w);
                poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(slash, -18.0F, -58.0F) * w));
                poseStack.mulPose(Axis.ZP.rotationDegrees(dir * Mth.lerp(slash, 64.0F, -56.0F) * w));
                poseStack.mulPose(Axis.YP.rotationDegrees(dir * 14.0F * w));
            } else if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_3) {
                // NA3: Straight-ahead piercing spear thrust lunge
                float pull = WindGliderRenderer.smoothStep01(t / 0.22F);
                float jab = WindGliderRenderer.smoothStep01((t - 0.22F) / 0.30F);
                float tz = (t < 0.22F) ? Mth.lerp(pull, -0.06F, 0.18F) : Mth.lerp(jab, 0.18F, -0.58F);
                poseStack.translate(-dir * 0.10F * w, -0.02F * w, tz * w);
                poseStack.mulPose(Axis.XP.rotationDegrees(-68.0F * w));
                poseStack.mulPose(Axis.YP.rotationDegrees(dir * 10.0F * w));
                poseStack.mulPose(Axis.ZP.rotationDegrees(dir * 12.0F * w));
            } else if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_SPEAR_NA_4) {
                // NA4: Rapid 2-hit X-cross flurry
                if (t < 0.48F) {
                    float s1 = WindGliderRenderer.smoothStep01(t / 0.44F);
                    poseStack.translate(dir * Mth.lerp(s1, -0.24F, 0.26F) * w, Mth.lerp(s1, 0.22F, -0.16F) * w, -0.28F * w);
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(s1, -18.0F, -56.0F) * w));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(dir * Mth.lerp(s1, -58.0F, 62.0F) * w));
                } else {
                    float s2 = WindGliderRenderer.smoothStep01((t - 0.48F) / 0.40F);
                    poseStack.translate(dir * Mth.lerp(s2, 0.26F, -0.26F) * w, Mth.lerp(s2, 0.22F, -0.18F) * w, -0.30F * w);
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(s2, -18.0F, -58.0F) * w));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(dir * Mth.lerp(s2, 62.0F, -62.0F) * w));
                }
            } else {
                float lift = WindGliderRenderer.smoothStep01(t / 0.30F);
                float drop = WindGliderRenderer.smoothStep01((t - 0.30F) / 0.42F);
                float ty = (t < 0.30F) ? Mth.lerp(lift, 0.02F, 0.34F) : Mth.lerp(drop, 0.34F, -0.34F);
                float tz = (t < 0.30F) ? Mth.lerp(lift, -0.18F, -0.08F) : Mth.lerp(drop, -0.08F, -0.44F);
                float xp = (t < 0.30F) ? Mth.lerp(lift, -20.0F, 28.0F) : Mth.lerp(drop, 28.0F, -88.0F);
                poseStack.translate(dir * 0.05F * w, ty * w, tz * w);
                poseStack.mulPose(Axis.XP.rotationDegrees(xp * w));
                poseStack.mulPose(Axis.ZP.rotationDegrees(dir * 12.0F * w));
            }
            return true;
        }
        if (activeAnim == ClientAuraTracker.ANIM_TSARITSA_BURST_DPS && data != null) {
            // Spear floats behind back during the falling Ice Spire command
            poseStack.scale(0.0F, 0.0F, 0.0F);
            return true;
        }
        // In spear stance when not actively slashing/bursting, hide the 1st-person spear since it is held behind her back
        poseStack.scale(0.0F, 0.0F, 0.0F);
        return true;
    }

    public static void renderEntityEffects(LivingEntity entity, PoseStack poseStack, MultiBufferSource buffer) {
        int id = entity.getId();
        ClientAuraTracker.AuraDisplayData d = ClientAuraTracker.get(id);
        long now = System.currentTimeMillis();
        int activeAnim = (d != null && now < d.staffAnimUntil) ? d.staffAnimType : 0;
        boolean skillCrown = ClientAuraTracker.isTsaritsaCrownActive(id) && !ClientAuraTracker.isTsaritsaSpearStance(id);
        boolean idleCrown = ClientAuraTracker.isTsaritsaIdle(id) && !entity.isUsingItem() && !entity.swinging;
        boolean crown = skillCrown || idleCrown;
        boolean supportBurst = ClientAuraTracker.isTsaritsaSupportBurst(id) || activeAnim == ClientAuraTracker.ANIM_TSARITSA_BURST_SUPPORT;
        boolean dpsSeal = ClientAuraTracker.isTsaritsaDpsSeal(id);
        boolean spearStance = ClientAuraTracker.isTsaritsaSpearStance(id)
                || ArcaneStaffItem.getEffectiveKind(entity.getMainHandItem()) == ArcaneStaffItem.Kind.TSARITSA_SPEAR
                || (!ArcaneStaffItem.isGenshinCharacterWeapon(entity.getMainHandItem())
                && ArcaneStaffItem.getEffectiveKind(entity.getOffhandItem()) == ArcaneStaffItem.Kind.TSARITSA_SPEAR);
        boolean isAerialBow = (activeAnim == ClientAuraTracker.ANIM_TSARITSA_PUNISHMENT);
        boolean showBackSpear = spearStance && !ClientAuraTracker.isTsaritsaSpearNaAnim(activeAnim) && !isAerialBow;

        renderIdleThrone(entity, poseStack, buffer);
        if (!crown && !supportBurst && !dpsSeal && !showBackSpear && !isAerialBow && activeAnim != ClientAuraTracker.ANIM_TSARITSA_BURST_DPS) return;

        Minecraft mc = Minecraft.getInstance();
        boolean isFirstPersonSelf = mc.player != null && id == mc.player.getId() && mc.options.getCameraType().isFirstPerson();
        if (isFirstPersonSelf) return;

        float pt = mc.getTimer().getGameTimeDeltaPartialTick(true);
        float time = entity.tickCount + pt;
        if (d != null && !d.tsaritsaIdleYawSet) {
            d.tsaritsaIdleYaw = entity.yBodyRot;
            d.tsaritsaIdleYawSet = true;
        }
        float bodyYaw = (d != null && d.tsaritsaIdleYawSet) ? d.tsaritsaIdleYaw : Mth.rotLerp(pt, entity.yBodyRotO, entity.yBodyRot);

        float idleLift = ClientAuraRenderer.getTotalLevitationOffsetY(entity, pt);

        if (crown) {
            VertexConsumer crownVc = buffer.getBuffer(ClientAuraRenderer.getMeteorSolid());
            poseStack.pushPose();
            float crownScale = (!skillCrown && idleCrown) ? stepIdleFade(d, now) : 1.0F;
            float sitOffset = (!skillCrown && idleCrown) ? (-0.1875F * crownScale) : 0.0F;
            float bob = Mth.sin(time * 0.15F) * 0.05F;
            poseStack.translate(0.0F, entity.getBbHeight() + 0.42F + idleLift + sitOffset + bob, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(time * 3.2F));
            poseStack.scale(crownScale, crownScale, crownScale);
            Matrix4f mat = poseStack.last().pose();
            float hs = 0.25F;
            float baseH = 0.11F;
            float peakH = 0.24F;
            int br = 180, bg = 238, bb = 255;
            int pr = 235, pg = 252, pb = 255;
            float[][] faces = new float[][]{
                    {-hs, -hs,  hs, -hs},
                    { hs,  hs, -hs,  hs},
                    {-hs,  hs, -hs, -hs},
                    { hs, -hs,  hs,  hs}
            };
            for (float[] f : faces) {
                float x0 = f[0], z0 = f[1], x1 = f[2], z1 = f[3];
                float mx = (x0 + x1) * 0.5F, mz = (z0 + z1) * 0.5F;
                WindGliderRenderer.emitDoubleQuad(crownVc, mat, x0, 0.0F, z0, x1, 0.0F, z1, x1, baseH, z1, x0, baseH, z0, br, bg, bb, 255);
                WindGliderRenderer.emitDoubleQuad(crownVc, mat, x0, baseH, z0, x1, baseH, z1, mx, peakH, mz, mx, peakH, mz, pr, pg, pb, 255);
                WindGliderRenderer.renderCloverCrossXZ(crownVc, mat, mx, peakH + 0.04F, mz, 0.08F, 245, 255, 255, 255);
            }
            poseStack.popPose();
        }





        if (dpsSeal) {
            VertexConsumer vc = buffer.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());
            poseStack.pushPose();
            poseStack.translate(0.0F, entity.getBbHeight() * 0.55F + idleLift, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(-time * 3.5F));
            Matrix4f mat = poseStack.last().pose();
            for (int i = 0; i < 3; i++) {
                float ang = (float) (i * Math.PI * 2.0D / 3.0D);
                float sx = Mth.cos(ang) * 0.78F;
                float sz = Mth.sin(ang) * 0.78F;
                WindGliderRenderer.emitDoubleQuad(vc, mat, sx - 0.09F, -0.09F, sz, sx + 0.09F, -0.09F, sz, sx + 0.09F, 0.09F, sz, sx - 0.09F, 0.09F, sz, 175, 195, 255, 230);
            }
            poseStack.popPose();
        }

        if (showBackSpear) {
            float liveBodyYaw = Mth.rotLerp(pt, entity.yBodyRotO, entity.yBodyRot);
            renderFloatingBackSpear(entity, poseStack, buffer, liveBodyYaw, time, idleLift);
        }

        if (isAerialBow && d != null) {
            float totalMs = Math.max(1.0F, (float) (d.staffAnimUntil - d.staffAnimStartTime));
            float tBow = Mth.clamp((now - d.staffAnimStartTime) / totalMs, 0.0F, 1.0F);
            float liveBodyYaw = Mth.rotLerp(pt, entity.yBodyRotO, entity.yBodyRot);
            renderAerialBowDraw(entity, poseStack, buffer, liveBodyYaw, tBow, idleLift);
        }
    }

    private static void renderAerialBowDraw(
            LivingEntity entity,
            PoseStack poseStack,
            MultiBufferSource buffer,
            float bodyYaw,
            float t,
            float idleLift
    ) {
        if (t < 0.12F || t > 0.84F) return;
        ItemStack mainStack = entity.getMainHandItem();
        ItemStack offStack = entity.getOffhandItem();
        ItemStack refStack = (ArcaneStaffItem.getEffectiveKind(mainStack) == ArcaneStaffItem.Kind.TSARITSA_SPEAR
                || ArcaneStaffItem.getEffectiveKind(mainStack) == ArcaneStaffItem.Kind.TSARITSA_BOW)
                ? mainStack : offStack;
        boolean isNetherite = !refStack.isEmpty()
                && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(refStack.getItem()).getPath().contains("netherite");
        ResourceLocation[] stages = isNetherite ? NETHERITE_TSARITSA_BOW_PULL_TEXTURES : TSARITSA_BOW_PULL_TEXTURES;
        int stageIdx = (t < 0.28F) ? 0 : (t < 0.44F ? 1 : (t < 0.65F ? 2 : 0));
        float bowScale = (t < 0.20F) ? WindGliderRenderer.smoothStep01((t - 0.12F) / 0.08F)
                : (t < 0.72F ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((t - 0.72F) / 0.12F));
        float half = 0.68F * bowScale;

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        poseStack.translate(0.14F, 1.18F + idleLift, 0.62F);
        // Aim bow gracefully forward-downward toward the target below (matching 8.55s..9.05s)
        poseStack.mulPose(Axis.YP.rotationDegrees(90.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(77.0F));

        // PASS 1 (entityCutoutNoCull): Radiant Tsaritsa Bow pulling stages
        VertexConsumer bowVc = buffer.getBuffer(RenderType.entityCutoutNoCull(stages[stageIdx]));
        PoseStack.Pose p = poseStack.last();
        WindGliderRenderer.emitWingQuad(bowVc, p,
                -half, -half,  0.012F, 0.0F, 1.0F,
                 half, -half,  0.012F, 1.0F, 1.0F,
                 half,  half,  0.012F, 1.0F, 0.0F,
                -half,  half,  0.012F, 0.0F, 0.0F,
                0.0F, 0.0F, 1.0F);
        WindGliderRenderer.emitWingQuad(bowVc, p,
                -half,  half, -0.012F, 0.0F, 0.0F,
                 half,  half, -0.012F, 1.0F, 0.0F,
                 half, -half, -0.012F, 1.0F, 1.0F,
                -half, -half, -0.012F, 0.0F, 1.0F,
                0.0F, 0.0F, -1.0F);

        // PASS 2 (getTranslucentNoDepthWrite): Glowing Cryo charge star & massive 4-pointed release flash (#10)
        if (t >= 0.30F && t <= 0.78F) {
            float flash = (t < 0.60F)
                    ? 0.45F + 0.55F * WindGliderRenderer.smoothStep01((t - 0.30F) / 0.30F)
                    : (t < 0.68F ? 1.85F : 1.85F * (1.0F - WindGliderRenderer.smoothStep01((t - 0.68F) / 0.10F)));
            int aStar = Math.min(255, Math.max(20, Math.round(235.0F * Math.min(1.0F, flash))));
            VertexConsumer starVc = buffer.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());
            poseStack.pushPose();
            poseStack.translate(-0.36F, 0.36F, 0.0F);
            poseStack.mulPose(Axis.XP.rotationDegrees(t * 180.0F));
            WindGliderRenderer.renderFourPointStar3D(starVc, poseStack.last().pose(),
                    0.58F * flash, 0.12F * flash, 248, 255, 255, aStar, 125, 222, 255, Math.max(15, aStar - 30));
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static void renderFloatingBackSpear(
            LivingEntity entity,
            PoseStack poseStack,
            MultiBufferSource buffer,
            float bodyYaw,
            float time,
            float idleLift
    ) {
        ItemStack mainStack = entity.getMainHandItem();
        ItemStack offStack = entity.getOffhandItem();
        ItemStack refStack = (ArcaneStaffItem.getEffectiveKind(mainStack) == ArcaneStaffItem.Kind.TSARITSA_SPEAR
                || ArcaneStaffItem.getEffectiveKind(mainStack) == ArcaneStaffItem.Kind.TSARITSA_BOW)
                ? mainStack : offStack;
        boolean isNetherite = !refStack.isEmpty()
                && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(refStack.getItem()).getPath().contains("netherite");
        ResourceLocation spearTex = isNetherite ? NETHERITE_TSARITSA_SPEAR_TEXTURE : TSARITSA_SPEAR_TEXTURE;

        float bob = Mth.sin(time * 0.10F) * 0.045F;
        float sway = Mth.sin(time * 0.07F) * 2.0F;
        float half = 0.86F;

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        // Diagonal float behind back: pommel upper-left (+X,+Y), spearhead sweeping down-right (-X,-Y) past right hip
        poseStack.translate(-0.18F, 0.96F + idleLift + bob, -0.35F);
        poseStack.mulPose(Axis.YP.rotationDegrees(7.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(165.0F + sway));

        VertexConsumer spearVc = buffer.getBuffer(RenderType.entityCutoutNoCull(spearTex));
        PoseStack.Pose p = poseStack.last();
        // Front & back faces offset slightly in Z for crisp silhouette from every camera angle
        WindGliderRenderer.emitWingQuad(spearVc, p,
                -half, -half,  0.010F, 0.0F, 1.0F,
                 half, -half,  0.010F, 1.0F, 1.0F,
                 half,  half,  0.010F, 1.0F, 0.0F,
                -half,  half,  0.010F, 0.0F, 0.0F,
                0.0F, 0.0F, 1.0F);
        WindGliderRenderer.emitWingQuad(spearVc, p,
                -half,  half, -0.010F, 0.0F, 0.0F,
                 half,  half, -0.010F, 1.0F, 0.0F,
                 half, -half, -0.010F, 1.0F, 1.0F,
                -half, -half, -0.010F, 0.0F, 1.0F,
                0.0F, 0.0F, -1.0F);

        // Subtle glowing Cryo star crest levitating at the spear hilt
        VertexConsumer glowVc = buffer.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());
        poseStack.pushPose();
        poseStack.translate(0.14F, 0.14F, -0.025F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(time * 2.4F));
        WindGliderRenderer.renderFourPointStar3D(glowVc, poseStack.last().pose(),
                0.22F, 0.055F, 225, 250, 255, 195, 110, 215, 255, 120);
        poseStack.popPose();

        poseStack.popPose();
    }

    public static void renderFirstPersonIdleDesk(PoseStack poseStack, MultiBufferSource bufferSource, Vec3 camPos, long now) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (!mc.options.getCameraType().isFirstPerson()) return;
        if (mc.player.isUsingItem() || mc.player.swinging) return;
        if (!ClientAuraTracker.isTsaritsaIdle(mc.player.getId())) {
            TSARITSA_FP_CAM_SMOOTH.remove(mc.player.getId());
            return;
        }
        ClientAuraTracker.AuraDisplayData d1p = ClientAuraTracker.get(mc.player.getId());
        float fade1p = stepIdleFade(d1p, System.currentTimeMillis());
        if (fade1p <= 0.01F) return;
        float pt1p = mc.getTimer().getGameTimeDeltaPartialTick(true);
        float time1p = mc.player.tickCount + pt1p;
        float deskBob1p = Mth.sin(time1p * 0.10F) * 0.014F;
        if (d1p != null && !d1p.tsaritsaIdleYawSet) {
            d1p.tsaritsaIdleYaw = mc.player.getViewYRot(pt1p);
            d1p.tsaritsaIdleYawSet = true;
        }
        float bodyYaw1p = mc.player.getViewYRot(pt1p);
        Vec3 pPos = mc.player.getPosition(pt1p).subtract(camPos);
        poseStack.pushPose();
        poseStack.translate(pPos.x, pPos.y, pPos.z);
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw1p));
        poseStack.translate(0.0F, 0.0F, -0.08F);
        poseStack.scale(fade1p, fade1p, fade1p);
        float writeTime1p = (d1p != null && d1p.tsaritsaIdleStartMs > 0L) ? ((System.currentTimeMillis() - d1p.tsaritsaIdleStartMs) * 0.012F) : 0.0F;
        renderFloatingDeskAndItems(poseStack, bufferSource, writeTime1p, deskBob1p, false);
        poseStack.popPose();
    }

    public static void renderWorldArcs(PoseStack poseStack, MultiBufferSource bufferSource, Vec3 camPos, long now) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        ResourceLocation cryoArrowTex = CRYO_ARROW_TEXTURE;

        for (ClientAuraTracker.ActiveArc arc : ClientAuraTracker.ACTIVE_ARCS) {
            if (arc.start == null || arc.end == null) continue;
            if (arc.fromEntityId == -6) {
                float radius = (float) Math.max(8.0D, arc.end.x);
                float cx = (float) (arc.start.x - camPos.x);
                float cy = (float) (arc.start.y - camPos.y);
                float cz = (float) (arc.start.z - camPos.z);
                float fadeIn = Mth.clamp((now - arc.startTime) / 300.0F, 0.0F, 1.0F);
                float fadeOut = Mth.clamp((arc.expireTime - now) / 400.0F, 0.0F, 1.0F);
                float fade = Math.min(fadeIn, fadeOut);
                float timeSec = (now - arc.startTime) * 0.001F;
                int aField = Math.max(20, Math.round(175.0F * fade));
                int aPillar = Math.max(30, Math.round(225.0F * fade));

                VertexConsumer vc = bufferSource.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());
                poseStack.pushPose();
                poseStack.translate(cx, cy, cz);
                Matrix4f mat = poseStack.last().pose();

                int segs = 32;
                float rOut = radius;
                float rRimIn = radius * 0.93F;
                float rMidOut = radius * 0.54F;
                float rMidIn = radius * 0.50F;
                for (int i = 0; i < segs; i++) {
                    float a0 = (float) (i * Math.PI * 2.0D / segs) - timeSec * 0.25F;
                    float a1 = (float) ((i + 1) * Math.PI * 2.0D / segs) - timeSec * 0.25F;
                    float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                    float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                    WindGliderRenderer.emitDoubleQuad(vc, mat,
                            c0 * rRimIn, 0.05F, s0 * rRimIn,
                            c0 * rOut, 0.05F, s0 * rOut,
                            c1 * rOut, 0.05F, s1 * rOut,
                            c1 * rRimIn, 0.05F, s1 * rRimIn,
                            185, 242, 255, aField);
                    WindGliderRenderer.emitDoubleQuad(vc, mat,
                            c0 * rMidIn, 0.055F, s0 * rMidIn,
                            c0 * rMidOut, 0.055F, s0 * rMidOut,
                            c1 * rMidOut, 0.055F, s1 * rMidOut,
                            c1 * rMidIn, 0.055F, s1 * rMidIn,
                            220, 248, 255, Math.max(15, aField / 2));
                }
                for (int k = 0; k < 8; k++) {
                    float ang = (float) (k * Math.PI * 0.25D) + timeSec * 0.15F;
                    float ca = Mth.cos(ang), sa = Mth.sin(ang);
                    float px = -sa * 0.08F, pz = ca * 0.08F;
                    WindGliderRenderer.emitDoubleQuad(vc, mat,
                            ca * rMidIn - px, 0.06F, sa * rMidIn - pz,
                            ca * rMidIn + px, 0.06F, sa * rMidIn + pz,
                            ca * (rOut * 0.96F), 0.06F, sa * (rOut * 0.96F),
                            ca * (rOut * 0.96F), 0.06F, sa * (rOut * 0.96F),
                            220, 248, 255, aPillar);
                }

                float starHoverY = 1.25F + Mth.sin(timeSec * 2.0F) * 0.08F;
                poseStack.pushPose();
                poseStack.translate(0.0F, starHoverY, 0.0F);
                poseStack.mulPose(Axis.YP.rotationDegrees(timeSec * 45.0F));
                poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.sin(timeSec * 1.5F) * 8.0F));
                WindGliderRenderer.renderFourPointStar3D(vc, poseStack.last().pose(), 0.36F, 0.09F, 240, 252, 255, aPillar, 140, 220, 255, aField);
                poseStack.mulPose(Axis.YP.rotationDegrees(45.0F));
                WindGliderRenderer.renderFourPointStar3D(vc, poseStack.last().pose(), 0.24F, 0.06F, 220, 248, 255, aPillar, 110, 200, 255, aField);
                poseStack.popPose();

                WindGliderRenderer.renderCloverCrossXZ(vc, mat, 0.0F, 0.055F, 0.0F, 0.55F, 215, 245, 255, Math.max(15, aField / 2));

                poseStack.popPose();
            } else if (arc.fromEntityId == -7) {
                if (arc.color == 10) {
                    renderFallingIceSpireUltimate(poseStack, bufferSource, camPos, arc, now);
                    continue;
                }
                if (arc.color >= 11 && arc.color <= 15) {
                    renderCryoSlashArc(poseStack, bufferSource, camPos, arc, now, arc.color);
                    continue;
                }
                if (arc.color == 16) {
                    renderCryoPillarEruption(poseStack, bufferSource, camPos, arc, now);
                    continue;
                }
                if (arc.color == 17) {
                    renderAerialBowDiveBeam(poseStack, bufferSource, camPos, arc, now);
                    continue;
                }
                float totalMs = Math.max(1.0F, (float) (arc.expireTime - arc.startTime));
                float prog = Mth.clamp((now - arc.startTime) / totalMs, 0.0F, 1.0F);
                Vec3 diff = arc.end.subtract(arc.start);
                double len = diff.length();
                if (len < 1.0E-3D) continue;
                Vec3 dir = diff.scale(1.0D / len);
                float headFrac = Mth.clamp(prog * 1.35F, 0.0F, 1.0F);
                float tailFrac = Mth.clamp(headFrac - 0.38F, 0.0F, 1.0F);
                Vec3 headPos = arc.start.lerp(arc.end, headFrac);
                Vec3 tailPos = arc.start.lerp(arc.end, tailFrac);

                VertexConsumer trailVc = bufferSource.getBuffer(RenderType.lightning());
                Matrix4f trailMat = poseStack.last().pose();
                Vec3 hCam = headPos.subtract(camPos);
                Vec3 tCam = tailPos.subtract(camPos);
                Vec3 worldUp = Math.abs(dir.y) < 0.95D ? new Vec3(0.0D, 1.0D, 0.0D) : new Vec3(1.0D, 0.0D, 0.0D);
                Vec3 side = dir.cross(worldUp).normalize();
                ElementalReactionBadgeRenderer.drawQuadRibbon(trailVc, trailMat, tCam, hCam, side, 0.045D, 135, 228, 255, 195);
                ElementalReactionBadgeRenderer.drawQuadRibbon(trailVc, trailMat, tCam, hCam, worldUp, 0.022D, 235, 252, 255, 240);

                VertexConsumer arrowVc = bufferSource.getBuffer(RenderType.entityCutoutNoCull(cryoArrowTex));
                poseStack.pushPose();
                poseStack.translate(hCam.x, hCam.y, hCam.z);
                float yawDeg = (float) Math.toDegrees(Math.atan2(dir.x, dir.z));
                float pitchDeg = (float) Math.toDegrees(Math.asin(Mth.clamp(dir.y, -1.0D, 1.0D)));
                poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg - 90.0F));
                poseStack.mulPose(Axis.ZP.rotationDegrees(pitchDeg));
                poseStack.mulPose(Axis.XP.rotationDegrees(prog * 360.0F));
                float arrowLen = 1.05F;
                float arrowHalfH = 0.22F;
                for (int plane = 0; plane < 2; plane++) {
                    poseStack.pushPose();
                    poseStack.mulPose(Axis.XP.rotationDegrees(plane * 90.0F));
                    PoseStack.Pose p = poseStack.last();
                    WindGliderRenderer.emitWingQuad(arrowVc, p, -arrowLen, -arrowHalfH, 0.0F, 0.0F, 1.0F, 0.15F, -arrowHalfH, 0.0F, 1.0F, 1.0F, 0.15F, arrowHalfH, 0.0F, 1.0F, 0.0F, -arrowLen, arrowHalfH, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F);
                    WindGliderRenderer.emitWingQuad(arrowVc, p, -arrowLen, arrowHalfH, 0.0F, 0.0F, 0.0F, 0.15F, arrowHalfH, 0.0F, 1.0F, 0.0F, 0.15F, -arrowHalfH, 0.0F, 1.0F, 1.0F, -arrowLen, -arrowHalfH, 0.0F, 0.0F, 1.0F, 0.0F, 0.0F, -1.0F);
                    poseStack.popPose();
                }
                poseStack.popPose();
            }
        }
    }

    /**
     * Spear-Mode Ultimate VFX (style 10):
     * Phase 1 (0.00..0.40): Concentric rotating Cryo sky rings + orbiting 4-pointed stars + giant ice spire materializing high above.
     * Phase 2 (0.40..0.54): Colossal Cryo Ice Spire plummets vertically downward with luminous beam wake.
     * Phase 3 (0.54..1.00): Cataclysmic impact flash, expanding frost shockwave ring, radial crown of 12 jagged Cryo crystal spikes,
     *                       and soaring 4-pointed Cryo stars & shards.
     */
    private static void renderFallingIceSpireUltimate(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            Vec3 camPos,
            ClientAuraTracker.ActiveArc arc,
            long now
    ) {
        float totalMs = Math.max(1.0F, (float) (arc.expireTime - arc.startTime));
        float prog = Mth.clamp((now - arc.startTime) / totalMs, 0.0F, 1.0F);
        float timeSec = (now - arc.startTime) * 0.001F;
        Vec3 skyCam = arc.start.subtract(camPos);
        Vec3 groundCam = arc.end.subtract(camPos);

        // Precompute spire state once so all 3 non-interleaved render passes stay perfectly aligned
        boolean hasSpire = (prog >= 0.06F && prog < 0.96F);
        float spireScale = 1.0F;
        Vec3 spireTipPos = groundCam.add(0.0D, -0.35D, 0.0D);
        float spireFade = 0.0F;
        int aSolid = 0;
        int aGlow = 0;
        if (hasSpire) {
            spireFade = (prog < 0.78F) ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((prog - 0.78F) / 0.18F);
            if (prog < 0.40F) {
                float form = WindGliderRenderer.smoothStep01((prog - 0.06F) / 0.24F);
                spireScale = 0.20F + 0.80F * form;
                float hoverY = Mth.sin(timeSec * 6.0F) * 0.14F;
                spireTipPos = skyCam.add(0.0D, -4.2D + hoverY, 0.0D);
            } else if (prog < 0.54F) {
                spireScale = 1.0F;
                float fallU = Mth.clamp((prog - 0.40F) / 0.14F, 0.0F, 1.0F);
                float fallEase = fallU * fallU;
                Vec3 startTip = skyCam.add(0.0D, -4.2D, 0.0D);
                Vec3 endTip = groundCam.add(0.0D, -0.35D, 0.0D);
                spireTipPos = startTip.lerp(endTip, fallEase);
            }
            aSolid = Math.max(20, Math.round(240.0F * spireFade));
            aGlow = Math.max(15, Math.round(185.0F * spireFade));
        }
        float spireH = 6.2F * spireScale;
        float spireRotY = timeSec * (prog < 0.54F ? 90.0F : 8.0F);

        // PASS 1 (RenderType.lightning): Luminous vertical descent beam wake
        if (hasSpire && aSolid > 22 && prog >= 0.38F && prog < 0.70F) {
            float beamAlpha = (prog < 0.54F)
                    ? WindGliderRenderer.smoothStep01((prog - 0.38F) / 0.10F)
                    : 1.0F - WindGliderRenderer.smoothStep01((prog - 0.54F) / 0.16F);
            int aBeam = Math.max(10, Math.round(190.0F * beamAlpha));
            VertexConsumer lightVc = bufferSource.getBuffer(RenderType.lightning());
            Matrix4f lMat = poseStack.last().pose();
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, skyCam, spireTipPos, new Vec3(1.0D, 0.0D, 0.0D), 0.72D * beamAlpha, 125, 222, 255, aBeam);
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, skyCam, spireTipPos, new Vec3(0.0D, 0.0D, 1.0D), 0.72D * beamAlpha, 125, 222, 255, aBeam);
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, skyCam, spireTipPos, new Vec3(0.707D, 0.0D, 0.707D), 0.34D * beamAlpha, 238, 252, 255, Math.min(255, aBeam + 40));
        }

        // PASS 2 (getMeteorSolid): Colossal outer spire + wing fins + 12 radial impact crystal spikes
        if ((hasSpire && aSolid > 22) || prog >= 0.53F) {
            VertexConsumer solidVc = bufferSource.getBuffer(ClientAuraRenderer.getMeteorSolid());
            if (hasSpire && aSolid > 22) {
                poseStack.pushPose();
                poseStack.translate(spireTipPos.x, spireTipPos.y + spireH, spireTipPos.z);
                poseStack.mulPose(Axis.YP.rotationDegrees(spireRotY));
                poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));
                drawIceSpire(solidVc, poseStack.last().pose(),
                        1.05F * spireScale, 1.05F * spireScale, 2.75F * spireScale, spireH,
                        88, 178, 245, 165, 232, 255, 245, 254, 255, aSolid);
                for (int wIdx = 0; wIdx < 4; wIdx++) {
                    poseStack.pushPose();
                    poseStack.mulPose(Axis.YP.rotationDegrees(wIdx * 90.0F + 45.0F));
                    poseStack.translate(0.78F * spireScale, 0.45F * spireScale, 0.0F);
                    poseStack.mulPose(Axis.ZP.rotationDegrees(-24.0F));
                    drawIceSpire(solidVc, poseStack.last().pose(),
                            0.36F * spireScale, 0.22F * spireScale, 1.25F * spireScale, 2.85F * spireScale,
                            110, 198, 255, 195, 242, 255, 248, 255, 255, aSolid);
                    poseStack.popPose();
                }
                poseStack.popPose();
            }
            if (prog >= 0.53F) {
                float impU = Mth.clamp((prog - 0.53F) / 0.47F, 0.0F, 1.0F);
                float erupt = WindGliderRenderer.smoothStep01(impU / 0.16F);
                float fadeOut = (impU < 0.62F) ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((impU - 0.62F) / 0.38F);
                int aCrown = Math.max(16, Math.round(235.0F * fadeOut));
                poseStack.pushPose();
                poseStack.translate(groundCam.x, groundCam.y + 0.04F, groundCam.z);
                for (int k = 0; k < 12; k++) {
                    boolean tall = (k % 2 == 0);
                    float angDeg = k * 30.0F + (tall ? 0.0F : 7.0F);
                    float rad = tall ? 2.45F : 1.55F;
                    float tiltDeg = tall ? 38.0F : 24.0F;
                    float spikeH = (tall ? 4.45F : 2.75F) * erupt;
                    float spikeRx = (tall ? 0.56F : 0.38F) * erupt;
                    poseStack.pushPose();
                    poseStack.mulPose(Axis.YP.rotationDegrees(angDeg));
                    poseStack.translate(rad * erupt, -0.15F, 0.0F);
                    poseStack.mulPose(Axis.ZP.rotationDegrees(-tiltDeg));
                    drawIceSpire(solidVc, poseStack.last().pose(),
                            spikeRx, spikeRx * 0.82F, spikeH * 0.45F, spikeH,
                            95, 185, 248, 178, 238, 255, 248, 255, 255, aCrown);
                    poseStack.popPose();
                }
                poseStack.popPose();
            }
        }

        // PASS 3 (getTranslucentNoDepthWrite): Sky rings & stars + glowing spire core + impact shockwave & cross-stars
        VertexConsumer transVc = bufferSource.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());
        if (prog < 0.72F) {
            float skyFadeIn = WindGliderRenderer.smoothStep01(prog / 0.14F);
            float skyFadeOut = (prog < 0.52F) ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((prog - 0.52F) / 0.20F);
            float skyAlpha = skyFadeIn * skyFadeOut;
            if (skyAlpha > 0.02F) {
                int aRing = Math.max(12, Math.round(210.0F * skyAlpha));
                int aCore = Math.max(18, Math.round(245.0F * skyAlpha));
                poseStack.pushPose();
                poseStack.translate(skyCam.x, skyCam.y, skyCam.z);
                Matrix4f skyMat = poseStack.last().pose();
                int segs = 36;
                float scaleExpand = 0.55F + 0.45F * skyFadeIn;
                float[][] rings = new float[][]{
                        {4.25F * scaleExpand, 4.75F * scaleExpand,  0.35F},
                        {2.55F * scaleExpand, 2.95F * scaleExpand, -0.55F},
                        {1.15F * scaleExpand, 1.42F * scaleExpand,  0.85F}
                };
                for (float[] r : rings) {
                    float rIn = r[0], rOut = r[1], rot = timeSec * r[2];
                    for (int i = 0; i < segs; i++) {
                        float a0 = (float) (i * Math.PI * 2.0D / segs) + rot;
                        float a1 = (float) ((i + 1) * Math.PI * 2.0D / segs) + rot;
                        float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                        float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                        WindGliderRenderer.emitDoubleQuad(transVc, skyMat,
                                c0 * rIn, 0.0F, s0 * rIn,
                                c0 * rOut, 0.0F, s0 * rOut,
                                c1 * rOut, 0.0F, s1 * rOut,
                                c1 * rIn, 0.0F, s1 * rIn,
                                180, 238, 255, aRing);
                    }
                }
                for (int s = 0; s < 6; s++) {
                    float ang = (float) (s * Math.PI * 2.0D / 6.0D) + timeSec * 0.45F;
                    float dist = 3.55F * scaleExpand;
                    float dropOff = -1.2F - (s % 2) * 1.1F;
                    poseStack.pushPose();
                    poseStack.translate(Mth.cos(ang) * dist, dropOff, Mth.sin(ang) * dist);
                    poseStack.mulPose(Axis.YP.rotationDegrees(-ang * Mth.RAD_TO_DEG));
                    WindGliderRenderer.renderFourPointStar3D(transVc, poseStack.last().pose(),
                            0.62F * skyFadeIn, 0.14F * skyFadeIn, 240, 252, 255, aCore, 120, 212, 255, aRing);
                    poseStack.popPose();
                }
                poseStack.popPose();
            }
        }
        if (hasSpire && aSolid > 22) {
            poseStack.pushPose();
            poseStack.translate(spireTipPos.x, spireTipPos.y + spireH, spireTipPos.z);
            poseStack.mulPose(Axis.YP.rotationDegrees(spireRotY));
            poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));
            drawIceSpire(transVc, poseStack.last().pose(),
                    0.58F * spireScale, 0.58F * spireScale, 2.55F * spireScale, spireH * 0.96F,
                    215, 248, 255, 242, 253, 255, 255, 255, 255, aGlow);
            poseStack.pushPose();
            poseStack.translate(0.0F, -0.45F * spireScale, 0.0F);
            WindGliderRenderer.renderFourPointStar3D(transVc, poseStack.last().pose(),
                    1.35F * spireScale, 0.28F * spireScale, 242, 253, 255, aGlow, 130, 218, 255, aGlow);
            poseStack.popPose();
            poseStack.popPose();
        }
        if (prog >= 0.53F) {
            float impU = Mth.clamp((prog - 0.53F) / 0.47F, 0.0F, 1.0F);
            float erupt = WindGliderRenderer.smoothStep01(impU / 0.16F);
            float fadeOut = (impU < 0.62F) ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((impU - 0.62F) / 0.38F);
            int aWave = Math.max(12, Math.round(215.0F * fadeOut));
            poseStack.pushPose();
            poseStack.translate(groundCam.x, groundCam.y + 0.04F, groundCam.z);
            Matrix4f gMat = poseStack.last().pose();
            float waveR = Mth.lerp(WindGliderRenderer.smoothStep01(impU / 0.55F), 0.85F, 7.6F);
            float waveIn = Math.max(0.15F, waveR - 0.85F);
            int ringSegs = 36;
            for (int i = 0; i < ringSegs; i++) {
                float a0 = (float) (i * Math.PI * 2.0D / ringSegs);
                float a1 = (float) ((i + 1) * Math.PI * 2.0D / ringSegs);
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                WindGliderRenderer.emitDoubleQuad(transVc, gMat,
                        c0 * waveIn, 0.05F, s0 * waveIn,
                        c0 * waveR,  0.05F, s0 * waveR,
                        c1 * waveR,  0.05F, s1 * waveR,
                        c1 * waveIn, 0.05F, s1 * waveIn,
                        205, 246, 255, aWave);
            }
            for (int rIdx = 0; rIdx < 12; rIdx++) {
                float ang = (float) (rIdx * Math.PI * 2.0D / 12.0D);
                float ca = Mth.cos(ang), sa = Mth.sin(ang);
                float px = -sa * 0.14F, pz = ca * 0.14F;
                float rayLen = (3.8F + (rIdx % 3) * 1.15F) * erupt;
                WindGliderRenderer.emitDoubleQuad(transVc, gMat,
                        ca * 0.6F - px, 0.06F, sa * 0.6F - pz,
                        ca * 0.6F + px, 0.06F, sa * 0.6F + pz,
                        ca * rayLen,    0.06F, sa * rayLen,
                        ca * rayLen,    0.06F, sa * rayLen,
                        225, 250, 255, aWave);
            }
            for (int st = 0; st < 8; st++) {
                float ang = (float) (st * Math.PI * 2.0D / 8.0D) + 0.25F;
                float dist = Mth.lerp(impU, 1.8F, 5.2F + (st % 2) * 1.1F);
                float riseY = 1.2F + (st % 3) * 0.75F + impU * 1.9F;
                poseStack.pushPose();
                poseStack.translate(Mth.cos(ang) * dist, riseY, Mth.sin(ang) * dist);
                poseStack.mulPose(Axis.YP.rotationDegrees(timeSec * 65.0F + st * 45.0F));
                WindGliderRenderer.renderFourPointStar3D(transVc, poseStack.last().pose(),
                        0.72F * fadeOut, 0.17F * fadeOut, 238, 252, 255, aWave, 130, 220, 255, aWave);
                poseStack.popPose();
            }
            poseStack.popPose();
        }
    }

    /**
     * 3D Sweeping Cryo Crescent Slash Ribbons for Spear NA1..NA5 (styles 11..15, matching f_08, f_09, f_25).
     */
    private static void renderCryoSlashArc(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            Vec3 camPos,
            ClientAuraTracker.ActiveArc arc,
            long now,
            int style
    ) {
        float totalMs = Math.max(1.0F, (float) (arc.expireTime - arc.startTime));
        float prog = Mth.clamp((now - arc.startTime) / totalMs, 0.0F, 1.0F);
        Vec3 diff = arc.end.subtract(arc.start);
        double dist = diff.length();
        if (dist < 1.0E-3D) return;
        Vec3 dir = diff.scale(1.0D / dist);
        Vec3 originCam = arc.start.subtract(camPos);

        // Style 13 (NA3): Imperial Piercing Frost Lance Thrust — luminous piercing beam + 2 expanding frost rings
        if (style == 13) {
            float fade = (prog < 0.25F) ? WindGliderRenderer.smoothStep01(prog / 0.25F)
                    : 1.0F - WindGliderRenderer.smoothStep01((prog - 0.25F) / 0.75F);
            int aOuter = Math.max(15, Math.round(215.0F * fade));
            int aCore = Math.max(20, Math.round(250.0F * fade));
            float reach = WindGliderRenderer.smoothStep01(prog / 0.32F);
            Vec3 tipCam = originCam.add(diff.scale(reach));

            VertexConsumer lightVc = bufferSource.getBuffer(RenderType.lightning());
            Matrix4f lMat = poseStack.last().pose();
            Vec3 upVec = Math.abs(dir.y) < 0.92D ? new Vec3(0.0D, 1.0D, 0.0D) : new Vec3(1.0D, 0.0D, 0.0D);
            Vec3 side = dir.cross(upVec).normalize();
            Vec3 perpUp = side.cross(dir).normalize();
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, originCam, tipCam, side, 0.24D * fade, 115, 222, 255, aOuter);
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, originCam, tipCam, perpUp, 0.24D * fade, 115, 222, 255, aOuter);
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, originCam, tipCam, side, 0.09D * fade, 240, 253, 255, aCore);
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, originCam, tipCam, perpUp, 0.09D * fade, 240, 253, 255, aCore);

            // 2 concentric frost rings along the thrust axis + 4-pointed star flash at the tip
            VertexConsumer transVc = bufferSource.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());
            float yawDeg = (float) Math.toDegrees(Math.atan2(dir.x, dir.z));
            float pitchDeg = (float) Math.toDegrees(Math.asin(Mth.clamp(dir.y, -1.0D, 1.0D)));
            for (int ringIdx = 0; ringIdx < 2; ringIdx++) {
                float frac = ringIdx == 0 ? 0.38F : 0.72F;
                Vec3 rPos = originCam.add(diff.scale(frac * reach));
                float rRad = (0.35F + prog * 0.75F) * (ringIdx == 0 ? 1.0F : 0.78F);
                poseStack.pushPose();
                poseStack.translate(rPos.x, rPos.y, rPos.z);
                poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
                poseStack.mulPose(Axis.XP.rotationDegrees(-pitchDeg));
                Matrix4f rMat = poseStack.last().pose();
                int rSegs = 20;
                for (int i = 0; i < rSegs; i++) {
                    float a0 = (float) (i * Math.PI * 2.0D / rSegs);
                    float a1 = (float) ((i + 1) * Math.PI * 2.0D / rSegs);
                    WindGliderRenderer.emitDoubleQuad(transVc, rMat,
                            Mth.cos(a0) * (rRad * 0.78F), Mth.sin(a0) * (rRad * 0.78F), 0.0F,
                            Mth.cos(a0) * rRad, Mth.sin(a0) * rRad, 0.0F,
                            Mth.cos(a1) * rRad, Mth.sin(a1) * rRad, 0.0F,
                            Mth.cos(a1) * (rRad * 0.78F), Mth.sin(a1) * (rRad * 0.78F), 0.0F,
                            185, 242, 255, aOuter);
                }
                poseStack.popPose();
            }
            poseStack.pushPose();
            poseStack.translate(tipCam.x, tipCam.y, tipCam.z);
            WindGliderRenderer.renderFourPointStar3D(transVc, poseStack.last().pose(),
                    0.78F * fade, 0.16F * fade, 242, 254, 255, aCore, 120, 218, 255, aOuter);
            poseStack.popPose();
            return;
        }

        float yawDeg = (float) Math.toDegrees(Math.atan2(dir.x, dir.z));
        float radius = (float) Mth.clamp(dist, 2.0D, 3.8D);
        VertexConsumer transVc = bufferSource.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());

        if (style == 14) {
            // NA4: Twin crossing X-slashes staggered cleanly
            drawCrescentRibbonPlane(poseStack, transVc, originCam, yawDeg, radius, prog, 0.0F, 0.78F, 38.0F, false);
            drawCrescentRibbonPlane(poseStack, transVc, originCam, yawDeg, radius * 1.04F, prog, 0.24F, 1.0F, -38.0F, true);
        } else if (style == 11) {
            // NA1: Wide horizontal glacial cleave (right -> left)
            drawCrescentRibbonPlane(poseStack, transVc, originCam, yawDeg, radius, prog, 0.0F, 1.0F, 7.0F, false);
        } else if (style == 12) {
            // NA2: Rising diagonal crescent sweep (low-left -> high-right)
            drawCrescentRibbonPlane(poseStack, transVc, originCam, yawDeg, radius, prog, 0.0F, 1.0F, -34.0F, true);
        } else {
            // NA5 (style 15): Dramatic vertical overhead Sovereign cleave
            drawCrescentRibbonPlane(poseStack, transVc, originCam, yawDeg, radius, prog, 0.0F, 1.0F, 88.0F, false);
        }
    }

    private static void drawCrescentRibbonPlane(
            PoseStack poseStack,
            VertexConsumer transVc,
            Vec3 originCam,
            float yawDeg,
            float radius,
            float globalProg,
            float startP,
            float endP,
            float rollDeg,
            boolean reverseSweep
    ) {
        if (globalProg < startP || globalProg > endP) return;
        float p = Mth.clamp((globalProg - startP) / Math.max(0.01F, endP - startP), 0.0F, 1.0F);
        float sweepHead = WindGliderRenderer.smoothStep01(p / 0.58F);
        float fadeOut = (p < 0.45F) ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((p - 0.45F) / 0.55F);
        int aOuter = Math.max(12, Math.round(205.0F * fadeOut));
        int aCore = Math.max(16, Math.round(245.0F * fadeOut));

        float totalArcRad = 2.95F; // ~170 degrees
        float startAngle = -totalArcRad * 0.5F;
        float endAngle = totalArcRad * 0.5F;
        if (reverseSweep) {
            float tmp = startAngle;
            startAngle = endAngle;
            endAngle = tmp;
        }
        float curEnd = Mth.lerp(sweepHead, startAngle, endAngle);
        float curStart = Mth.lerp(Math.max(0.0F, sweepHead - 0.82F), startAngle, endAngle);

        poseStack.pushPose();
        poseStack.translate(originCam.x, originCam.y, originCam.z);
        poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        Matrix4f mat = poseStack.last().pose();

        int segs = 22;
        for (int i = 0; i < segs; i++) {
            float f0 = i / (float) segs;
            float f1 = (i + 1) / (float) segs;
            float a0 = Mth.lerp(f0, curStart, curEnd);
            float a1 = Mth.lerp(f1, curStart, curEnd);
            // Taper crescent smoothly to needle tips at tail & leading edge
            float env0 = Mth.sin(f0 * (float) Math.PI);
            float env1 = Mth.sin(f1 * (float) Math.PI);
            float thick0 = 0.62F * env0;
            float thick1 = 0.62F * env1;
            float rOut0 = radius + 0.08F * env0;
            float rOut1 = radius + 0.08F * env1;
            float rIn0 = Math.max(0.35F, rOut0 - thick0);
            float rIn1 = Math.max(0.35F, rOut1 - thick1);
            float rMid0 = Mth.lerp(0.28F, rOut0, rIn0);
            float rMid1 = Mth.lerp(0.28F, rOut1, rIn1);

            float sx0 = Mth.sin(a0), sz0 = Mth.cos(a0);
            float sx1 = Mth.sin(a1), sz1 = Mth.cos(a1);
            int segOuterA = Math.max(8, Math.round(aOuter * (0.35F + 0.65F * env0)));
            int segCoreA = Math.max(10, Math.round(aCore * (0.45F + 0.55F * env0)));

            // Outer icy-blue crescent blade
            WindGliderRenderer.emitDoubleQuad(transVc, mat,
                    sx0 * rIn0,  0.0F, sz0 * rIn0,
                    sx0 * rOut0, 0.0F, sz0 * rOut0,
                    sx1 * rOut1, 0.0F, sz1 * rOut1,
                    sx1 * rIn1,  0.0F, sz1 * rIn1,
                    110, 212, 255, segOuterA);
            // Bright icy-white leading razor edge
            WindGliderRenderer.emitDoubleQuad(transVc, mat,
                    sx0 * rMid0, 0.015F, sz0 * rMid0,
                    sx0 * rOut0, 0.015F, sz0 * rOut0,
                    sx1 * rOut1, 0.015F, sz1 * rOut1,
                    sx1 * rMid1, 0.015F, sz1 * rMid1,
                    238, 253, 255, segCoreA);
        }

        // Bright 4-pointed Cryo star glint riding the leading edge of the slash
        float leadX = Mth.sin(curEnd) * radius;
        float leadZ = Mth.cos(curEnd) * radius;
        poseStack.pushPose();
        poseStack.translate(leadX, 0.02F, leadZ);
        WindGliderRenderer.renderFourPointStar3D(transVc, poseStack.last().pose(),
                0.54F * fadeOut, 0.12F * fadeOut, 245, 255, 255, aCore, 130, 222, 255, aOuter);
        poseStack.popPose();

        poseStack.popPose();
    }

    /**
     * Ground Cryo Ice-Spike Pillar Eruption (style 16, matching f_10 & f_26).
     * Triggered on NA3 thrust endpoint, NA5 Imperial Slam finisher, Stellar Punishment, and Ultimate impact.
     */
    private static void renderCryoPillarEruption(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            Vec3 camPos,
            ClientAuraTracker.ActiveArc arc,
            long now
    ) {
        float totalMs = Math.max(1.0F, (float) (arc.expireTime - arc.startTime));
        float prog = Mth.clamp((now - arc.startTime) / totalMs, 0.0F, 1.0F);
        float erupt = WindGliderRenderer.smoothStep01(prog / 0.18F);
        float fade = (prog < 0.58F) ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((prog - 0.58F) / 0.42F);
        int aSolid = Math.max(18, Math.round(235.0F * fade));
        int aGlow = Math.max(12, Math.round(195.0F * fade));

        float maxH = (float) Mth.clamp(arc.end.y - arc.start.y, 1.8D, 4.8D);
        Vec3 posCam = arc.start.subtract(camPos);

        poseStack.pushPose();
        poseStack.translate(posCam.x, posCam.y, posCam.z);

        // PASS 1 (getMeteorSolid): Central tall jagged Cryo ice spire + 5 surrounding outward-tilted ice blades
        VertexConsumer solidVc = bufferSource.getBuffer(ClientAuraRenderer.getMeteorSolid());
        drawIceSpire(solidVc, poseStack.last().pose(),
                0.38F * erupt, 0.38F * erupt, maxH * 0.44F * erupt, maxH * erupt,
                92, 184, 248, 178, 238, 255, 248, 255, 255, aSolid);
        for (int i = 0; i < 5; i++) {
            float angDeg = i * 72.0F + 18.0F;
            float subH = maxH * (0.52F + (i % 2) * 0.18F) * erupt;
            float subR = 0.24F * erupt;
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(angDeg));
            poseStack.translate(0.46F * erupt, -0.06F, 0.0F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(-28.0F - (i % 2) * 12.0F));
            drawIceSpire(solidVc, poseStack.last().pose(),
                    subR, subR * 0.85F, subH * 0.45F, subH,
                    108, 198, 252, 192, 244, 255, 250, 255, 255, aSolid);
            poseStack.popPose();
        }

        // PASS 2 (getTranslucentNoDepthWrite): Expanding ground frost ring + rising 4-pointed Cryo star
        VertexConsumer transVc = bufferSource.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());
        Matrix4f gMat = poseStack.last().pose();
        float ringR = Mth.lerp(WindGliderRenderer.smoothStep01(prog / 0.45F), 0.45F, 2.35F);
        float ringIn = Math.max(0.10F, ringR - 0.38F);
        int segs = 24;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0D / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0D / segs);
            WindGliderRenderer.emitDoubleQuad(transVc, gMat,
                    Mth.cos(a0) * ringIn, 0.05F, Mth.sin(a0) * ringIn,
                    Mth.cos(a0) * ringR,  0.05F, Mth.sin(a0) * ringR,
                    Mth.cos(a1) * ringR,  0.05F, Mth.sin(a1) * ringR,
                    Mth.cos(a1) * ringIn, 0.05F, Mth.sin(a1) * ringIn,
                    195, 244, 255, aGlow);
        }

        // Rising 4-pointed Cryo star glint above the spike cluster
        poseStack.pushPose();
        poseStack.translate(0.0F, maxH * 0.65F * erupt + prog * 0.55F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(prog * 140.0F));
        WindGliderRenderer.renderFourPointStar3D(transVc, poseStack.last().pose(),
                0.52F * fade, 0.12F * fade, 242, 254, 255, aGlow, 125, 218, 255, aGlow);
        poseStack.popPose();

        poseStack.popPose();
    }

    /**
     * Aerial Cryo Bow Dive-Shot Beam (style 17, matching 9.05s..10.05s):
     * Blazing diagonal Cryo Star-Arrow beam from the mid-air bow straight into the ground impact,
     * followed by a towering vertical glacial light column and 4-pointed star flash.
     */
    private static void renderAerialBowDiveBeam(
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            Vec3 camPos,
            ClientAuraTracker.ActiveArc arc,
            long now
    ) {
        float totalMs = Math.max(1.0F, (float) (arc.expireTime - arc.startTime));
        float prog = Mth.clamp((now - arc.startTime) / totalMs, 0.0F, 1.0F);
        Vec3 diff = arc.end.subtract(arc.start);
        double len = diff.length();
        if (len < 1.0E-3D) return;
        Vec3 dir = diff.scale(1.0D / len);
        Vec3 startCam = arc.start.subtract(camPos);
        Vec3 endCam = arc.end.subtract(camPos);

        float reach = WindGliderRenderer.smoothStep01(prog / 0.18F);
        float fade = (prog < 0.30F) ? 1.0F : 1.0F - WindGliderRenderer.smoothStep01((prog - 0.30F) / 0.70F);
        int aBeam = Math.max(16, Math.round(230.0F * fade));
        int aCore = Math.max(22, Math.round(255.0F * fade));

        Vec3 tipCam = startCam.lerp(endCam, reach);
        Vec3 worldUp = Math.abs(dir.y) < 0.92D ? new Vec3(0.0D, 1.0D, 0.0D) : new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 side = dir.cross(worldUp).normalize();
        Vec3 perp = side.cross(dir).normalize();

        // PASS 1 (RenderType.lightning): Diagonal star-arrow beam + vertical glacial impact pillar
        VertexConsumer lightVc = bufferSource.getBuffer(RenderType.lightning());
        Matrix4f lMat = poseStack.last().pose();
        ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, startCam, tipCam, side, 0.34D * fade, 110, 214, 255, aBeam);
        ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, startCam, tipCam, perp, 0.34D * fade, 110, 214, 255, aBeam);
        ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, startCam, tipCam, side, 0.13D * fade, 245, 254, 255, aCore);
        ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, startCam, tipCam, perp, 0.13D * fade, 245, 254, 255, aCore);

        if (prog >= 0.14F) {
            float pFade = (prog < 0.42F) ? WindGliderRenderer.smoothStep01((prog - 0.14F) / 0.12F)
                    : 1.0F - WindGliderRenderer.smoothStep01((prog - 0.42F) / 0.58F);
            int aCol = Math.max(14, Math.round(215.0F * pFade));
            Vec3 colTop = endCam.add(0.0D, 11.5D, 0.0D);
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, colTop, endCam, new Vec3(1.0D, 0.0D, 0.0D), 0.58D * pFade, 125, 222, 255, aCol);
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, colTop, endCam, new Vec3(0.0D, 0.0D, 1.0D), 0.58D * pFade, 125, 222, 255, aCol);
            ElementalReactionBadgeRenderer.drawQuadRibbon(lightVc, lMat, colTop, endCam, new Vec3(0.707D, 0.0D, 0.707D), 0.24D * pFade, 245, 255, 255, Math.min(255, aCol + 35));
        }

        // PASS 2 (getTranslucentNoDepthWrite): Impact 4-pointed Cryo star burst & ground shockwave ring
        if (prog >= 0.14F) {
            float iu = Mth.clamp((prog - 0.14F) / 0.86F, 0.0F, 1.0F);
            float ringFade = 1.0F - WindGliderRenderer.smoothStep01((iu - 0.25F) / 0.75F);
            int aRing = Math.max(14, Math.round(220.0F * ringFade));
            VertexConsumer transVc = bufferSource.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());
            poseStack.pushPose();
            poseStack.translate(endCam.x, endCam.y + 0.06F, endCam.z);
            Matrix4f gMat = poseStack.last().pose();
            float rOut = Mth.lerp(WindGliderRenderer.smoothStep01(iu / 0.50F), 0.65F, 4.85F);
            float rIn = Math.max(0.15F, rOut - 0.58F);
            int segs = 28;
            for (int i = 0; i < segs; i++) {
                float a0 = (float) (i * Math.PI * 2.0D / segs);
                float a1 = (float) ((i + 1) * Math.PI * 2.0D / segs);
                WindGliderRenderer.emitDoubleQuad(transVc, gMat,
                        Mth.cos(a0) * rIn, 0.0F, Mth.sin(a0) * rIn,
                        Mth.cos(a0) * rOut, 0.0F, Mth.sin(a0) * rOut,
                        Mth.cos(a1) * rOut, 0.0F, Mth.sin(a1) * rOut,
                        Mth.cos(a1) * rIn, 0.0F, Mth.sin(a1) * rIn,
                        200, 246, 255, aRing);
            }
            poseStack.pushPose();
            poseStack.translate(0.0F, 1.15F, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(iu * 120.0F));
            WindGliderRenderer.renderFourPointStar3D(transVc, poseStack.last().pose(),
                    1.15F * ringFade, 0.22F * ringFade, 248, 255, 255, aRing, 120, 218, 255, aRing);
            poseStack.popPose();
            poseStack.popPose();
        }
    }

    private static float stepIdleFade(ClientAuraTracker.AuraDisplayData d, long nowMs) {
        if (d == null) return 0.0F;
        if (d.tsaritsaIdleLastMs <= 0L) {
            d.tsaritsaIdleLastMs = nowMs;
            if (d.tsaritsaIdle) {
                d.tsaritsaIdleFade = Math.min(1.0F, d.tsaritsaIdleFade + 0.016F / 0.90F);
            }
        } else if (nowMs > d.tsaritsaIdleLastMs) {
            float dt = Math.min(0.1F, (nowMs - d.tsaritsaIdleLastMs) / 1000.0F);
            d.tsaritsaIdleLastMs = nowMs;
            if (d.tsaritsaIdle) {
                d.tsaritsaIdleFade = Math.min(1.0F, d.tsaritsaIdleFade + dt / 0.90F);
            } else {
                d.tsaritsaIdleFade = Math.max(0.0F, d.tsaritsaIdleFade - dt / 0.35F);
            }
        }
        return WindGliderRenderer.smoothStep01(d.tsaritsaIdleFade);
    }

    public static boolean applyIdleHumanoidPose(LivingEntity entity, HumanoidModel<?> model, float ageInTicks) {
        if (entity.isUsingItem() || entity.swinging) {
            ClientAuraTracker.AuraDisplayData dAct = ClientAuraTracker.get(entity.getId());
            if (dAct != null) {
                dAct.tsaritsaIdle = false;
                dAct.tsaritsaIdleFade = 0.0F;
                dAct.tsaritsaIdleYawSet = false;
            }
            return false;
        }
        if (!ClientAuraTracker.isTsaritsaIdle(entity.getId())) {
            ClientAuraTracker.AuraDisplayData dOff = ClientAuraTracker.get(entity.getId());
            if (dOff != null) dOff.tsaritsaIdleYawSet = false;
            return false;
        }
        ClientAuraTracker.AuraDisplayData d = ClientAuraTracker.get(entity.getId());
        float w = stepIdleFade(d, System.currentTimeMillis());
        if (w <= 0.01F) {
            if (d != null && !d.tsaritsaIdle) d.tsaritsaIdleYawSet = false;
            return false;
        }


        float sitDropY = 3.0F * w;
        model.body.y += sitDropY;
        model.head.y += sitDropY;
        model.hat.y += sitDropY;
        model.rightArm.y += sitDropY;
        model.leftArm.y += sitDropY;
        model.rightLeg.y += sitDropY;
        model.leftLeg.y += sitDropY;

        // Leaning slightly forward reviewing documents on the floating ice desk; head gently sways side-to-side reading
        float headSwayY = Mth.sin(ageInTicks * 0.06F) * 0.14F;
        float headTiltZ = Mth.sin(ageInTicks * 0.045F) * 0.06F;
        model.body.xRot = Mth.lerp(w, model.body.xRot, 0.08F);
        model.head.xRot = Mth.lerp(w, model.head.xRot, 0.36F + Mth.sin(ageInTicks * 0.09F) * 0.03F);
        model.head.yRot = Mth.lerp(w, Mth.clamp(model.head.yRot, -0.45F, 0.45F), headSwayY);
        model.head.zRot = Mth.lerp(w, model.head.zRot, headTiltZ);
        model.hat.copyFrom(model.head);
        model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        // Synced 8.25s 2-page writing, page-turn (left hand), & inkwell-dip (right hand) cycle
        float writeTicks3p = (d != null && d.tsaritsaIdleStartMs > 0L) ? ((System.currentTimeMillis() - d.tsaritsaIdleStartMs) * 0.012F) : 0.0F;
        float[] ws3p = getTsaritsaWriteState(writeTicks3p);
        float handX3p = -ws3p[0] / 0.145F;
        float handZ3p = -ws3p[1] / 0.065F;
        float flipLift3p = ws3p[2];
        float cycleSec3p = ws3p[4];
        float pageFlipProg3p = (cycleSec3p >= 6.4F && cycleSec3p < 7.5F)
                ? WindGliderRenderer.smoothStep01((cycleSec3p - 6.4F) / 1.1F) : 0.0F;
        float pageFlipArc3p = Mth.sin(pageFlipProg3p * (float) Math.PI);
        float inkDip3p = (cycleSec3p >= 6.4F && cycleSec3p < 7.5F)
                ? Math.max(0.0F, Mth.sin(pageFlipProg3p * (float) Math.PI)) : 0.0F;
        model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, -1.135F - handZ3p * 0.065F - flipLift3p * 0.14F + inkDip3p * 0.14F);
        model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, -0.36F + handX3p * 0.14F);
        model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, -0.10F - handX3p * 0.05F - flipLift3p * 0.12F);
        model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, -0.78F);
        model.leftArm.yRot = Mth.lerp(w, model.leftArm.yRot, -0.24F);
        model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, 0.12F);
        // Crossed regal seated legs under the floating desk
        model.rightLeg.xRot = Mth.lerp(w, model.rightLeg.xRot, -1.42F);
        model.leftLeg.xRot = Mth.lerp(w, model.leftLeg.xRot, -1.24F);
        model.rightLeg.yRot = Mth.lerp(w, model.rightLeg.yRot, 0.34F);
        model.leftLeg.yRot = Mth.lerp(w, model.leftLeg.yRot, -0.20F);
        model.rightLeg.zRot = Mth.lerp(w, model.rightLeg.zRot, -0.16F);
        model.leftLeg.zRot = Mth.lerp(w, model.leftLeg.zRot, 0.08F);
        return true;
    }

    public static boolean setupFirstPersonQuillArmPose(
            net.minecraft.client.player.AbstractClientPlayer player,
            float partialTicks,
            net.minecraft.world.entity.HumanoidArm arm,
            PoseStack poseStack
    ) {
        if (player == null || !ClientAuraTracker.isTsaritsaIdle(player.getId())) return false;
        if (player.isUsingItem() || player.swinging) return false;
        ClientAuraTracker.AuraDisplayData d = ClientAuraTracker.get(player.getId());
        float w = stepIdleFade(d, System.currentTimeMillis());
        if (w <= 0.01F) return false;
        if (d != null && !d.tsaritsaIdleYawSet) {
            d.tsaritsaIdleYaw = player.getViewYRot(partialTicks);
            d.tsaritsaIdleYawSet = true;
        }
        float targetPitch = player.getViewXRot(partialTicks);
        float camYaw = player.getViewYRot(partialTicks);
        float deskYaw = camYaw;
        float targetRelYaw = Mth.wrapDegrees(camYaw - deskYaw);

        poseStack.mulPose(Axis.XP.rotationDegrees(targetPitch));
        poseStack.mulPose(Axis.YP.rotationDegrees(targetRelYaw));
        float writeTicks1p = (d != null && d.tsaritsaIdleStartMs > 0L) ? ((System.currentTimeMillis() - d.tsaritsaIdleStartMs) * 0.012F) : 0.0F;
        float[] ws1p = getTsaritsaWriteState(writeTicks1p);
        float handX1p = -ws1p[0] / 0.145F; // -1 (left page) .. +1 (right page) .. +1.65 (inkwell)
        float handZ1p = -ws1p[1] / 0.065F; // -1 (top) .. +1 (bottom)
        float flipLift1p = ws1p[2];
        float cycleSec1p = ws1p[4];
        float pageFlipProg1p = (cycleSec1p >= 6.4F && cycleSec1p < 7.5F)
                ? WindGliderRenderer.smoothStep01((cycleSec1p - 6.4F) / 1.1F) : 0.0F;
        float pageFlipArc1p = Mth.sin(pageFlipProg1p * (float) Math.PI);
        float inkDip1p = (cycleSec1p >= 6.4F && cycleSec1p < 7.5F)
                ? Math.max(0.0F, Mth.sin(pageFlipProg1p * (float) Math.PI)) : 0.0F;

        if (arm == net.minecraft.world.entity.HumanoidArm.RIGHT) {
            // Right arm lowered another 1/3 onto desk & dips quill into inkwell during page flip
            poseStack.translate(-0.14F * w + handX1p * 0.075F * w, -0.49F * w - handZ1p * 0.030F * w + flipLift1p * 0.05F * w - inkDip1p * 0.06F * w, -0.22F * w);
            poseStack.mulPose(Axis.XP.rotationDegrees(-34.0F * w - handZ1p * 5.0F * w - flipLift1p * 6.0F * w - inkDip1p * 12.0F * w));
            poseStack.mulPose(Axis.YP.rotationDegrees(18.0F * w - handX1p * 10.0F * w));
            poseStack.mulPose(Axis.ZP.rotationDegrees(22.0F * w + flipLift1p * 8.0F * w));
            return true;
        } else {
            // Left arm shifted outward so it does not cover the book, resting calmly while book auto-flips
            poseStack.translate(-0.22F * w, -1.26F * w, -0.08F * w);
            poseStack.mulPose(Axis.XP.rotationDegrees(-32.0F * w));
            poseStack.mulPose(Axis.YP.rotationDegrees(-16.0F * w));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-20.0F * w));
            return true;
        }
    }

    private static float[] getTsaritsaWriteState(float timeTicks) {
        // 8.25s (165 ticks) cycle:
        // 0.00..5.60s: write lines 0..3 on left page (+X) and lines 4..6 on right page (-X)
        // 5.60..6.40s: draw a heart at the bottom of page 2 (-X)
        // 6.40..7.50s: two-sided page flip from right (-X) to left (+X), revealing clean blank pages
        // 7.50..8.25s: settle quill smoothly onto top-left of fresh blank page
        int cycleIdx = (int) (timeTicks / 165.0F);
        float shapeFlag = (Math.abs(Integer.hashCode(cycleIdx)) % 2 == 1) ? 1.0F : 0.0F;
        float cycleSec = (timeTicks % 165.0F) / 20.0F;
        if (cycleSec < 5.6F) {
            float u = cycleSec / 5.6F;
            float varProg = Mth.clamp(u + 0.025F * Mth.sin(u * (float) Math.PI * 6.0F), 0.0F, 1.0F);
            float totalLines = varProg * 7.0F;
            int lineIdx = Math.min(6, (int) totalLines);
            float inLine = totalLines - lineIdx;
            float xStart = (lineIdx < 4) ? 0.142F : -0.028F;
            float xEnd = (lineIdx < 4) ? 0.030F : -0.142F;
            float zCur = 0.062F - (lineIdx % 4) * 0.042F;
            float qx, qz, lift = 0.0F;
            if (inLine <= 0.84F) {
                float writeT = inLine / 0.84F;
                qx = Mth.lerp(writeT, xStart, xEnd);
                qz = zCur + Mth.sin(timeTicks * 0.45F) * 0.003F;
            } else {
                float retT = WindGliderRenderer.smoothStep01((inLine - 0.84F) / 0.16F);
                int nextIdx = lineIdx + 1;
                float nextX = (nextIdx < 4) ? 0.142F : (nextIdx < 7 ? -0.028F : -0.085F);
                float nextZ = (nextIdx < 7) ? (0.062F - (nextIdx % 4) * 0.042F) : -0.060F;
                qx = Mth.lerp(retT, xEnd, nextX);
                qz = Mth.lerp(retT, zCur, nextZ);
                lift = 0.25F * Mth.sin(retT * (float) Math.PI);
            }
            return new float[]{qx, qz, lift, varProg, cycleSec, shapeFlag};
        } else if (cycleSec < 6.4F) {
            // Draw either a Heart or a 5-pointed Star at bottom center of page 2 (-0.085F, -0.065F)
            float hp = Mth.clamp((cycleSec - 5.6F) / 0.8F, 0.0F, 1.0F);
            if (shapeFlag > 0.5F) {
                float[] sp = evalStarPoint(hp);
                return new float[]{-0.085F + sp[0], -0.065F + sp[1], 0.0F, 1.0F + hp, cycleSec, shapeFlag};
            }
            double theta = hp * Math.PI * 2.0D;
            float hx = (float) (16.0D * Math.pow(Math.sin(theta), 3)) * 0.0018F;
            float hz = (float) (13.0D * Math.cos(theta) - 5.0D * Math.cos(2.0D * theta) - 2.0D * Math.cos(3.0D * theta) - Math.cos(4.0D * theta)) * 0.0016F;
            return new float[]{-0.085F - hx, -0.065F + hz, 0.0F, 1.0F + hp, cycleSec, shapeFlag};
        } else if (cycleSec < 7.5F) {
            // Left hand flips page while right hand dips quill into the inkwell (-0.24F, -0.02F)
            float fp = WindGliderRenderer.smoothStep01((cycleSec - 6.4F) / 1.1F);
            float flipLift = (fp < 0.35F) ? Mth.sin((fp / 0.35F) * (float) Math.PI) * 0.7F
                    : -Mth.sin(((fp - 0.35F) / 0.65F) * (float) Math.PI) * 0.45F;
            float moveT = WindGliderRenderer.smoothStep01(fp / 0.42F);
            float qx = Mth.lerp(moveT, -0.085F, -0.24F);
            float qz = Mth.lerp(moveT, -0.065F, -0.02F);
            return new float[]{qx, qz, flipLift, 2.0F, cycleSec, shapeFlag};
        } else {
            // Lift quill from inkwell and settle onto top-left of fresh blank page
            float settle = WindGliderRenderer.smoothStep01((cycleSec - 7.5F) / 0.75F);
            float lift = Mth.sin(settle * (float) Math.PI) * 0.85F;
            float qx = Mth.lerp(settle, -0.24F, 0.142F);
            float qz = Mth.lerp(settle, -0.02F, 0.062F);
            return new float[]{qx, qz, lift, 0.0F, cycleSec, shapeFlag};
        }
    }

    private static void drawSquigglyCyrillicLine(
            VertexConsumer solidVc, Matrix4f mat,
            float xStart, float xFullEnd, float zBase,
            float y0, float y1, float lineFrac, int lineIdx
    ) {
        float[] lenScale = new float[]{ 1.00F, 0.72F, 0.94F, 0.58F, 0.96F, 0.68F, 0.85F };
        float scale = lenScale[Math.floorMod(lineIdx, lenScale.length)];
        float targetEnd = Mth.lerp(scale, xStart, xFullEnd);
        int totalSegs = 28;
        int drawnSegs = Math.max(1, Math.round(totalSegs * Mth.clamp(lineFrac, 0.0F, 1.0F)));
        float yTop = y1 + 0.0004F;
        float hw = 0.0032F;
        for (int s = 0; s < drawnSegs; s++) {
            // 1-2 clean word-space breaks per line while keeping each word completely continuous
            if ((s == 11 && lineIdx % 2 == 0) || (s == 17 && lineIdx % 2 == 1) || (s == 21 && lineIdx % 3 == 0)) {
                continue;
            }
            float f0 = s / (float) totalSegs;
            float f1 = (s + 1) / (float) totalSegs;
            float sx0 = Mth.lerp(f0, xStart, targetEnd);
            float sx1 = Mth.lerp(f1, xStart, targetEnd);
            float w0 = Mth.sin(s * 1.15F + lineIdx * 1.9F) * 0.0055F + Mth.cos(s * 2.1F + lineIdx) * 0.0022F;
            float w1 = Mth.sin((s + 1) * 1.15F + lineIdx * 1.9F) * 0.0055F + Mth.cos((s + 1) * 2.1F + lineIdx) * 0.0022F;
            float z0 = zBase + 0.004F + w0;
            float z1 = zBase + 0.004F + w1;
            // Continuous connected cursive ribbon quad (top & bottom)
            ClientAuraRenderer.emitCrystalQuad(solidVc, mat,
                    sx0, yTop, z0 - hw, 36, 62, 128, 255,
                    sx1, yTop, z1 - hw, 36, 62, 128, 255,
                    sx1, yTop, z1 + hw, 36, 62, 128, 255,
                    sx0, yTop, z0 + hw, 36, 62, 128, 255);
            ClientAuraRenderer.emitCrystalQuad(solidVc, mat,
                    sx0, yTop, z0 + hw, 36, 62, 128, 255,
                    sx1, yTop, z1 + hw, 36, 62, 128, 255,
                    sx1, yTop, z1 - hw, 36, 62, 128, 255,
                    sx0, yTop, z0 - hw, 36, 62, 128, 255);
        }
    }

    private static float[] evalStarPoint(float t) {
        float segF = Mth.clamp(t, 0.0F, 0.9999F) * 10.0F;
        int idx = (int) segF;
        float frac = segF - idx;
        double a0 = Math.PI * 0.5D + idx * (Math.PI / 5.0D);
        double a1 = Math.PI * 0.5D + (idx + 1) * (Math.PI / 5.0D);
        float r0 = (idx % 2 == 0) ? 0.030F : 0.012F;
        float r1 = ((idx + 1) % 2 == 0) ? 0.030F : 0.012F;
        float x0 = (float) Math.cos(a0) * r0;
        float z0 = (float) Math.sin(a0) * r0;
        float x1 = (float) Math.cos(a1) * r1;
        float z1 = (float) Math.sin(a1) * r1;
        return new float[]{Mth.lerp(frac, x0, x1), Mth.lerp(frac, z0, z1)};
    }

    private static void drawConnectedShape(
            VertexConsumer solidVc, Matrix4f mat,
            float y, float prog, boolean drawStar
    ) {
        int totalSegs = drawStar ? 10 : 48;
        int drawnSegs = Math.max(1, Math.round(totalSegs * Mth.clamp(prog, 0.0F, 1.0F)));
        float hw = 0.0028F;
        for (int s = 0; s < drawnSegs; s++) {
            float t0 = s / (float) totalSegs;
            float t1 = (s + 1) / (float) totalSegs;
            float x0, z0, x1, z1;
            if (drawStar) {
                float[] p0 = evalStarPoint(t0);
                float[] p1 = evalStarPoint(t1 % 1.0F);
                x0 = -0.085F + p0[0];
                z0 = -0.065F + p0[1];
                x1 = -0.085F + p1[0];
                z1 = -0.065F + p1[1];
            } else {
                double th0 = t0 * Math.PI * 2.0D;
                double th1 = t1 * Math.PI * 2.0D;
                float hx0 = (float) (16.0D * Math.pow(Math.sin(th0), 3)) * 0.0018F;
                float hz0 = (float) (13.0D * Math.cos(th0) - 5.0D * Math.cos(2.0D * th0) - 2.0D * Math.cos(3.0D * th0) - Math.cos(4.0D * th0)) * 0.0016F;
                float hx1 = (float) (16.0D * Math.pow(Math.sin(th1), 3)) * 0.0018F;
                float hz1 = (float) (13.0D * Math.cos(th1) - 5.0D * Math.cos(2.0D * th1) - 2.0D * Math.cos(3.0D * th1) - Math.cos(4.0D * th1)) * 0.0016F;
                x0 = -0.085F - hx0;
                z0 = -0.065F + hz0;
                x1 = -0.085F - hx1;
                z1 = -0.065F + hz1;
            }
            float dx = x1 - x0;
            float dz = z1 - z0;
            float len = Mth.sqrt(dx * dx + dz * dz);
            if (len < 1.0e-5F) continue;
            float nx = (-dz / len) * hw;
            float nz = (dx / len) * hw;
            ClientAuraRenderer.emitCrystalQuad(solidVc, mat,
                    x0 - nx, y, z0 - nz, 48, 82, 168, 255,
                    x1 - nx, y, z1 - nz, 48, 82, 168, 255,
                    x1 + nx, y, z1 + nz, 48, 82, 168, 255,
                    x0 + nx, y, z0 + nz, 48, 82, 168, 255);
            ClientAuraRenderer.emitCrystalQuad(solidVc, mat,
                    x0 + nx, y, z0 + nz, 48, 82, 168, 255,
                    x1 + nx, y, z1 + nz, 48, 82, 168, 255,
                    x1 - nx, y, z1 - nz, 48, 82, 168, 255,
                    x0 - nx, y, z0 - nz, 48, 82, 168, 255);
        }
    }

    private static void drawIceSpire(
            VertexConsumer vc, Matrix4f mat,
            float baseRx, float baseRz, float midH, float tipH,
            int r0, int g0, int b0,
            int r1, int g1, int b1,
            int rTip, int gTip, int bTip,
            int alpha
    ) {
        float midRx = baseRx * 0.58F;
        float midRz = baseRz * 0.58F;
        // Bottom cap
        ClientAuraRenderer.emitCrystalQuad(vc, mat,
                -baseRx, 0.0F, -baseRz, r0, g0, b0, alpha,
                 baseRx, 0.0F, -baseRz, r0, g0, b0, alpha,
                 baseRx, 0.0F,  baseRz, r0, g0, b0, alpha,
                -baseRx, 0.0F,  baseRz, r0, g0, b0, alpha);
        // 4 tapered shaft faces (base -> mid)
        ClientAuraRenderer.emitCrystalQuad(vc, mat,
                -baseRx, 0.0F,  baseRz, r0, g0, b0, alpha,
                 baseRx, 0.0F,  baseRz, r0, g0, b0, alpha,
                 midRx,  midH,  midRz,  r1, g1, b1, alpha,
                -midRx,  midH,  midRz,  r1, g1, b1, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat,
                 baseRx, 0.0F, -baseRz, r0, g0, b0, alpha,
                -baseRx, 0.0F, -baseRz, r0, g0, b0, alpha,
                -midRx,  midH, -midRz,  r1, g1, b1, alpha,
                 midRx,  midH, -midRz,  r1, g1, b1, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat,
                -baseRx, 0.0F, -baseRz, r0, g0, b0, alpha,
                -baseRx, 0.0F,  baseRz, r0, g0, b0, alpha,
                -midRx,  midH,  midRz,  r1, g1, b1, alpha,
                -midRx,  midH, -midRz,  r1, g1, b1, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat,
                 baseRx, 0.0F,  baseRz, r0, g0, b0, alpha,
                 baseRx, 0.0F, -baseRz, r0, g0, b0, alpha,
                 midRx,  midH, -midRz,  r1, g1, b1, alpha,
                 midRx,  midH,  midRz,  r1, g1, b1, alpha);
        // 4 sharp pyramid faces converging to needle tip (0, tipH, 0)
        ClientAuraRenderer.emitCrystalQuad(vc, mat,
                -midRx, midH,  midRz, r1, g1, b1, alpha,
                 midRx, midH,  midRz, r1, g1, b1, alpha,
                 0.0F,  tipH,  0.0F,  rTip, gTip, bTip, alpha,
                 0.0F,  tipH,  0.0F,  rTip, gTip, bTip, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat,
                 midRx, midH, -midRz, r1, g1, b1, alpha,
                -midRx, midH, -midRz, r1, g1, b1, alpha,
                 0.0F,  tipH,  0.0F,  rTip, gTip, bTip, alpha,
                 0.0F,  tipH,  0.0F,  rTip, gTip, bTip, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat,
                -midRx, midH, -midRz, r1, g1, b1, alpha,
                -midRx, midH,  midRz, r1, g1, b1, alpha,
                 0.0F,  tipH,  0.0F,  rTip, gTip, bTip, alpha,
                 0.0F,  tipH,  0.0F,  rTip, gTip, bTip, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat,
                 midRx, midH,  midRz, r1, g1, b1, alpha,
                 midRx, midH, -midRz, r1, g1, b1, alpha,
                 0.0F,  tipH,  0.0F,  rTip, gTip, bTip, alpha,
                 0.0F,  tipH,  0.0F,  rTip, gTip, bTip, alpha);
    }

    private static void drawCrystalShard(
            VertexConsumer vc, Matrix4f mat,
            float rx, float rz, float halfH,
            int rMid, int gMid, int bMid,
            int rTip, int gTip, int bTip,
            int alpha
    ) {
        // Upper pyramid
        ClientAuraRenderer.emitCrystalQuad(vc, mat, -rx, 0.0F, rz, rMid, gMid, bMid, alpha, rx, 0.0F, rz, rMid, gMid, bMid, alpha, 0.0F, halfH, 0.0F, rTip, gTip, bTip, alpha, 0.0F, halfH, 0.0F, rTip, gTip, bTip, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat, rx, 0.0F, -rz, rMid, gMid, bMid, alpha, -rx, 0.0F, -rz, rMid, gMid, bMid, alpha, 0.0F, halfH, 0.0F, rTip, gTip, bTip, alpha, 0.0F, halfH, 0.0F, rTip, gTip, bTip, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat, -rx, 0.0F, -rz, rMid, gMid, bMid, alpha, -rx, 0.0F, rz, rMid, gMid, bMid, alpha, 0.0F, halfH, 0.0F, rTip, gTip, bTip, alpha, 0.0F, halfH, 0.0F, rTip, gTip, bTip, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat, rx, 0.0F, rz, rMid, gMid, bMid, alpha, rx, 0.0F, -rz, rMid, gMid, bMid, alpha, 0.0F, halfH, 0.0F, rTip, gTip, bTip, alpha, 0.0F, halfH, 0.0F, rTip, gTip, bTip, alpha);
        // Lower inverted pyramid
        ClientAuraRenderer.emitCrystalQuad(vc, mat, rx, 0.0F, rz, rMid, gMid, bMid, alpha, -rx, 0.0F, rz, rMid, gMid, bMid, alpha, 0.0F, -halfH, 0.0F, rTip, gTip, bTip, alpha, 0.0F, -halfH, 0.0F, rTip, gTip, bTip, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat, -rx, 0.0F, -rz, rMid, gMid, bMid, alpha, rx, 0.0F, -rz, rMid, gMid, bMid, alpha, 0.0F, -halfH, 0.0F, rTip, gTip, bTip, alpha, 0.0F, -halfH, 0.0F, rTip, gTip, bTip, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat, -rx, 0.0F, rz, rMid, gMid, bMid, alpha, -rx, 0.0F, -rz, rMid, gMid, bMid, alpha, 0.0F, -halfH, 0.0F, rTip, gTip, bTip, alpha, 0.0F, -halfH, 0.0F, rTip, gTip, bTip, alpha);
        ClientAuraRenderer.emitCrystalQuad(vc, mat, rx, 0.0F, -rz, rMid, gMid, bMid, alpha, rx, 0.0F, rz, rMid, gMid, bMid, alpha, 0.0F, -halfH, 0.0F, rTip, gTip, bTip, alpha, 0.0F, -halfH, 0.0F, rTip, gTip, bTip, alpha);
    }

    private static void drawThroneTexturedBox(
            VertexConsumer vc, Matrix4f mat,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float u0, float v0, float u1, float v1
    ) {
        int ov = net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        int lt = 0xF000F0;
        // Top (+Y)
        vc.addVertex(mat, x0, y1, z0).setColor(255, 255, 255, 255).setUv(u0, v0).setOverlay(ov).setLight(lt).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, x0, y1, z1).setColor(255, 255, 255, 255).setUv(u0, v1).setOverlay(ov).setLight(lt).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, x1, y1, z1).setColor(255, 255, 255, 255).setUv(u1, v1).setOverlay(ov).setLight(lt).setNormal(0.0F, 1.0F, 0.0F);
        vc.addVertex(mat, x1, y1, z0).setColor(255, 255, 255, 255).setUv(u1, v0).setOverlay(ov).setLight(lt).setNormal(0.0F, 1.0F, 0.0F);
        // Bottom (-Y)
        vc.addVertex(mat, x0, y0, z1).setColor(215, 230, 245, 255).setUv(u0, v1).setOverlay(ov).setLight(lt).setNormal(0.0F, -1.0F, 0.0F);
        vc.addVertex(mat, x0, y0, z0).setColor(215, 230, 245, 255).setUv(u0, v0).setOverlay(ov).setLight(lt).setNormal(0.0F, -1.0F, 0.0F);
        vc.addVertex(mat, x1, y0, z0).setColor(215, 230, 245, 255).setUv(u1, v0).setOverlay(ov).setLight(lt).setNormal(0.0F, -1.0F, 0.0F);
        vc.addVertex(mat, x1, y0, z1).setColor(215, 230, 245, 255).setUv(u1, v1).setOverlay(ov).setLight(lt).setNormal(0.0F, -1.0F, 0.0F);
        // North (-Z)
        vc.addVertex(mat, x1, y1, z0).setColor(235, 244, 255, 255).setUv(u1, v0).setOverlay(ov).setLight(lt).setNormal(0.0F, 0.0F, -1.0F);
        vc.addVertex(mat, x1, y0, z0).setColor(235, 244, 255, 255).setUv(u1, v1).setOverlay(ov).setLight(lt).setNormal(0.0F, 0.0F, -1.0F);
        vc.addVertex(mat, x0, y0, z0).setColor(235, 244, 255, 255).setUv(u0, v1).setOverlay(ov).setLight(lt).setNormal(0.0F, 0.0F, -1.0F);
        vc.addVertex(mat, x0, y1, z0).setColor(235, 244, 255, 255).setUv(u0, v0).setOverlay(ov).setLight(lt).setNormal(0.0F, 0.0F, -1.0F);
        // South (+Z)
        vc.addVertex(mat, x0, y1, z1).setColor(245, 250, 255, 255).setUv(u0, v0).setOverlay(ov).setLight(lt).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(mat, x0, y0, z1).setColor(245, 250, 255, 255).setUv(u0, v1).setOverlay(ov).setLight(lt).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(mat, x1, y0, z1).setColor(245, 250, 255, 255).setUv(u1, v1).setOverlay(ov).setLight(lt).setNormal(0.0F, 0.0F, 1.0F);
        vc.addVertex(mat, x1, y1, z1).setColor(245, 250, 255, 255).setUv(u1, v0).setOverlay(ov).setLight(lt).setNormal(0.0F, 0.0F, 1.0F);
        // West (-X)
        vc.addVertex(mat, x0, y1, z0).setColor(235, 244, 255, 255).setUv(u0, v0).setOverlay(ov).setLight(lt).setNormal(-1.0F, 0.0F, 0.0F);
        vc.addVertex(mat, x0, y0, z0).setColor(235, 244, 255, 255).setUv(u0, v1).setOverlay(ov).setLight(lt).setNormal(-1.0F, 0.0F, 0.0F);
        vc.addVertex(mat, x0, y0, z1).setColor(235, 244, 255, 255).setUv(u1, v1).setOverlay(ov).setLight(lt).setNormal(-1.0F, 0.0F, 0.0F);
        vc.addVertex(mat, x0, y1, z1).setColor(235, 244, 255, 255).setUv(u1, v0).setOverlay(ov).setLight(lt).setNormal(-1.0F, 0.0F, 0.0F);
        // East (+X)
        vc.addVertex(mat, x1, y1, z1).setColor(235, 244, 255, 255).setUv(u1, v0).setOverlay(ov).setLight(lt).setNormal(1.0F, 0.0F, 0.0F);
        vc.addVertex(mat, x1, y0, z1).setColor(235, 244, 255, 255).setUv(u1, v1).setOverlay(ov).setLight(lt).setNormal(1.0F, 0.0F, 0.0F);
        vc.addVertex(mat, x1, y0, z0).setColor(235, 244, 255, 255).setUv(u0, v1).setOverlay(ov).setLight(lt).setNormal(1.0F, 0.0F, 0.0F);
        vc.addVertex(mat, x1, y1, z0).setColor(235, 244, 255, 255).setUv(u0, v0).setOverlay(ov).setLight(lt).setNormal(1.0F, 0.0F, 0.0F);
    }

    private static void renderFloatingDeskAndItems(
            PoseStack poseStack,
            MultiBufferSource buffer,
            float time,
            float deskBob,
            boolean firstPerson
    ) {
        VertexConsumer solidVc = buffer.getBuffer(ClientAuraRenderer.getMeteorSolid());
        poseStack.pushPose();
        if (!firstPerson) {
            poseStack.translate(0.0F, deskBob, 0.66F);
        } else {
            poseStack.translate(0.0F, deskBob, 0.0F);
        }
        Matrix4f dMat = poseStack.last().pose();
        // Wider & thicker floating ice slab textured with the Tsaritsa throne ice pattern + frosted outer rim
        VertexConsumer deskTexVc = buffer.getBuffer(RenderType.entityTranslucent(TSARITSA_THRONE_TEXTURE));
        drawThroneTexturedBox(deskTexVc, dMat, -0.86F, 0.768F, -0.34F, 0.86F, 0.864F, 0.34F,
                79.0F / 128.0F, 20.0F / 128.0F, 95.0F / 128.0F, 35.0F / 128.0F);
        drawThroneTexturedBox(deskTexVc, dMat, -0.885F, 0.804F, -0.365F, 0.885F, 0.868F, 0.365F,
                34.0F / 128.0F, 48.0F / 128.0F, 48.0F / 128.0F, 62.0F / 128.0F);
        solidVc = buffer.getBuffer(ClientAuraRenderer.getMeteorSolid());

        // 4 sharp tiny crystal corner tips on the floating desk
        for (int sx : new int[]{-1, 1}) {
            for (int sz : new int[]{-1, 1}) {
                poseStack.pushPose();
                poseStack.translate(sx * 0.885F, 0.836F, sz * 0.365F);
                poseStack.mulPose(Axis.ZP.rotationDegrees(-sx * 90.0F));
                drawIceSpire(solidVc, poseStack.last().pose(), 0.018F, 0.018F, 0.03F, 0.085F,
                        155, 228, 255, 210, 248, 255, 250, 255, 255, 255);
                poseStack.popPose();
            }
        }

        // Center: Open Royal Dossier / Book + Inkwell
        ZhongliVisualRenderer.drawJadeArmorBox(solidVc, dMat, -0.18F, 0.868F, -0.12F, 0.18F, 0.888F, 0.12F, 42, 68, 122, 255);
        ZhongliVisualRenderer.drawJadeArmorBox(solidVc, dMat, -0.165F, 0.888F, -0.105F, -0.01F, 0.911F, 0.105F, 244, 236, 218, 255);
        ZhongliVisualRenderer.drawJadeArmorBox(solidVc, dMat, 0.01F, 0.888F, -0.105F, 0.165F, 0.911F, 0.105F, 244, 236, 218, 255);
        ZhongliVisualRenderer.drawJadeArmorBox(solidVc, dMat, -0.27F, 0.868F, -0.05F, -0.21F, 0.928F, 0.01F, 32, 42, 72, 255);

        // Both pages start 100% blank white; writes Left (+X) then Right (-X) top-to-bottom, left-to-right, then flips to 2 blank pages
        float[] ws = getTsaritsaWriteState(time);
        float qx = ws[0];
        float qz = ws[1];
        float flipLift = ws[2] * 0.065F;
        float varProg = ws[3];
        float cycleSec = ws[4];
        // Left page (+X) & Right page (-X) ink:
        // Once page flip starts (6.4s), right page underneath is already clean blank white;
        // left page stays inked until flip lands (7.45s), while the flipping page has ink on its front face and blank white on its back face!
        float lineProg = Mth.clamp(varProg, 0.0F, 1.0F);
        float heartProg = Mth.clamp(varProg - 1.0F, 0.0F, 1.0F);
        if (cycleSec < 7.45F) {
            float totalLines = lineProg * 7.0F;
            int maxLine = (cycleSec < 6.4F) ? 7 : 4; // Right page is already clean blank under the flipping sheet
            for (int line = 0; line < maxLine; line++) {
                float lineFrac = Mth.clamp(totalLines - line, 0.0F, 1.0F);
                if (lineFrac <= 0.02F) continue;
                float lz = 0.058F - (line % 4) * 0.042F;
                if (line < 4) {
                    drawSquigglyCyrillicLine(solidVc, dMat, 0.142F, 0.030F, lz, 0.9112F, 0.9135F, lineFrac, line);
                } else {
                    drawSquigglyCyrillicLine(solidVc, dMat, -0.028F, -0.142F, lz, 0.9112F, 0.9135F, lineFrac, line);
                }
            }
            // Continuous connected Heart or 5-pointed Star ink line at bottom of page 2 while writing (5.6..6.4s)
            boolean drawStar = ws[5] > 0.5F;
            if (cycleSec < 6.4F && heartProg > 0.01F) {
                drawConnectedShape(solidVc, dMat, 0.9138F, heartProg, drawStar);
            }
        }
        // Two-sided flipping sheet (6.4..7.5s): front/top face carries page-2 ink & heart; back face is clean blank white
        if (cycleSec >= 6.4F && cycleSec < 7.5F) {
            float flipProg = WindGliderRenderer.smoothStep01((cycleSec - 6.4F) / 1.1F);
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.9125F, 0.0F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(-flipProg * 180.0F));
            Matrix4f fMat = poseStack.last().pose();
            // White two-sided parchment sheet
            ZhongliVisualRenderer.drawJadeArmorBox(solidVc, fMat, -0.155F, 0.0F, -0.102F, -0.004F, 0.003F, 0.102F, 248, 242, 228, 255);
            // Ink & heart ONLY on the top face (y > 0.003) so when flipped past 90 deg the back face is clean white!
            if (flipProg < 0.50F) {
                for (int line = 4; line < 7; line++) {
                    float lz = 0.058F - (line % 4) * 0.042F;
                    drawSquigglyCyrillicLine(solidVc, fMat, -0.028F, -0.142F, lz, 0.0032F, 0.0045F, 1.0F, line);
                }
                boolean drawStarFlip = ws[5] > 0.5F;
                drawConnectedShape(solidVc, fMat, 0.0048F, 1.0F, drawStarFlip);
            }
            poseStack.popPose();
        }
        poseStack.pushPose();
        poseStack.translate(qx, 0.914F + flipLift, qz);
        poseStack.mulPose(Axis.ZP.rotationDegrees(26.0F + Mth.sin(time * 0.35F) * 5.0F));
        poseStack.mulPose(Axis.XP.rotationDegrees(-18.0F));
        Matrix4f qMat = poseStack.last().pose();
        ZhongliVisualRenderer.drawJadeArmorBox(solidVc, qMat, -0.010F, 0.0F, -0.010F, 0.010F, 0.14F, 0.010F, 215, 248, 255, 255);
        ZhongliVisualRenderer.drawJadeArmorBox(solidVc, qMat, -0.022F, 0.07F, -0.005F, 0.022F, 0.19F, 0.005F, 155, 228, 255, 255);
        poseStack.popPose();

        // Left side of desk (+X): Neat stack of 4 books & parchment
        for (int b = 0; b < 4; b++) {
            float by = 0.868F + b * 0.048F;
            float rot = (b % 2 == 0) ? 4.0F : -6.0F;
            poseStack.pushPose();
            poseStack.translate(-0.46F, by, 0.02F);
            poseStack.mulPose(Axis.YP.rotationDegrees(rot));
            Matrix4f bMat = poseStack.last().pose();
            int cr = (b % 2 == 0) ? 55 : 85;
            int cg = (b % 2 == 0) ? 88 : 148;
            int cb = (b % 2 == 0) ? 148 : 215;
            ZhongliVisualRenderer.drawJadeArmorBox(solidVc, bMat, -0.13F, 0.0F, -0.10F, 0.13F, 0.036F, 0.10F, cr, cg, cb, 255);
            ZhongliVisualRenderer.drawJadeArmorBox(solidVc, bMat, -0.115F, 0.036F, -0.088F, 0.115F, 0.048F, 0.088F, 242, 234, 216, 255);
            poseStack.popPose();
        }

        // Right side of desk (-X): Tall stack of 8 documents/tomes
        for (int b = 0; b < 8; b++) {
            float by = 0.868F + b * 0.046F;
            float rot = ((b * 11) % 17) - 8.0F;
            float ox = ((b % 3) - 1) * 0.012F;
            poseStack.pushPose();
            poseStack.translate(0.48F + ox, by, -0.02F);
            poseStack.mulPose(Axis.YP.rotationDegrees(rot));
            Matrix4f bMat = poseStack.last().pose();
            boolean blueCover = (b % 3 == 0);
            if (blueCover) {
                ZhongliVisualRenderer.drawJadeArmorBox(solidVc, bMat, -0.14F, 0.0F, -0.11F, 0.14F, 0.032F, 0.11F, 48, 82, 145, 255);
                ZhongliVisualRenderer.drawJadeArmorBox(solidVc, bMat, -0.125F, 0.032F, -0.095F, 0.125F, 0.046F, 0.095F, 242, 234, 214, 255);
            } else {
                ZhongliVisualRenderer.drawJadeArmorBox(solidVc, bMat, -0.135F, 0.0F, -0.105F, 0.135F, 0.042F, 0.105F, 238, 232, 216, 255);
                ZhongliVisualRenderer.drawJadeArmorBox(solidVc, bMat, -0.138F, 0.016F, -0.108F, 0.138F, 0.024F, 0.108F, 135, 198, 245, 255);
            }
            poseStack.popPose();
        }
        VertexConsumer transVc = buffer.getBuffer(ClientAuraRenderer.getTranslucentNoDepthWrite());
        ClientAuraRenderer.emitCrystalQuad(transVc, dMat,
                -0.68F, 0.832F, -0.22F, 145, 228, 255, 130,
                 0.68F, 0.832F, -0.22F, 145, 228, 255, 130,
                 0.68F, 0.832F,  0.22F, 145, 228, 255, 130,
                -0.68F, 0.832F,  0.22F, 145, 228, 255, 130);
        poseStack.popPose();
    }

    public static void renderIdleThrone(LivingEntity entity, PoseStack poseStack, MultiBufferSource buffer) {
        int id = entity.getId();
        if (entity.isUsingItem() || entity.swinging) {
            ClientAuraTracker.AuraDisplayData dAct = ClientAuraTracker.get(id);
            if (dAct != null) {
                dAct.tsaritsaIdle = false;
                dAct.tsaritsaIdleFade = 0.0F;
                dAct.tsaritsaIdleYawSet = false;
            }
            return;
        }
        if (!ClientAuraTracker.isTsaritsaIdle(id)) return;
        ClientAuraTracker.AuraDisplayData d = ClientAuraTracker.get(id);
        float fade = stepIdleFade(d, System.currentTimeMillis());
        if (fade <= 0.01F) return;

        Minecraft mc = Minecraft.getInstance();
        boolean isFirstPersonSelf = mc.player != null && id == mc.player.getId() && mc.options.getCameraType().isFirstPerson();
        float pt = mc.getTimer().getGameTimeDeltaPartialTick(true);
        float time = entity.tickCount + pt;
        float deskBob = Mth.sin(time * 0.10F) * 0.014F;

        if (isFirstPersonSelf) {
            return;
        }

        float bodyYaw = (d != null && d.tsaritsaIdleYawSet) ? d.tsaritsaIdleYaw : Mth.rotLerp(pt, entity.yBodyRotO, entity.yBodyRot);

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        poseStack.translate(0.0F, 0.0F, -0.08F);
        poseStack.scale(fade, fade, fade);

        // 1-3. Blockbench 3D Tsaritsa Ice Throne Model
        poseStack.pushPose();
        float throneScale = 0.72F;
        poseStack.scale(-throneScale, -throneScale, throneScale);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        poseStack.translate(0.0F, -1.50F, 0.0F);
        VertexConsumer throneVc = buffer.getBuffer(RenderType.entityTranslucent(TSARITSA_THRONE_TEXTURE));
        getOrBakeThroneModel().renderToBuffer(poseStack, throneVc, 0xF000F0, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
        poseStack.popPose();

        // 4. Thin Floating Royal Ice Desk (NO support legs underneath, gently levitating!)
        float writeTime3p = (d != null && d.tsaritsaIdleStartMs > 0L) ? ((System.currentTimeMillis() - d.tsaritsaIdleStartMs) * 0.012F) : 0.0F;
        renderFloatingDeskAndItems(poseStack, buffer, writeTime3p, deskBob, false);

        // 5. Orbiting Pointed Cryo Crystal Shards around the throne
        VertexConsumer solidVc = buffer.getBuffer(ClientAuraRenderer.getMeteorSolid());
        for (int i = 0; i < 4; i++) {
            float ang = (float) (time * 0.06D + i * Math.PI * 0.5D);
            poseStack.pushPose();
            poseStack.translate(Mth.cos(ang) * 0.90F, 1.65F + Mth.sin(time * 0.12F + i) * 0.08F, -0.55F + Mth.sin(ang) * 0.18F);
            poseStack.mulPose(Axis.YP.rotationDegrees(time * 3.0F + i * 45.0F));
            drawCrystalShard(solidVc, poseStack.last().pose(), 0.048F, 0.048F, 0.14F, 135, 222, 255, 245, 254, 255, 255);
            poseStack.popPose();
        }

        poseStack.popPose();
    }
}
