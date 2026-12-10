# Go2D

Go2D is a 2D game engine plus a visual editor. The engine is pure Kotlin and
runs on the desktop JVM; the editor is an Android app that drives the same
engine on a device.

```
core/    math, ECS, JSON, events, test harness
engine/  rendering, physics, animation, assets, input, audio, scripting, scene
tools/   headless demo, asset generator, `go2d` CLI
app/     Android editor (scene tree, GL viewport, play mode)
```

## Build and test on the JVM

`build-core.sh` compiles `:core`, `:engine`, `:tools` and the test suite with
`kotlinc`, then runs `com.go2d.test.RunAllTestsKt`.

```bash
./build-core.sh          # compile + run the 171-test suite
./build-core.sh --demo   # run the headless engine demo
./build-core.sh --assets # regenerate the sample asset pack under samples/
```

Requirements: a JDK 17+ runtime and a Kotlin compiler (`kotlinc` on `PATH`, or
point `KOTLINC` at one).

## Build the Android app

The editor is a standard Android Gradle project:

```bash
gradle :app:assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk
```

`app/src/main/assets` contains the runtime content (textures, audio, sample
scenes, the asset database). Regenerate it with the `:tools` asset generator:

```bash
./build-core.sh --assets          # writes samples/
# or run the generator directly against the app asset folder
```

## Run the editor

Install the debug APK and launch **Go2D Studio**. The editor opens with a small
starter scene (ground, player, lamp) rendered in the GL viewport.

- Scene tree (left): tap a row to select a node.
- Viewport: tap a sprite to select it; the overlay draws the grid, selection
  bounds and physics debug shapes.
- Inspector (bottom): id, name, position, component and child counts.
- Toolbar menu: New / Open / Save, Add sprite, Add player, Delete, Select/Move
  modes, Grid and Physics debug toggles, and **Play**.

`Play` loads the bundled sample scene and simulates it. Move with **A/D** or
the D-pad, jump with **W** or **Space**, and press **Back** to leave play mode.

## Engine overview

- **Rendering** — `SpriteBatch` (8-float vertices: x, y, u, v, r, g, b, a),
  `Camera2D`, `PostPipeline`, `ShaderLibrary` presets, and a 2D lighting system
  that builds per-light visibility polygons from occluder ray casts.
- **Physics** — hand-rolled narrowphase (circle/polygon SAT), warm-started
  sequential impulses, friction, restitution, distance/revolute/weld/mouse
  joints, and ray/AABB/point/shape queries.
- **Animation** — keyframe clips and timelines, `AnimationStateMachine`,
  `BlendTree1D`, `SpriteSheet`, skeletons with `TwoBoneIK`.
- **Assets** — `AssetDatabase`/`AssetImporter` with format probing and SHA-256
  dedup, plus `AssetLibrary` packs and license attribution.
- **Audio** — `SoftwareAudioEngine` (buses, voices, panning, spatial
  attenuation, voice stealing) and a procedural SFX synthesizer.
- **Scripting** — visual node graphs validated by `ScriptValidator` and
  executed by an interpreter (events, bounded loops, `Wait`, functions).
- **Scene** — `Node` hierarchy, 13 component types, `SceneSerializer` JSON
  (`.go2d.scene` / `.go2d.prefab`), and `SceneRenderer` producing ordered
  `DrawCall`s plus lighting data for the platform backend.

## CI

`.github/workflows/ci.yml` runs the JVM suite and assembles the debug APK on
every push, uploading the test report, the Gradle log and the APK.
