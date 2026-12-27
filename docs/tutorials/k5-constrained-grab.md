# K5: a constrained grab that TalkBack hears

**Goal:** a 3D object the wearer grabs with a hand that can only slide at its height and always turns its face to
the wearer, plus TalkBack announcing when it is grabbed and released. Nothing on screen changes text at those
moments, so without an announcement a TalkBack user would get no feedback.

**You need:** a checkout of this repository (JDK 17 or newer, the Android SDK platform 37.1) and toolkit 0.5 features:
`ObjectManipulator.transformConstraints` (toolkit-solvers) and `XrAnnouncer` (toolkit-ui). No headset: simulated
hands grab the object in a Robolectric test.

## Steps

1. **Give the manipulator its constraints.** `TransformConstraints` builds the common rules; they run in list order
   after the grab geometry, each on the previous one's result. `moveAxes(x = true, y = false, z = true)` keeps the
   height from the start of the grab; `faceUser()` turns the face (+Z) toward the eye, upright. From
   `sample/src/test/kotlin/.../ConstrainedGrabTest.kt`:

   <!-- snippet: sample/src/test/kotlin/com/datamesh/xr/toolkit/sample/ConstrainedGrabTest.kt#k5-setup -->
   ```kotlin
   // A 12 cm cube that slides at its height (no lifting) and keeps its face to the wearer. Each manipulator gets its
   // own constraint instances: they remember the start of the grab.
   private val cube = ObjectManipulator(ManipulationTransform(Pose3(centre)), Vec3(0.06f, 0.06f, 0.06f)).apply {
       transformConstraints = listOf(
           TransformConstraints.moveAxes(x = true, y = false, z = true),
           TransformConstraints.faceUser(),
       )
   }
   private val announcer = XrAnnouncer()
   ```

   The full list (rotation axes, fixed distance, fixed rotation, `onlyIn` phases, your own rule as a lambda) is in
   [manipulation: constraints](../manipulation.md#constraints).

2. **Announce the moments nobody can see.** `ManipulationState.started` and `ended` are true on the frame a grab
   begins and the frame the last hand lets go. Pass your own text, in your app's language, to `announce`; the test
   also keeps the phase for its checks:

   <!-- snippet: sample/src/test/kotlin/com/datamesh/xr/toolkit/sample/ConstrainedGrabTest.kt#k5-frame -->
   ```kotlin
   /** One 16 ms frame: the manipulator reads the hands; grab and release are announced (your strings). */
   private fun frame() {
       sim.tick()
       val state = cube.update(sim.frames.value)
       if (state.started) announcer.announce("Cube grabbed")
       if (state.ended) announcer.announce("Cube released")
       phase = state.phase
       now += 16
   }
   ```

3. **Show the host in a panel.** `XrAnnouncerHost(announcer)` is two invisible, polite live regions; put it in any
   panel that stays shown, for example the app's main panel. The same text twice in a row is read twice. See
   [accessibility: announcements](../accessibility.md#announcements). For the object itself, give its SceneCore entity
   a name with `entity.contentDescription = "..."` ([3D content](../accessibility.md#3d-content)).

4. **Test it with simulated hands.** The right hand aims at the cube, pinches (a far grab), moves right and up, and
   lets go. The cube moves right but not up, faces the wearer, and the host carries each announcement:

   <!-- snippet: sample/src/test/kotlin/com/datamesh/xr/toolkit/sample/ConstrainedGrabTest.kt#k5-test -->
   ```kotlin
   @Test fun theCubeSlidesAtItsHeightAndTalkBackHearsTheGrab() {
       activities.launch().setContent { XrAnnouncerHost(announcer) } // in an app: inside any panel
       sim.aimAt(HandSide.RIGHT, centre, durationMs = 0)
       frames(10)
       sim.pinch(HandSide.RIGHT, down = true)
       frames(10)
       assertEquals(ManipulationPhase.FAR, phase)
       announced("Cube grabbed").assertExists()

       sim.nudge(HandSide.RIGHT, 0.1f, 0.1f, 0f) // right and up
       frames(30)
       val moved = cube.transform.pose.position
       assertTrue("it slid sideways", moved.x - centre.x > 0.02f)
       assertEquals("but kept its height", centre.y, moved.y, 1e-3f)
       val face = cube.transform.pose.rotation.rotate(Vec3(0f, 0f, 1f))
       val toEye = (HeadPose.DEFAULT.position - moved).let { Vec3(it.x, 0f, it.z).normalized() }
       assertTrue("and faces the wearer", face.distanceTo(toEye) < 0.05f)

       sim.pinch(HandSide.RIGHT, down = false)
       frames(10)
       announced("Cube released").assertExists()
   }
   ```

   ```bash
   ./gradlew :sample:testDebugUnitTest --tests '*ConstrainedGrabTest'
   ```

## Done when

`./gradlew :sample:testDebugUnitTest --tests '*ConstrainedGrabTest'` ends with `BUILD SUCCESSFUL`.

## On a device

The sample's Manipulation tab (7) has checkboxes for four constraints on the same scripted grab, and in Device mode
it announces grab and release on the device's hands. Whether TalkBack on a headset reads the announcements as
expected is still to be checked on hardware (see [accessibility: on Android XR](../accessibility.md#on-android-xr)).
