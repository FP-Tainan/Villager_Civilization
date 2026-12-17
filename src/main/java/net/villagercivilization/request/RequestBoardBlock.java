package net.villagercivilization.request;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.villagercivilization.network.RequestBoardPayload;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

/**
 * O Quadro de Pedidos (seção 10): posto dentro de uma vila, mostra o que os moradores dela
 * estão pedindo. O quadro é só a porta de acesso; os pedidos são da vila, não do bloco.
 */
public class RequestBoardBlock extends Block {

    public RequestBoardBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            CitizenRegistry registry = CitizenRegistry.get(server.getServer());
            VillageData village = Villages.villageAt(server, pos).orElse(null);
            if (village == null) {
                viewer.sendOverlayMessage(Component.translatable("villagercivilization.request.no_village"));
            } else {
                RequestBoardPayload board = RequestBoardPayload.of(village, registry, viewer, server.getGameTime());
                if (ServerPlayNetworking.canSend(viewer, RequestBoardPayload.TYPE)) {
                    ServerPlayNetworking.send(viewer, board);
                } else {
                    viewer.sendSystemMessage(board.asText());
                }
            }
        }
        return InteractionResult.SUCCESS;
    }
}
