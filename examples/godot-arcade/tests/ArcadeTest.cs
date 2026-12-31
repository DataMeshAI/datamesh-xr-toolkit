// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Arcade.Tests;

/// <summary>
/// The game with simulated hands (virtual 16 ms clock, 60 fps): the HUD passes both rule profiles and keeps clear of the
/// centre of view; the left palm opens the radial menu, a poke runs an entry, the consequential entry needs a full hold,
/// the stick and trigger work too; the bag's focus moves, a short drag puts the ball back and a long one takes it out;
/// a hand picks the ball up with Godot XR Tools' pickup, throws it into a ring and scores, with hand cues instead of
/// vibration.
/// </summary>
public partial class ArcadeTest : XrTest
{
    private Arcade game = null!;
    private XrHandSim sim = null!;
    private static readonly Vector3 RightRest = new(0.3f, 1.0f, -0.2f), LeftRest = new(-0.3f, 1.0f, -0.2f);

    /// <inheritdoc />
    protected override int MaxFrames => 4000;

    /// <inheritdoc />
    protected override async Task Run()
    {
        game = GD.Load<PackedScene>("res://game/arcade.tscn").Instantiate<Arcade>();
        AddChild(game);
        sim = game.Sim!;
        Check("simulated hands without an OpenXR runtime", sim != null);
        sim.KeyboardEnabled = false;
        sim.FixedStepMs = 16;
        sim.SetHand(true, LeftRest, Pose.Open);
        sim.SetHand(false, RightRest, Pose.Open);
        await Hud();
        await RadialMenu();
        await Inventory();
        await Throw();
    }

    private async Task Hud()
    {
        string hud = FileAccess.GetFileAsString(Arcade.HudPath);
        string fixture = System.IO.File.ReadAllText(ProjectSettings.GlobalizePath("res://") + "../../conformance/ui/game-hud.json");
        Check("the HUD is the conformance case game-hud", hud == fixture);
        foreach (RuleProfile p in new[] { RuleProfiles.MixedRealityGame, RuleProfiles.ImmersiveVR })
        {
            var v = new XrUiValidator(LayoutLimits.Of(p, null).OrThrow(), game.Actions.Levels, id => id is "score" or "balls");
            ValidationReport r = v.Validate(hud);
            Check($"the HUD passes {p.Name}", r.Ok, string.Join("; ", r.Findings));
        }
        Check("the game uses MixedRealityGame@1", game.Limits?.Rule == RuleProfiles.MixedRealityGame, game.Limits?.Rule);
        bool shown = await game.HudShown;
        Check("the HUD is shown", shown && game.Hud.Cards.Count == 2);
        XrUiPlacement placement = game.Hud.Placement!;
        Check("no HUD card covers the centre of view", placement.Cards.All(c => c.NearestToCentreDeg >= RuleProfiles.MixedRealityGame.CentralKeepOutDeg - 1e-3),
            string.Join(", ", placement.Cards.Select(c => $"{c.Slot} {c.NearestToCentreDeg:F3}")));
        Check("the scoreboard is in the scene, above the line of sight", placement.Cards[0].Slot == XrUiSlot.World && placement.Cards[0].BottomDeg > 0,
            placement.Cards[0].BottomDeg);
        XrButton3D newRound = game.Hud.Buttons.Single(b => b.Node.Label == "New round").Button;
        Check("the HUD's New round needs a hold", newRound.Hold);
    }

