package com.mikiya.shabu.block;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Thin 1px slippery puddle. Drops nothing.
 *
 * <p>Vanilla friction is read from the block below the feet, so a 1px layer on a floor would not slip. Instead
 * {@link #applySlide(Entity)} is called after an entity's movement tick (local player via Architectury's player tick
 * event, customers from their own tick) and restores part of the previous horizontal momentum, which simulates ice.
 */
public class SpillBlock extends Block implements MessBlock {
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);

    /** Extra fraction of previous velocity kept: ice (0.89/tick) vs normal floor (0.546/tick). */
    private static final double SLIDE_EXTRA = 0.34;
    private static final double MAX_SLIDE_SPEED = 0.6;
    private static final Map<UUID, Vec3> PREVIOUS = new ConcurrentHashMap<>();

    public SpillBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    /** Call once per tick after the entity moved. Makes the entity slide while standing in a spill. */
    public static void applySlide(Entity entity) {
        boolean onSpill = entity.onGround()
                && entity.level().getBlockState(entity.blockPosition()).getBlock() instanceof SpillBlock;
        if (!onSpill) {
            PREVIOUS.remove(entity.getUUID());
            return;
        }
        Vec3 current = entity.getDeltaMovement();
        Vec3 previous = PREVIOUS.get(entity.getUUID());
        double x = current.x;
        double z = current.z;
        if (previous != null) {
            x += previous.x * SLIDE_EXTRA;
            z += previous.z * SLIDE_EXTRA;
        }
        double len = Math.sqrt(x * x + z * z);
        if (len > MAX_SLIDE_SPEED) {
            x *= MAX_SLIDE_SPEED / len;
            z *= MAX_SLIDE_SPEED / len;
        }
        entity.setDeltaMovement(x, current.y, z);
        PREVIOUS.put(entity.getUUID(), new Vec3(x, 0, z));
    }
}
