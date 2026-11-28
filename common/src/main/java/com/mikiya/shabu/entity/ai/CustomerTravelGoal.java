package com.mikiya.shabu.entity.ai;

import com.mikiya.shabu.entity.CustomerVillager;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;

/** Walks to whatever {@link CustomerVillager#travelTarget()} currently returns (seat, errand, entrance). */
public class CustomerTravelGoal extends Goal {
    private final CustomerVillager mob;
    private final double speed;
    private int repath;

    public CustomerTravelGoal(CustomerVillager mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return !mob.isPassenger() && mob.travelTarget() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        repath = 0;
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        BlockPos target = mob.travelTarget();
        if (target == null) {
            return;
        }
        if (--repath <= 0 || mob.getNavigation().isDone()) {
            repath = 10;
            mob.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, speed);
        }
    }
}
