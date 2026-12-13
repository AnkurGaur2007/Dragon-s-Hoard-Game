package com.dragonshoard.level;

import com.dragonshoard.model.Level;

import java.util.ArrayList;
import java.util.List;

/** Builds the 12 campaign levels: 3 per tier, seeds searched from tier*100000 + index*1000. */
public final class CampaignBuilder {

    private CampaignBuilder() {
    }

    public static List<Campaign.Entry> build() {
        List<Campaign.Entry> out = new ArrayList<>();
        int number = 1;
        for (int tier = 1; tier <= 4; tier++) {
            for (int index = 0; index < 3; index++) {
                long seed = tier * 100_000L + index * 1_000L;
                LevelGenerator.Accepted accepted = LevelGenerator.generateAccepted(tier, seed);
                Level level = new Level(String.format("c%02d", number),
                        LevelGenerator.campaignName(tier, index), tier,
                        accepted.level().w(), accepted.level().h(), accepted.level().items(),
                        accepted.derivedSeed());
                out.add(new Campaign.Entry(level, seed, accepted.result().value(),
                        accepted.result().placements(), accepted.result().statesExplored(),
                        accepted.result().solveMs(), accepted.result().areaBound(), accepted.greedyValue()));
                number++;
            }
        }
        return List.copyOf(out);
    }
}
