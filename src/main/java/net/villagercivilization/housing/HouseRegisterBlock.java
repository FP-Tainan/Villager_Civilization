package net.villagercivilization.housing;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.network.HouseSheetPayload;
import net.villagercivilization.persistence.CitizenRegistry;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * O Registro de Residência (seção 05): posto dentro de uma construção, registra-a como casa.
 * Um clique mede a casa de novo e mostra a situação dela: camas, moradores, qualidade e o que falta.
 */
public class HouseRegisterBlock extends Block {

    public HouseRegisterBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel server) {
            ServerPlayer owner = placer instanceof ServerPlayer player ? player : null;
            HouseData house = Housing.register(server, pos, owner);
            if (owner != null) {
                report(server, owner, house);
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            // Um bloco posto por comando ou por estrutura ainda não tem casa: o clique registra.
            HouseData house = Housing.houseAt(server, pos).orElse(null);
            if (house == null) {
                house = Housing.register(server, pos, null);
            } else {
                Housing.rescan(server, house);
            }
            // A tela do registro; quem não tem o mod no cliente recebe o mesmo no chat.
            if (ServerPlayNetworking.canSend(viewer, HouseSheetPayload.TYPE)) {
                ServerPlayNetworking.send(viewer, HouseSheetPayload.of(house, CitizenRegistry.get(server.getServer())));
            } else {
                report(server, viewer, house);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** Um Convite de Residência usado no bloco fica ligado a esta casa. */
    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (!Invitations.isInvitation(stack)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            HouseData house = Housing.register(server, pos, null);
            if (house.valid()) {
                Invitations.bind(stack, house);
                viewer.sendOverlayMessage(Component.translatable("villagercivilization.invite.bound", house.number()));
            } else {
                viewer.sendOverlayMessage(Component.translatable("villagercivilization.invite.house_invalid"));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        Housing.unregister(level, pos);
    }

    private static void report(ServerLevel level, ServerPlayer player, HouseData house) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        HouseScan scan = house.scan();
        List<String> problems = scan.problems(true);

        MutableComponent text = Component.translatable("villagercivilization.house.title", house.number());
        text.append("\n").append(Component.translatable(
                problems.isEmpty() ? "villagercivilization.house.valid" : "villagercivilization.house.invalid"));
        for (String problem : problems) {
            text.append("\n - ").append(Component.translatable("villagercivilization.house.problem." + problem));
        }
        text.append("\n").append(Component.translatable("villagercivilization.house.stats",
                scan.beds().size(), scan.doors(), scan.storage(), scan.area(), scan.quality()));

        List<String> names = house.residents().stream()
                .map(id -> registry.find(id).map(CitizenProfile::fullName).orElse(null))
                .filter(name -> name != null).toList();
        text.append("\n").append(names.isEmpty()
                ? Component.translatable("villagercivilization.house.empty")
                : Component.translatable("villagercivilization.house.residents", String.join(", ", names)));
        player.sendSystemMessage(text);
    }
}
