package com.gtnhplanner.cloud.map;

import com.google.gson.JsonObject;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.importer.ImportReport;

/**
 * A cached cloud plan as a board (the one-time import of plans made while signed in; docs/design/cloud-live.md has the
 * old mapping). The plan is the website's {@code FactoryProject}, as the library's posting export writes it, each card,
 * drawer, wire and note carrying the game's own data for it ({@code gtnhplanner: {v: 1, game, sum}}) and the plan the
 * game's data for the whole of it (how it balances, setting pins, spare shares, groups and shared machines, its icon's
 * key).
 *
 * <ul>
 * <li>Ids: the game's UUIDs are the plan's ids; a thing the website made keeps its id ({@link PlanIds}). A drawer's
 * link is a wire {@code <drawer>:<card>:<port>}; a card's recipe is {@code gtnhplanner:<card>}.</li>
 * <li>Reading: a thing whose {@code sum} still matches its website fields is the game's own again; anything else the
 * importer's way, under its own id, keeping what the website has no place for.</li>
 * <li>Never in the plan: the camera, the pin list (each player's own) and the solve's answers.</li>
 * </ul>
 */
public final class CloudPlans {

    /** A plan read: the board, what each of its things was read as, what did not come over as it was, and the plan. */
    public record Read(Graph graph, Basis basis, ImportReport report, JsonObject plan) {}

    private CloudPlans() {}

    /** A shared plan as a board. */
    public static Read read(final JsonObject plan, final CloudGame game) {
        return new PlanRead(plan, game, null).run();
    }
}
