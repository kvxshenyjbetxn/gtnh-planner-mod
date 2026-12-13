package com.gtnhplanner.harness;

import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.library.ExportWorld;
import com.gtnhplanner.library.PlanExport;

/** Real game resource IDs and labels, without a running NEI catalyst list or player settings. */
public final class ForgeWorld implements PlanExport.World {

    private final PlanExport.World game = ExportWorld.world(id -> 1.0);

    @Override
    public PlanExport.Res port(Port<?> port) {
        return game.port(port);
    }

    @Override
    public PlanExport.Res resource(String key) {
        return game.resource(key);
    }

    @Override
    public String machine(Node node) {
        return node.machineName;
    }

    @Override
    public double machines(Node node) {
        return 1;
    }

    @Override
    public String tier(Node node) {
        return "NONE";
    }
}
