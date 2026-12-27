# K3: content on a wall

**Goal:** put content on a real wall in two ways. A panel the wearer drags onto the wall with the system's move
gesture, where the platform snaps and anchors it; and 3D content the wearer places by aiming a hand at the wall and
pinching, with the toolkit deciding the spot and Jetpack XR holding the content there.

**You need:** a checkout of this repository (JDK 17 or newer, the Android SDK platform 37.1). The code is in the
toolkit's sample app, which depends on Jetpack XR's SceneCore and ARCore for Jetpack XR. No headset: a simulated wall
and simulated hands run the placement logic in a unit test.

## Steps

1. **Pick the path for each piece of content** (the full table is in
   [placement: Jetpack XR or the toolkit](../placement.md#jetpack-xr-or-the-toolkit)):

   | Content | Use |
   |---|---|
   | A panel the wearer drags onto a wall or table | Jetpack XR's anchorable placement (step 2) |
   | A 3D entity placed by aiming and confirming, no drag | `TapToPlace`, with `SurfaceMagnetism` as a cursor (steps 3 to 5) |

2. **A panel: Jetpack XR's anchorable placement.** Say which planes the panel may attach to, and give the panel's
   entity SceneCore's anchorable `MovableComponent`. The sample does this in
   `sample/src/main/kotlin/.../SurfacePanel.kt`:

   <!-- snippet: sample/src/main/kotlin/com/datamesh/xr/toolkit/sample/SurfacePanel.kt#k3-planes -->
   ```kotlin
   /** Walls and table tops only: the panel does not attach to the floor or the ceiling. */
   private val SurfacePlacement: AnchorPlacement = AnchorPlacement.createForPlanes(
       setOf(PlaneOrientation.VERTICAL, PlaneOrientation.HORIZONTAL),
       setOf(PlaneSemanticType.WALL, PlaneSemanticType.TABLE),
   )
   ```

   <!-- snippet: sample/src/main/kotlin/com/datamesh/xr/toolkit/sample/SurfacePanel.kt#k3-anchorable -->
   ```kotlin
   /** SceneCore's anchorable movable component: the system's move gesture drags the panel onto [SurfacePlacement]. */
   private fun anchorable(session: Session): MovableComponent =
       MovableComponent.createAnchorable(session, setOf(SurfacePlacement))
   ```

   Add the component to the panel's entity (`panelEntity.addComponent(anchorable(session))`; the sample's
   `WorldPanel` helper takes it as `components`). The wearer grabs the panel with the system's move gesture and drops
   it near a wall; the system attaches it. The toolkit adds nothing here: it is the platform's gesture and anchor.

3. **3D content: a surface source, a cursor and tap to place.** `TapToPlace` and `SurfaceMagnetism` take their
   surfaces from a `WorldAnchors`. In a test that is `InMemoryWorldAnchors` with simulated planes; on a device it is
   `ArCoreWorldAnchors(session, scope)` after `enablePlaneTracking()`, with the same calls. From
   `sample/src/test/kotlin/.../WallPlacementTest.kt`:

   <!-- snippet: sample/src/test/kotlin/com/datamesh/xr/toolkit/sample/WallPlacementTest.kt#k3-setup -->
   ```kotlin
   // A wall 2 m ahead, facing the wearer (+Z). On a device: ArCoreWorldAnchors(session, scope) with plane tracking.
   private val room = InMemoryWorldAnchors(listOf(SimPlane(centre = Vec3(0f, 1.5f, -2f), normal = Vec3(0f, 0f, 1f))))
   private val cursor = SurfaceMagnetism(room, SurfaceMagnetismConfig(orientation = MagnetismOrientation.ALIGN_TO_SURFACE))
   private val tap = TapToPlace(room)
   private val ray = HandRay()
   private val pinch = PinchRecognizer()
   private var wasPinching = true // a pinch already held when placing starts does not confirm
   ```

   `ALIGN_TO_SURFACE` lays the cursor flat on the wall. `TapToPlace` previews upright on a floor or table and flat
   on a wall by itself.

4. **Every frame, aim with the hand ray and confirm on the start of a pinch.** Confirm on the frame the pinch starts,
   not while it is held, so a pinch already held when placing begins does nothing:

   <!-- snippet: sample/src/test/kotlin/com/datamesh/xr/toolkit/sample/WallPlacementTest.kt#k3-frame -->
   ```kotlin
   /** One 16 ms frame: the cursor and the preview follow the hand ray; the frame a pinch starts confirms. */
   private fun frame() {
       sim.tick()
       val f = sim.frames.value
       ray.update(f.right, f.head, f.timeMs)?.let { r ->
           cursor.update(r, f.timeMs)
           if (tap.phase == TapToPlace.Phase.PLACING) tap.aim(r)
       }
       val pinching = pinch.update(f.right)
       if (pinching && !wasPinching && tap.phase == TapToPlace.Phase.PLACING) tap.confirm(f.timeMs)
       wasPinching = pinching
       tap.update(f.timeMs)
       now += 16
   }
   ```

   Start placing with `tap.start()` (a button, a voice command); `tap.cancel()` and `tap.clear()` undo it.

5. **On a device, let SceneCore hold the content.** Once placed, `tap.anchor` is an ARCore for Jetpack XR anchor.
   `ArCoreWorldAnchors.anchorSpace` turns it into a SceneCore `AnchorSpace`, as the sample's Device mode does in
   `DevicePages.kt`:

   <!-- snippet: sample/src/main/kotlin/com/datamesh/xr/toolkit/sample/DevicePages.kt#k3-anchor-space -->
   ```kotlin
   space = if (tap.phase == TapToPlace.Phase.PLACED) tap.anchor?.let(anchors::anchorSpace) else null
   ```

   Make your entity a child of that space with an identity pose (`entity.parent = space`,
   `entity.setPose(Pose.Identity)`): it then sits exactly where the preview was, and SceneCore keeps it there. Details
   and limits: [render on the Jetpack anchor](../placement.md#render-on-the-jetpack-anchor).

6. **Test the placement logic** with the simulated hand and wall:

   <!-- snippet: sample/src/test/kotlin/com/datamesh/xr/toolkit/sample/WallPlacementTest.kt#k3-test -->
   ```kotlin
   @Test fun aimAtTheWallThenPinchAnchorsTheContentOnIt() {
       val spot = Vec3(0.4f, 1.4f, -2f)
       tap.start()
       sim.aimAt(HandSide.RIGHT, spot, durationMs = 0)
       repeat(30) { frame() }
       val onWall = cursor.pose!!
       assertEquals("the cursor sits on the wall", -2f + 0.01f, onWall.position.z, 0.02f)
       assertEquals(spot.x, onWall.position.x, 0.15f)
       assertEquals(spot.y, onWall.position.y, 0.15f)
       assertTrue("and lies flat on it", onWall.rotation.rotate(Vec3(0f, 0f, 1f)).distanceTo(Vec3(0f, 0f, 1f)) < 0.05f)

       sim.pinch(HandSide.RIGHT, down = true)
       repeat(10) { frame() }
       assertEquals(TapToPlace.Phase.PLACED, tap.phase)
       assertEquals(1, room.anchors.size)
       val placed = tap.pose!!.position
       assertEquals(-2f + 0.01f, placed.z, 0.02f)
       assertTrue("anchored where the cursor was", placed.distanceTo(onWall.position) < 0.05f)
   }
   ```

   ```bash
   ./gradlew :sample:testDebugUnitTest --tests '*WallPlacementTest'
   ```

## Done when

`./gradlew :sample:testDebugUnitTest --tests '*WallPlacementTest'` ends with `BUILD SUCCESSFUL`.

## On a device or the emulator

The sample's Device mode has both paths on its Placement screen (tab 4): **Place** for tap to place, and **Surface
panel** for the anchorable panel. See "Testing on a device" in the [README](../../README.md#testing-on-a-device).
Placement is approximate: do not present placed content as a measurement or alignment tool.