    private async Task RadialMenu()
    {
        RadialMenu menu = game.Menu;
        Check("closed at first", !menu.IsOpen);
        Check("four entries, New round held, the rest pressed",
            menu.Buttons.Count == 4 && menu.Confirmations[0] == XrUiConfirm.Confirm && menu.Confirmations.Skip(1).All(c => c == XrUiConfirm.None));
        Check("stick up is entry 0, right 1, down 2, left 3, the dead zone none",
            Arcade_EntryAt(new Vector2(0, 1)) == 0 && Arcade_EntryAt(new Vector2(1, 0)) == 1 && Arcade_EntryAt(new Vector2(0, -1)) == 2
            && Arcade_EntryAt(new Vector2(-1, 0)) == 3 && Arcade_EntryAt(new Vector2(0.2f, 0.2f)) == -1);

        // The left palm turned up opens the ring beside it.
        Vector3 palm = new(-0.15f, 1.35f, -0.35f);
        sim.SetHand(true, palm, Pose.PalmUp);
        await Frames(30);
        Check("the palm opens the menu", menu.IsOpen);
        Check("beside the palm, facing the eye", menu.GlobalPosition.DistanceTo(palm) < 0.2f
            && menu.GlobalBasis.Z.Dot((new Vector3(0, Arcade.SimHeadHeightM, 0) - menu.GlobalPosition).Normalized()) > 0.9f, menu.GlobalPosition);
        await Frames(20);

        // Poke "Bag": it runs at once and the menu closes.
        var ran = new List<string>();
        menu.Ran += id => ran.Add(id);
        await Poke(menu.Buttons[1]);
        Check("a poke runs Bag", ran.SequenceEqual(new[] { "bag.toggle" }) && !game.Bag.Visible && !menu.IsOpen, string.Join(",", ran));
        game.Bag.Visible = true;

        // Re-open: the palm goes down and up again.
        sim.SetHand(true, LeftRest, Pose.Open);
        await Frames(40);
        sim.SetHand(true, palm, Pose.PalmUp);
        await Frames(30);
        Check("opens again", menu.IsOpen);
        await Frames(20);
        game.Rules.Landed(BallKind.Blue, 2);
        int round = game.Rules.Round;
        await Pinch(menu.Buttons[0], 10);
        Check("a short pinch on New round runs nothing", game.Rules.Round == round && menu.IsOpen);
        await Pinch(menu.Buttons[0], 50);
        Check("a full hold runs New round", game.Rules.Round == round + 1 && game.Rules.Score == 0 && !menu.IsOpen, game.Rules.Round);

        // A controller: stick at an entry, trigger. New round needs the trigger held.
        menu.Open(new Vector3(0, 1.3f, -0.4f), new Vector3(0, Arcade.SimHeadHeightM, 0));
        round = game.Rules.Round;
        menu.Point(new Vector2(0, 1));
        menu.Trigger(true, 1000);
        menu.Trigger(true, 1300);
        menu.Trigger(false, 1310);
        Check("a short trigger on New round runs nothing", game.Rules.Round == round && menu.IsOpen && menu.Highlighted == 0);
        menu.Trigger(true, 2000);
        menu.Trigger(true, 2700);
        Check("a held trigger runs it", game.Rules.Round == round + 1 && !menu.IsOpen);
        menu.Open(new Vector3(0, 1.3f, -0.4f), new Vector3(0, Arcade.SimHeadHeightM, 0));
        menu.Point(new Vector2(0, -1));
        menu.Trigger(false, 3000);
        menu.Trigger(true, 3016);
        Check("a trigger press runs Recall", ran.Last() == "balls.recall" && !menu.IsOpen, string.Join(",", ran));
        sim.SetHand(true, LeftRest, Pose.Open);
        await Frames(10);
    }

    private static int Arcade_EntryAt(Vector2 stick) => DataMesh.Xr.Arcade.RadialMenu.EntryAt(stick, 4);

    private async Task Inventory()
    {
        Bag bag = game.Bag;
        Check("a full bag: six balls", game.Rules.BagTotal == 6 && Enumerable.Range(0, 6).All(bag.Full));
        bag.MoveFocus(1, 0);
        bag.MoveFocus(5, 5);
        Check("the focus moves and stops at the edges", bag.Focus == 5, bag.Focus);
        bag.MoveFocus(-9, -9);
        Check("back to the first slot", bag.Focus == 0);

        // A short drag puts the ball back.
        Vector3 slot = bag.ToGlobal(Bag.SlotCentre(1));
        await Right(slot, Pose.Open, 3);
        await Right(slot, Pose.Pinch, 3);
        Check("a pinch on a slot drags its ball", bag.Dragging && bag.Focus == 1);
        await Right(slot + bag.GlobalBasis.Z * 0.04f, Pose.Pinch, 3);
        await Right(slot + bag.GlobalBasis.Z * 0.04f, Pose.Open, 3);
        Check("let go near the grid, it goes back", !bag.Dragging && game.Rules.BagTotal == 6 && game.Balls.Count == 0);

        // A long drag takes the ball out, where the hand lets go.
        Vector3 slot0 = bag.ToGlobal(Bag.SlotCentre(0));
        await Right(slot0, Pose.Open, 3);
        await Right(slot0, Pose.Pinch, 3);
        Vector3 outThere = new(0.1f, 1.3f, -0.4f);
        for (int i = 1; i <= 10; i++) await Right(slot0.Lerp(outThere, i / 10f), Pose.Pinch);
        await Right(outThere, Pose.Open, 3);
        Check("let go away from the grid, the ball is out", game.Rules.InBag(BallKind.Red) == 1 && game.Balls.Count == 1,
            $"{game.Rules.InBag(BallKind.Red)} {game.Balls.Count}");
        Check("it waits where the hand let go", game.Balls.Count == 1 && game.Balls[0].GlobalPosition.DistanceTo(outThere) < 0.02f && game.Balls[0].Freeze);
        Check("the HUD counts the bag", game.Hud.Doc != null && game.Rules.BagTotal == 5);

        // The focus and the trigger take one out too.
        bag.MoveFocus(2, 0);
        Check("taking the focused gold ball", bag.TakeFocused() && game.Rules.InBag(BallKind.Gold) == 1 && game.Balls.Count == 2);
        // A controller's trigger: one ball a pull, however long it is held.
        bag.MoveFocus(-1, 0);
        game.BagTrigger(true);
        game.BagTrigger(true);
        game.BagTrigger(true);
        Check("a held trigger takes one ball", game.Rules.InBag(BallKind.Blue) == 1 && game.Balls.Count == 3, game.Rules.InBag(BallKind.Blue));
        game.BagTrigger(false);
        game.BagTrigger(true);
        Check("the next pull takes the next", game.Rules.InBag(BallKind.Blue) == 0 && game.Balls.Count == 4);
        game.BagTrigger(false);
    }

