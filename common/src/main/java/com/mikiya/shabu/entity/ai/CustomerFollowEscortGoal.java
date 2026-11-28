package com.mikiya.shabu.entity.ai;

import com.mikiya.shabu.entity.CustomerState;
import com.mikiya.shabu.entity.CustomerTuning;
import com.mikiya.shabu.entity.CustomerVillager;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

/** Follows the escorting player. Teleport fallbacks live in {@link CustomerVillager}. */
public class CustomerFollowEscortGoal extends Goal {
    private final CustomerVillager mob;
    private final double speed;
    private int repath;

    public CustomerFollowEscortGoal(CustomerVillager mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return mob.state() == CustomerState.ESCORTED && mob.escortPlayer() != null;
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
        Player player = mob.escortPlayer();
        if (player == null) {
            return;
        }
        mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
        double dist = mob.distanceTo(player);
        if (dist <= CustomerTuning.ESCORT_FOLLOW_DISTANCE) {
            mob.getNavigation().stop();
            return;
        }
        if (--repath <= 0) {
            repath = 8;
            mob.getNavigation().moveTo(player, dist > 6 ? speed * 1.3 : speed);
        }
    }
}
