package com.velorise.staves.client;

import com.velorise.staves.item.ArcaneStaffItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Function;

/**
 * Resolves extended pixel-art handheld weapon models (*_in_hand.json) when weapons
 * are rendered in first-person or third-person hands while preserving 16x16 icons
 * for GUI, ground, and item frames.
 */
public final class HandheldWeaponModelRegistry {
    public static final ResourceLocation ENGULFING_LIGHTNING_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/engulfing_lightning_in_hand");
    public static final ResourceLocation NETHERITE_ENGULFING_LIGHTNING_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_engulfing_lightning_in_hand");
    public static final ResourceLocation VORTEX_VANQUISHER_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/vortex_vanquisher_in_hand");
    public static final ResourceLocation NETHERITE_VORTEX_VANQUISHER_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_vortex_vanquisher_in_hand");
    public static final ResourceLocation THOUSAND_BLAZING_SUNS_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/thousand_blazing_suns_in_hand");
    public static final ResourceLocation NETHERITE_THOUSAND_BLAZING_SUNS_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_thousand_blazing_suns_in_hand");
    public static final ResourceLocation TSARITSA_SPEAR_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/tsaritsa_spear_in_hand");
    public static final ResourceLocation NETHERITE_TSARITSA_SPEAR_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_tsaritsa_spear_in_hand");
    public static final ResourceLocation SPLENDOR_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/splendor_of_tranquil_waters_in_hand");
    public static final ResourceLocation NETHERITE_SPLENDOR_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_splendor_of_tranquil_waters_in_hand");

    public static final ResourceLocation TSARITSA_BOW_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/tsaritsa_bow_in_hand");
    public static final ResourceLocation TSARITSA_BOW_HAND_PULL_0 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/tsaritsa_bow_in_hand_pulling_0");
    public static final ResourceLocation TSARITSA_BOW_HAND_PULL_1 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/tsaritsa_bow_in_hand_pulling_1");
    public static final ResourceLocation TSARITSA_BOW_HAND_PULL_2 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/tsaritsa_bow_in_hand_pulling_2");
    public static final ResourceLocation NETHERITE_TSARITSA_BOW_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_tsaritsa_bow_in_hand");
    public static final ResourceLocation NETHERITE_TSARITSA_BOW_HAND_PULL_0 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_tsaritsa_bow_in_hand_pulling_0");
    public static final ResourceLocation NETHERITE_TSARITSA_BOW_HAND_PULL_1 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_tsaritsa_bow_in_hand_pulling_1");
    public static final ResourceLocation NETHERITE_TSARITSA_BOW_HAND_PULL_2 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_tsaritsa_bow_in_hand_pulling_2");

    public static final ResourceLocation DAYBREAK_BOW_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/the_daybreak_chronicles_in_hand");
    public static final ResourceLocation DAYBREAK_BOW_HAND_PULL_0 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/the_daybreak_chronicles_in_hand_pulling_0");
    public static final ResourceLocation DAYBREAK_BOW_HAND_PULL_1 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/the_daybreak_chronicles_in_hand_pulling_1");
    public static final ResourceLocation DAYBREAK_BOW_HAND_PULL_2 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/the_daybreak_chronicles_in_hand_pulling_2");
    public static final ResourceLocation NETHERITE_DAYBREAK_BOW_HAND =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_the_daybreak_chronicles_in_hand");
    public static final ResourceLocation NETHERITE_DAYBREAK_BOW_HAND_PULL_0 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_the_daybreak_chronicles_in_hand_pulling_0");
    public static final ResourceLocation NETHERITE_DAYBREAK_BOW_HAND_PULL_1 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_the_daybreak_chronicles_in_hand_pulling_1");
    public static final ResourceLocation NETHERITE_DAYBREAK_BOW_HAND_PULL_2 =
            ResourceLocation.fromNamespaceAndPath("velorise_staves", "item/netherite_the_daybreak_chronicles_in_hand_pulling_2");

    public static final List<ResourceLocation> ALL_MODEL_LOCATIONS = List.of(
            ENGULFING_LIGHTNING_HAND,
            NETHERITE_ENGULFING_LIGHTNING_HAND,
            VORTEX_VANQUISHER_HAND,
            NETHERITE_VORTEX_VANQUISHER_HAND,
            THOUSAND_BLAZING_SUNS_HAND,
            NETHERITE_THOUSAND_BLAZING_SUNS_HAND,
            TSARITSA_SPEAR_HAND,
            NETHERITE_TSARITSA_SPEAR_HAND,
            SPLENDOR_HAND,
            NETHERITE_SPLENDOR_HAND,
            TSARITSA_BOW_HAND,
            TSARITSA_BOW_HAND_PULL_0,
            TSARITSA_BOW_HAND_PULL_1,
            TSARITSA_BOW_HAND_PULL_2,
            NETHERITE_TSARITSA_BOW_HAND,
            NETHERITE_TSARITSA_BOW_HAND_PULL_0,
            NETHERITE_TSARITSA_BOW_HAND_PULL_1,
            NETHERITE_TSARITSA_BOW_HAND_PULL_2,
            DAYBREAK_BOW_HAND,
            DAYBREAK_BOW_HAND_PULL_0,
            DAYBREAK_BOW_HAND_PULL_1,
            DAYBREAK_BOW_HAND_PULL_2,
            NETHERITE_DAYBREAK_BOW_HAND,
            NETHERITE_DAYBREAK_BOW_HAND_PULL_0,
            NETHERITE_DAYBREAK_BOW_HAND_PULL_1,
            NETHERITE_DAYBREAK_BOW_HAND_PULL_2
    );

