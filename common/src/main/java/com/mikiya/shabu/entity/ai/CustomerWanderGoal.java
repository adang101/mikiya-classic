package com.mikiya.shabu.entity.ai;

import com.mikiya.shabu.entity.CustomerState;
import com.mikiya.shabu.entity.CustomerVillager;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;

/** Lost customers wander at random inside the restaurant, never heading for their table. */
public class CustomerWanderGoal extends Goal {
    private final CustomerVillager mob;
    private final double speed;

    public CustomerWanderGoal(CustomerVillager mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return mob.state() == CustomerState.LOST_WANDERING && !mob.isPassenger() && mob.getRandom().nextInt(15) == 0;
    }

    @Override
    public boolean canContinueToUse() {
        return mob.state() == CustomerState.LOST_WANDERING && !mob.getNavigation().isDone();
    }

    @Override
    public void start() {
        for (int i = 0; i < 6; i++) {
            AABB area = mob.wanderArea();
            double x = area.minX + mob.getRandom().nextDouble() * (area.maxX - area.minX);
            double z = area.minZ + mob.getRandom().nextDouble() * (area.maxZ - area.minZ);
            BlockPos target = BlockPos.containing(x, mob.getY(), z);
            Path path = mob.getNavigation().createPath(target, 1);
            if (path != null && path.canReach()) {
                mob.getNavigation().moveTo(path, speed);
                return;
            }
        }
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }
}
