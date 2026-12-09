package com.gtnhplanner.hologram;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import com.gtnhplanner.ui.card.CardFace;
import com.gtnhplanner.ui.theme.Fmt;
import com.gtnhplanner.ui.world.PlanSnapshot;

/**
 * What a linked hologram shows of its card, kept with it so it shows whichever plan is open (and, dimmed, after the
 * card
 * is gone). Immutable.
 *
 * @param tier      the card's tier word ("HV"), "" for none
 * @param countText the machine count as the card says it ("×4"), "" for none
 * @param tone      0 when the card is fine, else the colour of its status ({@code CardFace.edge})
 * @param gone      the card or its plan is gone; the rest is as last seen
 */
public record Summary(String name, @Nullable ItemStack machine, String tier, @Nullable ItemStack mainOutput,
    String countText, List<Rate> inputs, List<Rate> outputs, int moreInputs, int moreOutputs, double euPerTick,
    double madeEuPerTick, int tone, boolean gone, List<Rate> allInputs, List<Rate> allOutputs) {

    public static final int MAX_RATES = 3;
    /** Most resources kept of each side, for matching with other holograms. */
    public static final int MAX_RESOURCES = 64;

    /** A summary without the full resource lists (they read as the shown rates). */
    public Summary(final String name, @Nullable final ItemStack machine, final String tier,
        @Nullable final ItemStack mainOutput, final String countText, final List<Rate> inputs, final List<Rate> outputs,
        final int moreInputs, final int moreOutputs, final double euPerTick, final double madeEuPerTick, final int tone,
        final boolean gone) {
        this(
            name,
            machine,
            tier,
            mainOutput,
            countText,
            inputs,
            outputs,
            moreInputs,
            moreOutputs,
            euPerTick,
            madeEuPerTick,
            tone,
            gone,
            List.of(),
            List.of());
    }

    /**
     * One flow of the card: an item as its stack, a fluid by its registry name (stack null), a power flow neither.
     * {@code label} is its name for the tooltip.
     */
    public record Rate(@Nullable ItemStack stack, @Nullable String fluid, String label, double perSecond) {

        boolean same(final Rate o) {
            return Objects.equals(fluid, o.fluid) && Objects.equals(label, o.label)
                && perSecond == o.perSecond
                && sameStack(stack, o.stack);
        }
    }

    /** The same summary marked gone (or not). */
    public Summary withGone(final boolean g) {
        return new Summary(
            name,
            machine,
            tier,
            mainOutput,
            countText,
            inputs,
            outputs,
            moreInputs,
            moreOutputs,
            euPerTick,
            madeEuPerTick,
            tone,
            g,
            allInputs,
            allOutputs);
    }

    /** What a card of the snapshot comes to. */
    public static Summary of(final PlanSnapshot.Card c) {
        final List<Rate> in = new ArrayList<>(), out = new ArrayList<>();
        for (final PlanSnapshot.Flow f : c.inputs()) {
            if (in.size() >= MAX_RATES) break;
            in.add(rate(f));
        }
        for (final PlanSnapshot.Flow f : c.outputs()) {
            if (out.size() >= MAX_RATES) break;
            out.add(rate(f));
        }
        PlanSnapshot.Flow main = null;
        for (final PlanSnapshot.Flow f : c.outputs()) {
            if (f.perSecond() > 0 && f.item() != null) {
                main = f;
                break;
            }
        }
        if (main == null) for (final PlanSnapshot.Flow f : c.outputs()) {
            if (f.item() != null) {
                main = f;
                break;
            }
        }
        final String count = c.countless() ? "" : "×" + Fmt.machines(c.builds());
        return new Summary(
            c.name(),
            one(c.machine()),
            c.tier() == null ? "" : c.tier(),
            main == null ? null : one(main.item()),
            count,
            List.copyOf(in),
            List.copyOf(out),
            Math.max(
                0,
                c.inputs()
                    .size() - in.size()),
            Math.max(
                0,
                c.outputs()
                    .size() - out.size()),
            c.euPerTick(),
            c.madeEuPerTick(),
            CardFace.edge(c.foot()),
            false,
            resources(c.inputs()),
            resources(c.outputs()));
    }

    /** Every item or fluid among the flows, as keys for matching and the rate of each (no label). */
    private static List<Rate> resources(final List<PlanSnapshot.Flow> flows) {
        final List<Rate> out = new ArrayList<>();
        for (final PlanSnapshot.Flow f : flows) {
            if (out.size() >= MAX_RESOURCES) break;
            final Rate r = rate(f);
            if (r.stack() == null && r.fluid() == null) continue;
            out.add(new Rate(r.stack(), r.fluid(), "", r.perSecond()));
        }
        return List.copyOf(out);
    }

    private static Rate rate(final PlanSnapshot.Flow f) {
        final String fluid = f.fluid() != null && f.fluid()
            .getFluid() != null ? f.fluid()
                .getFluid()
                .getName() : null;
        return new Rate(one(f.item()), fluid, f.name(), f.perSecond());
    }

    @Nullable
    private static ItemStack one(@Nullable final ItemStack s) {
        if (s == null) return null;
        final ItemStack c = s.copy();
        c.stackSize = 1;
        return c;
    }

    /** Whether two summaries show the same thing (item stacks have no equals of their own). */
    public boolean sameAs(@Nullable final Summary o) {
        if (o == this) return true;
        if (o == null) return false;
        return gone == o.gone && tone == o.tone
            && moreInputs == o.moreInputs
            && moreOutputs == o.moreOutputs
            && euPerTick == o.euPerTick
            && madeEuPerTick == o.madeEuPerTick
            && Objects.equals(name, o.name)
            && Objects.equals(tier, o.tier)
            && Objects.equals(countText, o.countText)
            && sameStack(machine, o.machine)
            && sameStack(mainOutput, o.mainOutput)
            && sameRates(inputs, o.inputs)
            && sameRates(outputs, o.outputs)
            && sameRates(allInputs, o.allInputs)
            && sameRates(allOutputs, o.allOutputs);
    }

    private static boolean sameRates(final List<Rate> a, final List<Rate> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!a.get(i)
            .same(b.get(i))) return false;
        return true;
    }

    static boolean sameStack(@Nullable final ItemStack a, @Nullable final ItemStack b) {
        if (a == null || b == null) return a == b;
        return a.getItem() == b.getItem() && a.getItemDamage() == b.getItemDamage()
            && Objects.equals(a.getTagCompound(), b.getTagCompound());
    }
}