    private static volatile Function<ResourceLocation, BakedModel> modelResolver;

    private HandheldWeaponModelRegistry() {}

    public static void setModelResolver(Function<ResourceLocation, BakedModel> resolver) {
        modelResolver = resolver;
    }

    public static boolean isInHandContext(ItemDisplayContext context) {
        return context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                || context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
    }

    public static BakedModel resolveHandheldModel(ItemStack stack, ItemDisplayContext displayContext, BakedModel original) {
        if (!isInHandContext(displayContext) || stack == null || stack.isEmpty()) {
            return original;
        }
        Function<ResourceLocation, BakedModel> resolver = modelResolver;
        if (resolver == null) {
            return original;
        }
        if (!(stack.getItem() instanceof ArcaneStaffItem staff)) {
            return original;
        }

        ArcaneStaffItem.Kind kind = ArcaneStaffItem.getEffectiveKind(stack);
        if (kind == null) {
            kind = staff.kind();
        }
        boolean netherite = staff.isNetherite();
        ResourceLocation targetId = resolveTargetLocation(stack, kind, netherite);
        if (targetId == null) {
            return original;
        }

        Minecraft mc = Minecraft.getInstance();
        ModelManager modelManager = mc.getModelManager();
        BakedModel resolved = resolver.apply(targetId);
        if (resolved == null || resolved == modelManager.getMissingModel()) {
            return original;
        }
        return resolved;
    }

    private static ResourceLocation resolveTargetLocation(ItemStack stack, ArcaneStaffItem.Kind kind, boolean netherite) {
        if (kind == ArcaneStaffItem.Kind.ENGULFING_LIGHTNING) {
            return netherite ? NETHERITE_ENGULFING_LIGHTNING_HAND : ENGULFING_LIGHTNING_HAND;
        }
        if (kind == ArcaneStaffItem.Kind.VORTEX) {
            return netherite ? NETHERITE_VORTEX_VANQUISHER_HAND : VORTEX_VANQUISHER_HAND;
        }
        if (kind == ArcaneStaffItem.Kind.THOUSAND_BLAZING_SUNS) {
            return netherite ? NETHERITE_THOUSAND_BLAZING_SUNS_HAND : THOUSAND_BLAZING_SUNS_HAND;
        }
        if (kind == ArcaneStaffItem.Kind.TSARITSA_SPEAR) {
            return netherite ? NETHERITE_TSARITSA_SPEAR_HAND : TSARITSA_SPEAR_HAND;
        }
        if (kind == ArcaneStaffItem.Kind.SPLENDOR) {
            return netherite ? NETHERITE_SPLENDOR_HAND : SPLENDOR_HAND;
        }
        if (kind == ArcaneStaffItem.Kind.TSARITSA_BOW) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null
                    && (mc.player.getMainHandItem() == stack || mc.player.getOffhandItem() == stack)) {
                if (ClientAuraTracker.isTsaritsaSpearStance(mc.player.getId())) {
                    return netherite ? NETHERITE_TSARITSA_SPEAR_HAND : TSARITSA_SPEAR_HAND;
                }
                if (ClientAuraRenderer.isTsaritsaPulling(mc.player, stack)) {
                    float pull = ClientAuraRenderer.getTsaritsaPullProgress(mc.player, stack);
                    if (pull >= 0.90F) {
                        return netherite ? NETHERITE_TSARITSA_BOW_HAND_PULL_2 : TSARITSA_BOW_HAND_PULL_2;
                    }
                    if (pull >= 0.65F) {
                        return netherite ? NETHERITE_TSARITSA_BOW_HAND_PULL_1 : TSARITSA_BOW_HAND_PULL_1;
                    }
                    return netherite ? NETHERITE_TSARITSA_BOW_HAND_PULL_0 : TSARITSA_BOW_HAND_PULL_0;
                }
            }
            return netherite ? NETHERITE_TSARITSA_BOW_HAND : TSARITSA_BOW_HAND;
        }
        if (kind == ArcaneStaffItem.Kind.DAYBREAK) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null
                    && (mc.player.getMainHandItem() == stack || mc.player.getOffhandItem() == stack)
                    && ClientAuraRenderer.isDaybreakPulling(mc.player, stack)) {
                float pull = ClientAuraRenderer.getDaybreakPullProgress(mc.player, stack);
                if (pull >= 0.85F) {
                    return netherite ? NETHERITE_DAYBREAK_BOW_HAND_PULL_2 : DAYBREAK_BOW_HAND_PULL_2;
                }
                if (pull >= 0.45F) {
                    return netherite ? NETHERITE_DAYBREAK_BOW_HAND_PULL_1 : DAYBREAK_BOW_HAND_PULL_1;
                }
                return netherite ? NETHERITE_DAYBREAK_BOW_HAND_PULL_0 : DAYBREAK_BOW_HAND_PULL_0;
            }
            return netherite ? NETHERITE_DAYBREAK_BOW_HAND : DAYBREAK_BOW_HAND;
        }
        return null;
    }
}
