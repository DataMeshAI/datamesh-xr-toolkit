// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Kit.Game;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Arcade.Tests;

/// <summary>
/// The game with simulated hands (virtual 16 ms clock, 60 fps): the HUD passes both rule profiles and keeps clear of the
/// centre of view, and its New round needs a hold; the left palm opens the radial menu, which refuses consequential
/// actions, a poke or a pinch runs an entry, the stick and trigger work too; the bag's focus moves, a short drag puts the ball back and a long one takes it out;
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
        // The layout checks project through the simulated head's camera onto a 1280 x 720 view, as the game opens.
        GetTree().Root.Size = new Vector2I(1280, 720);
        game = GD.Load<PackedScene>("res://game/arcade.tscn").Instantiate<Arcade>();
        AddChild(game);
        Check("simulated hands without an OpenXR runtime", game.Sim != null);
        sim = game.Sim!;
        Check("no passthrough on the desktop: the room is drawn", !XrSession.InXr && !XrSession.Passthrough);
        // XrSession's pause: the system UI over the game pauses the tree, focus back resumes it.
        XrSession.OnSessionVisible();
        Check("paused while the system has the focus", GetTree().Paused);
        XrSession.OnSessionFocussed();
        Check("resumed with the focus", !GetTree().Paused);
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
            var v = new XrUiValidator(LayoutLimits.Of(p, null).OrThrow(), game.Actions.Levels, game.Actions.Names, id => id is "score" or "balls");
            ValidationReport r = v.Validate(hud);
            // The game keeps no audit log (V-ACT-003, a warning here); its consequential action has a name (no V-ACT-004).
            Check($"the HUD passes {p.Name}", r.Ok && r.Findings.All(f => f.Rule == XrUiRules.Act003), string.Join("; ", r.Findings));
        }
        Check("the game uses MixedRealityGame@1", game.Limits?.Rule == RuleProfiles.MixedRealityGame, game.Limits?.Rule);
        // The desktop window, about 8 pixels a degree, scales the HUD's text up; the validator checks it on those limits too.
        ValidationReport desk = new XrUiValidator(game.Limits!, game.Actions.Levels, game.Actions.Names, id => id is "score" or "balls").Validate(hud);
        Check("in the desktop window the HUD's text is larger, and still passes", game.Limits!.FontScale == Arcade.DesktopFontScale
            && desk.Ok && desk.Findings.All(f => f.Rule == XrUiRules.Act003), string.Join("; ", desk.Findings));
        bool shown = await game.HudShown;
        Check("the HUD is shown, one card", shown && game.Hud.Cards.Count == 1);
        XrUiPlacement placement = game.Hud.Placement!;
        Check("no HUD card covers the centre of view", placement.Cards.All(c => c.NearestToCentreDeg >= RuleProfiles.MixedRealityGame.CentralKeepOutDeg - 1e-3),
            string.Join(", ", placement.Cards.Select(c => $"{c.Slot} {c.NearestToCentreDeg:F3}")));
        Check("the HUD is below the line of sight, at the toolkit's distance", placement.Cards.Count == 1 && placement.Cards[0].Slot == XrUiSlot.Below
            && placement.Cards[0].TopDeg < 0 && Mathf.IsEqualApprox(placement.Cards[0].DistanceM, XrUiPlacementConfig.Default.DistanceM), placement.Cards[0]);
        Rect2 hudRect = Screen(Corners(game.Hud.Cards[0], new Vector2(placement.Cards[0].WidthM, placement.Cards[0].HeightM)));
        Check("the HUD is fully in the simulated view", new Rect2(Vector2.Zero, GetViewport().GetVisibleRect().Size).Encloses(hudRect), hudRect);
        // The toolkit's rough cover check, the rings passed as the scene's entities: no probe.cover.
        XrUiProbeReport? probe = game.HudCheck.Last?.Probe;
        Check("the toolkit's cover check ran with the rings and finds no HUD card over one", probe != null
            && probe.Notes.All(n => !n.Contains("ring") && !n.Contains("cover")) && probe.Issues.All(i => i.Code != "probe.cover"),
            probe?.ToString() ?? "no probe report");
        // The check is not vacuous: a made-up entity where the HUD card is, seen from the same eye, is reported.
        var atCard = new Dictionary<string, DataMesh.Xr.Entity.EntityFix>
        {
            ["made-up"] = new(placement.Cards[0].Pose, new DataMesh.Xr.Geometry.Vec3(0.2f, 0.2f, 0.2f), DataMesh.Xr.Entity.FixConfidence.Locked, 0L),
        };
        Check("an entity behind the HUD card would be reported", placement.Covers(atCard).Covers.Count == 1, placement.Covers(atCard));
        Check("the HUD covers no number", Targets().Where(t => t.Name.StartsWith("number")).All(t => !t.Rect.Intersects(hudRect)),
            string.Join(", ", Targets().Where(t => t.Name.StartsWith("number") && t.Rect.Intersects(hudRect)).Select(t => t.Name)));
        Check("the HUD has no button the radial menu has", game.Hud.Buttons.All(b => b.Node.ActionId != "bag.toggle" && b.Node.ActionId != "balls.recall"
            && b.Node.ActionId != "sound.toggle"));
        Rect2 bagView = Screen(Corners(game.Bag, new Vector2(Bag.Columns * Bag.SlotM + 0.02f, Bag.Rows * Bag.SlotM + 0.02f)));
        Check("the bag, at the hand's side, covers no ring and no number", Targets().All(t => !t.Rect.Intersects(bagView)),
            string.Join(", ", Targets().Where(t => t.Rect.Intersects(bagView)).Select(t => t.Name)));
        Check("each number is above its ring, clear of every ring", Targets().Where(t => t.Name.StartsWith("number")).All(n =>
            Targets().Where(t => t.Name.StartsWith("ring")).All(r => !r.Rect.Intersects(n.Rect))
            && n.Rect.End.Y <= Targets().Single(r => r.Name == "ring" + n.Name[^1]).Rect.Position.Y),
            string.Join(", ", Targets().Select(t => $"{t.Name} {t.Rect}")));
        XrButton3D newRound = game.Hud.Buttons.Single(b => b.Node.Label == "New round").Button;
        Check("the HUD's New round needs a hold", newRound.Hold);

        // The consequential action runs only through the host's hold to confirm.
        for (int i = 0; i < 120 && (game.Hud.Arming || game.Hud.FadingIn); i++) await Frames(1);
        int round = game.Rules.Round;
        await Pinch(newRound, 10);
        Check("a short pinch on New round runs nothing", game.Rules.Round == round);
        await Pinch(newRound, 50);
        Check("a full hold runs New round", game.Rules.Round == round + 1 && game.Rules.Score == 0, game.Rules.Round);
    }

    private async Task RadialMenu()
    {
        XrRadialMenu menu = game.Menu;
        Check("closed at first", !menu.IsOpen);
        Check("three entries, none of them consequential", menu.Buttons.Count == 3
            && menu.Buttons.All(b => b.Command != null && !b.Hold));
        Check("stick up is entry 0, then clockwise; the dead zone none",
            EntryAt(new Vector2(0, 1), 3) == 0 && EntryAt(new Vector2(0.87f, -0.5f), 3) == 1 && EntryAt(new Vector2(-0.87f, -0.5f), 3) == 2
            && EntryAt(new Vector2(0.2f, 0.2f), 3) == -1 && EntryAt(new Vector2(1, 0), 4) == 1);

        // It runs entries on one press, so it refuses an action that needs a confirmation, before building anything.
        var refused = new XrRadialMenu();
        AddChild(refused);
        bool threw = false;
        try { refused.Setup(game.Actions, game.Limits, new[] { new RadialEntry("bag.toggle", "Bag"), new RadialEntry("round.new", "New round") }); }
        catch (System.ArgumentException) { threw = true; }
        Check("a consequential action is refused", threw && refused.Buttons.Count == 0);
        var strict = new XrActionRegistry();
        strict.Register(new XrAction("light", XrUiConfirm.None, _ => { }));
        threw = false;
        try { refused.Setup(strict, LayoutLimits.Of(RuleProfiles.IndustrialGlasses, null).OrThrow(), new[] { new RadialEntry("missing", "Missing") }); }
        catch (System.ArgumentException) { threw = true; }
        Check("an unregistered action is refused", threw);
        refused.QueueFree();

        // The left palm turned up opens the ring beside it.
        Vector3 palm = new(-0.15f, 1.35f, -0.35f);
        sim.SetHand(true, palm, Pose.PalmUp);
        await Frames(30);
        Check("the palm opens the menu", menu.IsOpen);
        Check("beside the palm on its outer side, facing the eye", menu.GlobalPosition.DistanceTo(palm) < 0.25f && menu.GlobalPosition.X < palm.X
            && menu.GlobalBasis.Z.Dot((Arcade.SimHead.Origin - menu.GlobalPosition).Normalized()) > 0.9f, menu.GlobalPosition);
        var blocked = new List<string>();
        Rect2 bagRect = Screen(Corners(game.Bag, new Vector2(Bag.Columns * Bag.SlotM + 0.02f, Bag.Rows * Bag.SlotM + 0.02f)));
        Rect2 hudCard = Screen(Corners(game.Hud.Cards[0], new Vector2(game.Hud.Placement!.Cards[0].WidthM, game.Hud.Placement.Cards[0].HeightM)));
        foreach (XrButton3D b in menu.Buttons)
        {
            Rect2 r = Screen(Corners(b, b.Size));
            blocked.AddRange(Targets().Where(t => t.Rect.Intersects(r)).Select(t => $"{b.Name}/{t.Name}"));
            if (r.Intersects(bagRect)) blocked.Add($"{b.Name}/bag");
            if (r.Intersects(hudCard)) blocked.Add($"{b.Name}/HUD");
        }
        Check("from the simulated head, no entry covers a ring, a number, the bag or the HUD", blocked.Count == 0, string.Join(", ", blocked));
        float nearest = menu.Buttons.Min(b => b.GlobalPosition.DistanceTo(palm));
        Check("no entry is within 10 cm of the palm that opened it", nearest >= 0.1f, nearest);
        await Frames(20);

        // Poke "Bag": it runs at once, through the registry, and the menu closes.
        var ran = new List<string>();
        menu.Ran += id => ran.Add(id);
        await Poke(menu.Buttons[0]);
        Check("a poke runs Bag", ran.SequenceEqual(new[] { "bag.toggle" }) && !game.Bag.Visible && !menu.IsOpen, string.Join(",", ran));
        game.Bag.Visible = true;

        // Re-open: the palm goes down and up again; a pinch runs an entry too.
        sim.SetHand(true, LeftRest, Pose.Open);
        await Frames(40);
        sim.SetHand(true, palm, Pose.PalmUp);
        await Frames(30);
        Check("opens again", menu.IsOpen);
        await Frames(20);
        bool sounds = game.Feedback.Sounds;
        await Pinch(menu.Buttons[2], 5);
        Check("a pinch runs Sound", game.Feedback.Sounds != sounds && ran.Last() == "sound.toggle" && !menu.IsOpen, string.Join(",", ran));
        game.Feedback.Sounds = sounds;

        // The palm turned down closes the menu it opened, without running anything.
        sim.SetHand(true, LeftRest, Pose.Open);
        await Frames(40);
        sim.SetHand(true, palm, Pose.PalmUp);
        await Frames(30);
        bool reopened = menu.IsOpen;
        sim.SetHand(true, LeftRest, Pose.Open);
        await Frames(45); // past the recognizer's grace (0.5 s)
        Check("the palm turned down closes it", reopened && !menu.IsOpen && ran.Count == 2, $"{reopened} {menu.IsOpen} {string.Join(",", ran)}");

        // A controller: stick at an entry, one pull of the trigger.
        menu.Open(new Vector3(0, 1.3f, -0.4f), Arcade.SimHead.Origin);
        menu.Point(new Vector2(0.87f, -0.5f));
        menu.Trigger(false);
        menu.Trigger(true);
        Check("a trigger pull runs Recall", ran.Last() == "balls.recall" && !menu.IsOpen && ran.Count == 3, string.Join(",", ran));
        menu.Trigger(true);
        Check("holding the trigger runs nothing more", ran.Count == 3);
        menu.Trigger(false);
        sim.SetHand(true, LeftRest, Pose.Open);
        await Frames(10);
    }

    private static int EntryAt(Vector2 stick, int count) => XrRadialMenu.EntryAt(stick, count);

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
        var log = new List<(XrFeedbackTarget Target, bool Haptic)>();
        game.Feedback.Pulsed += (t, h) => log.Add((t, h));
        await Right(at + new Vector3(0, 0.05f, 0), Pose.Open, 3);
        await Right(at, Pose.Open, 5);
        await Right(at, Pose.Pinch, 5);
        Check("XR Tools' pickup holds the ball", right.Pickup.Get("picked_up_object").AsGodotObject() == ball, right.Pickup.Get("picked_up_object"));
        Check("a bare hand hears a cue instead of a vibration", log.Count == 1 && log[0].Target.Kind == XrFeedbackKind.Hand && !log[0].Haptic);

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
            Check("the hit cue is a sound for a hand", log[^1].Target.Kind == XrFeedbackKind.Hand && !log[^1].Haptic);
            Check("a hit plays its effect", game.HitEffects == 1, game.HitEffects);
            for (int i = 0; i < 120 && game.HitEffects > 0; i++) await Frames(1);
            Check("the effect ends and leaves nothing behind", game.HitEffects == 0 && game.FindChild("HitRipple", false, false) == null);
        }

        // A controller vibrates instead (no runtime here: the pulse goes to an idle controller).
        var pad = game.Grabbers.First(g => !g.IsHand).Controller;
        game.Pulse(pad, false, XrCue.Press);
        Check("a controller gets a haptic pulse", log[^1].Target.Node == pad && pad.Tracker == "left_hand" && log[^1].Haptic, log[^1]);
    }

    /// <summary>The rings and their numbers as the simulated head sees them, in viewport pixels.</summary>
    private IEnumerable<(string Name, Rect2 Rect)> Targets()
    {
        Camera3D cam = GetViewport().GetCamera3D();
        for (int i = 0; i < Arcade.RingLayout.Length; i++)
        {
            var (centre, radius, points) = Arcade.RingLayout[i];
            var rim = new List<Vector3>();
            for (int k = 0; k < 32; k++)
            {
                float a = Mathf.Tau * k / 32;
                foreach (float y in new[] { 0f, 0.04f }) rim.Add(centre + new Vector3(Mathf.Cos(a) * radius, y, Mathf.Sin(a) * radius));
            }
            yield return ($"ring{points}", Screen(rim));
            // A billboard, bottom-aligned and centred: its text box spans the camera's right and up from its position.
            // (Headless, a Label3D has no mesh to measure, so the box comes from the font.)
            Label3D label = game.RingLabels[i];
            Font font = label.Font ?? ThemeDB.FallbackFont;
            float w = font.GetStringSize(label.Text, HorizontalAlignment.Left, -1, label.FontSize).X * label.PixelSize;
            float h = font.GetHeight(label.FontSize) * label.PixelSize;
            Vector3 r = cam.GlobalBasis.X, u = cam.GlobalBasis.Y, o = label.GlobalPosition;
            yield return ($"number{points}", Screen(new[] { o - r * w / 2, o + r * w / 2, o - r * w / 2 + u * h, o + r * w / 2 + u * h }));
        }
    }

    private static IEnumerable<Vector3> Corners(Node3D n, Vector2 size)
    {
        Vector2 h = size / 2;
        return new[] { new Vector3(-h.X, -h.Y, 0), new Vector3(h.X, -h.Y, 0), new Vector3(-h.X, h.Y, 0), new Vector3(h.X, h.Y, 0) }
            .Select(c => n.GlobalTransform * c);
    }

    private Rect2 Screen(IEnumerable<Vector3> points)
    {
        Camera3D cam = GetViewport().GetCamera3D();
        Rect2? r = null;
        foreach (Vector3 p in points)
        {
            Vector2 s = cam.UnprojectPosition(p);
            r = r == null ? new Rect2(s, Vector2.Zero) : r.Value.Expand(s);
        }
        return r ?? new Rect2();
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
