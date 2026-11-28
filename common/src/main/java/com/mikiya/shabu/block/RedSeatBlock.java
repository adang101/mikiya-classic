package com.mikiya.shabu.block;

import net.minecraft.core.BlockPos;
import com.mikiya.shabu.entity.CustomerEvents;
import com.mikiya.shabu.entity.CustomerState;
import com.mikiya.shabu.entity.CustomerVillager;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Half-height seat. FACING is the direction a sitter looks; the backrest is behind them. */
public class RedSeatBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape BASE = Block.box(0, 0, 0, 16, 8, 16);
    private static final VoxelShape BACK_NORTH_FACING = Block.box(0, 8, 12, 16, 16, 16); // backrest on the south side
    private static final VoxelShape BACK_SOUTH_FACING = Block.box(0, 8, 0, 16, 16, 4);
    private static final VoxelShape BACK_EAST_FACING = Block.box(0, 8, 0, 4, 16, 16);
    private static final VoxelShape BACK_WEST_FACING = Block.box(12, 8, 0, 16, 16, 16);

    public RedSeatBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        VoxelShape back = switch (state.getValue(FACING)) {
            case SOUTH -> BACK_SOUTH_FACING;
            case EAST -> BACK_EAST_FACING;
            case WEST -> BACK_WEST_FACING;
            default -> BACK_NORTH_FACING;
        };
        return Shapes.or(BASE, back);
    }

    /**
     * Seats are never walked through: without this the path finder routes customers across the (non-full) seat
     * blocks, where they get stuck on the backrest. The seat itself stays a valid walk target (closest node).
     */
    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos,
                                  net.minecraft.world.level.pathfinder.PathComputationType type) {
        return false;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (level.isClientSide) {
            // the escorted state is synced, so the client can swallow the click to avoid placing blocks
            boolean escorting = !level.getEntitiesOfClass(CustomerVillager.class,
                    player.getBoundingBox().inflate(24.0), v -> v.state() == CustomerState.ESCORTED).isEmpty();
            return escorting ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer sp && CustomerEvents.tryUsher(sp, pos)) {
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }
}
