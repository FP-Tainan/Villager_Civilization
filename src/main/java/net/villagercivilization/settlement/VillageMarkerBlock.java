package net.villagercivilization.settlement;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.villagercivilization.network.VillageSheetPayload;
import net.villagercivilization.persistence.CitizenRegistry;
import org.jspecify.annotations.Nullable;

/**
 * O Marco da Vila (seção 08): posto num lugar livre, funda uma vila com centro nele. Renomeado
 * numa bigorna antes de ser posto, dá o nome à vila. Um clique abre o painel da vila.
 */
public class VillageMarkerBlock extends Block {

    public VillageMarkerBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        ServerPlayer founder = placer instanceof ServerPlayer player ? player : null;
        Component custom = stack.get(DataComponents.CUSTOM_NAME);
        Villages.Founding founding = Villages.found(server, pos, founder, custom == null ? "" : custom.getString());
        if (!founding.ok()) {
            // Sem lugar para outra vila: o marco não fica, e volta para quem o pôs.
            server.destroyBlock(pos, founder == null || !founder.isCreative());
            if (founder != null) {
                founder.sendOverlayMessage(Component.translatable("villagercivilization.village.too_close", founding.blocker().name()));
            }
        } else if (founder != null) {
            founder.sendOverlayMessage(Component.translatable(
                    founding.adopted() ? "villagercivilization.village.adopted" : "villagercivilization.village.founded",
                    founding.village().name()));
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            CitizenRegistry registry = CitizenRegistry.get(server.getServer());
            // Um marco posto por comando ou por estrutura ainda não tem vila: o clique funda.
            VillageData village = Villages.villageAt(server, pos).filter(here -> here.center() == pos.asLong()).orElse(null);
            if (village == null) {
                village = Villages.found(server, pos, null, "").village();
            }
            if (village == null) {
                viewer.sendOverlayMessage(Component.translatable("villagercivilization.village.no_village"));
            } else if (ServerPlayNetworking.canSend(viewer, VillageSheetPayload.TYPE)) {
                ServerPlayNetworking.send(viewer, VillageSheetPayload.of(village, registry, viewer, server.getServer()));
            } else {
                viewer.sendSystemMessage(VillageSheetPayload.of(village, registry, viewer, server.getServer()).asText());
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        Villages.markerRemoved(level, pos);
    }
}