    private async Task Throw()
    {
        RigidBody3D ball = game.Balls[0];
        Vector3 at = ball.GlobalPosition;
        var right = game.Grabbers.Single(g => g.Grip == game.Grips.Right);
        int logged = game.Feedback.Log.Count;
        await Right(at + new Vector3(0, 0.05f, 0), Pose.Open, 3);
        await Right(at, Pose.Open, 5);
        await Right(at, Pose.Pinch, 5);
        Check("XR Tools' pickup holds the ball", right.Pickup.Get("picked_up_object").AsGodotObject() == ball, right.Pickup.Get("picked_up_object"));
        Check("a bare hand hears a cue instead of a vibration", game.Feedback.Log.Count == logged + 1 && !game.Feedback.Log[^1].Haptic);

        var landed = new List<(BallKind Kind, int Ring, int Points)>();
        game.Landed += (k, r, p) => landed.Add((k, r, p));
        int score = game.Rules.Score;
        // Swing forward and up, then open the hand: about 1.3 m/s forward, 0.9 up.
        Vector3 from = new(0.05f, 1.25f, -0.35f);
        await Right(from, Pose.Pinch, 3);
        for (int i = 1; i <= 8; i++) await Right(from + new Vector3(0, 0.015f * i, -0.022f * i), Pose.Pinch);
        await Right(from + new Vector3(0, 0.135f, -0.2f), Pose.Open, 2);
        Check("let go, the ball flies", right.Pickup.Get("picked_up_object").AsGodotObject() == null && !ball.Freeze && ball.LinearVelocity.Z < -1f,
            ball.LinearVelocity);
        for (int i = 0; i < 120 && landed.Count == 0; i++) await Frames(1);
        Check("it lands", landed.Count == 1, ball.GlobalPosition);
        if (landed.Count == 1)
        {
            Check("in a ring, and scores", landed[0].Ring > 0 && game.Rules.Score == score + landed[0].Points && landed[0].Kind == BallKind.Red,
                $"{landed[0]} at {ball.GlobalPosition}");
            Check("the hit cue is a sound for a hand", !game.Feedback.Log[^1].Haptic);
        }

        // A controller vibrates instead (no runtime here: the pulse goes to an idle controller).
        var pad = game.Grabbers.First(g => !g.IsHand).Controller;
        game.Feedback.Pulse(pad, false, XrCue.Press);
        Check("a controller gets a haptic pulse", game.Feedback.Log[^1] == ("left_hand", true), game.Feedback.Log[^1]);
    }

    private async Task Poke(XrButton3D b)
    {
        Transform3D t = b.GlobalTransform;
        for (float z = 0.04f; z >= -0.012f; z -= 0.004f) await Right(t * new Vector3(0, 0, z), Pose.Point);
        for (float z = -0.012f; z <= 0.04f; z += 0.004f) await Right(t * new Vector3(0, 0, z), Pose.Point);
        await Right(RightRest, Pose.Open, 5);
    }

    private async Task Pinch(XrButton3D b, int frames)
    {
        Vector3 at = b.GlobalTransform * new Vector3(0, 0, 0.02f);
        await Right(at, Pose.Open, 3);
        await Right(at, Pose.Pinch, frames);
        await Right(at, Pose.Open, 3);
        await Right(RightRest, Pose.Open, 5);
    }

    private async Task Right(Vector3 at, Pose pose, int frames = 1)
    {
        sim.SetHand(false, at, pose);
        await Frames(frames);
    }
}
