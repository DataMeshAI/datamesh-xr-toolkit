# Tutorials

Step-by-step tutorials for people and AI coding assistants. Each one has a goal, what you need first, numbered steps
with the files and the commands, and a **Done when** line: a check a script can run (a test that passes, a file that
exists, a line in the output). No headset is needed for any of them.

Every code block is copied from a marked region of a file in this repository (the starter template, the sample or the
Godot project), and CI checks that the two still match (`python3 scripts/check-snippets.py`). The file is named above
each block, so you can open it to see the code around a snippet.

K1 to K4, G1 and G2 use only the features of release 0.4.0 (Android) and the Godot plugin 0.1.0; K5 needs toolkit
0.5 and G3 the Godot plugin 0.2.

## Kotlin (Android XR)

| Tutorial | You build | Done when |
|---|---|---|
| [K1: a hand menu](k1-hand-menu.md) | A palm-up hand menu that runs the app's commands | The screenshot test renders the menu |
| [K2: voice commands](k2-voice-commands.md) | The same commands, run by saying their labels | The voice test passes |
| [K3: content on a wall](k3-content-on-a-wall.md) | A panel the wearer drops onto a wall, and 3D content placed on a wall by aiming and pinching | The wall placement test passes |
| [K4: simulated hands and replay](k4-simulated-hands-and-replay.md) | Tests that drive the hand menu with simulated hands, record them and replay the recording | The simulation and replay tests pass |
| [K5: a constrained grab that TalkBack hears](k5-constrained-grab.md) | An object that slides at its height and faces the wearer, with grab and release announced (0.5) | The constrained grab test passes |

K1, K2 and K4 work in a project made from the [starter template](../../templates/starter/README.md). K3 uses Jetpack
XR's SceneCore and the toolkit's sample app, since it places content in the room; K5 is a test in the sample.

## Godot

| Tutorial | You build | Done when |
|---|---|---|
| [G1: a row of buttons](g1-button-row.md) | Poke-or-pinch buttons in a row, one of them hold to confirm | The headless demo test passes |
| [G2: simulated hands and replay](g2-simulated-hands-and-replay.md) | Scripted hands, a recording written as text, and its replay | The headless replay test and the core tests pass |
| [G3: a hand menu](g3-hand-menu.md) | A palm-up hand menu of commands, with the system-gesture profile (plugin 0.2) | The headless hand menu and demo tests pass |

What the Godot plugin has, and what it leaves out: [the Godot page](../godot.md).

## Writing a tutorial

- Mark the code in the source with comment lines `tutorial:<id> begin` and `tutorial:<id> end` (for example
  `// tutorial:k1-commands begin`), where the id starts with the tutorial's short name.
- In the tutorial, put `<!-- snippet: <path from the repository root>#<id> -->` on the line before the code block,
  and paste the region without its common indentation. `python3 scripts/check-snippets.py` reports any difference,
  a Kotlin, C# or XML block without a snippet comment, and a region no tutorial uses.
- Point **Done when** at something that already runs in CI or that the reader can run in one command. If the code a
  step needs does not exist yet, add it (with a test) to the starter, the sample or the Godot project first.
