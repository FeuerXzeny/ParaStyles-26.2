package de.paras.styles.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import de.paras.styles.HandSize;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** "Größe in der Hand": skaliert nur das gehaltene Item (pro Reiter einstellbar), nicht die Arme. */
@Mixin(ItemInHandRenderer.class)
public class ItemInHandRendererMixin {
	@Unique private static ItemStack paras$stack;
	@Unique private static PoseStack paras$ps;
	@Unique private static PoseStack paras$undoPs;
	@Unique private static float paras$s = 1f;

	@ModifyVariable(method = "renderItem", at = @At("HEAD"), argsOnly = true, require = 0)
	private ItemStack paras$item(ItemStack st) {
		paras$stack = st;
		paras$apply();
		return st;
	}

	@ModifyVariable(method = "renderItem", at = @At("HEAD"), argsOnly = true, require = 0)
	private PoseStack paras$pose(PoseStack ps) {
		paras$ps = ps;
		paras$apply();
		return ps;
	}

	@Unique
	private static void paras$apply() {
		if (paras$stack == null || paras$ps == null || paras$undoPs != null) return;
		float s = HandSize.scaleFor(paras$stack);
		if (Math.abs(s - 1f) > 0.001f) {
			paras$ps.scale(s, s, s);
			paras$undoPs = paras$ps;
			paras$s = s;
		}
		paras$stack = null;
		paras$ps = null;
	}

	@Inject(method = "renderItem", at = @At("RETURN"), require = 0)
	private void paras$after(CallbackInfo ci) {
		if (paras$undoPs != null) {
			paras$undoPs.scale(1f / paras$s, 1f / paras$s, 1f / paras$s);
			paras$undoPs = null;
		}
		paras$stack = null;
		paras$ps = null;
	}
}
